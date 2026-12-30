package com.finedge;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.awaitility.Awaitility;
import org.awaitility.core.ThrowingRunnable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.utility.DockerImageName;

/** Starts the whole application against real, disposable PostgreSQL, Kafka, Redis and mail servers shared by all *IT classes. */
@SpringBootTest
@AutoConfigureMockMvc
public abstract class AbstractIT {

    protected static final String ADMIN_EMAIL = "admin@test.local";
    protected static final byte[] SAMPLE_PDF = "%PDF-1.4 simulated document".getBytes(StandardCharsets.US_ASCII);
    protected static final String FRAUD_INBOX = "fraud-inbox@test.local";
    protected static final String PASSWORD = "correct-horse-battery";

    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:3.9.2");
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);

    /** Chaos lets a test make the mail server refuse mails. */
    protected static final GenericContainer<?> MAILPIT = new GenericContainer<>("axllent/mailpit:v1.35.1")
            .withEnv("MP_ENABLE_CHAOS", "true").withEnv("MP_MAX_MESSAGES", "0").withExposedPorts(1025, 8025);

    protected static final FakeRazorpay RAZORPAY = new FakeRazorpay();
    protected static final FakeLlm LLM = new FakeLlm();

    static {
        // Tests do not run FinEdgeApplication.main, so they set the time zone themselves.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        Startables.deepStart(POSTGRES, KAFKA, REDIS, MAILPIT).join();
    }

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcClient jdbc;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", REDIS::getFirstMappedPort);
        registry.add("finedge.messaging.relay-interval", () -> "100ms");
        registry.add("finedge.messaging.consumer-retry-delay-ms", () -> "100");
        registry.add("finedge.security.jwt-secret", () -> "dGVzdC1vbmx5LXNlY3JldC10aGF0LWlzLWxvbmctZW5vdWdoLTEyMw==");
        registry.add("finedge.security.refresh-cookie-secure", () -> "true");
        registry.add("finedge.mail.host", MAILPIT::getHost);
        registry.add("finedge.mail.port", () -> MAILPIT.getMappedPort(1025));
        registry.add("finedge.mail.fraud-alert-address", () -> FRAUD_INBOX);
        registry.add("finedge.mail.retry-delay-ms", () -> "500");
        registry.add("finedge.email-confirmation.resend-after", () -> "0s");
        registry.add("finedge.email-confirmation.max-per-day-for-all", () -> "100000");
        registry.add("finedge.razorpay.base-url", RAZORPAY::url);
        registry.add("finedge.razorpay.key-id", () -> FakeRazorpay.KEY_ID);
        registry.add("finedge.razorpay.key-secret", () -> FakeRazorpay.KEY_SECRET);
        registry.add("finedge.razorpay.webhook-secret", () -> FakeRazorpay.WEBHOOK_SECRET);
        registry.add("finedge.assistant.llm.base-url", LLM::url);
        registry.add("finedge.assistant.llm.api-key", () -> FakeLlm.KEY);
        registry.add("finedge.assistant.questions-per-day", () -> "5");
        registry.add("finedge.day-end.automatic", () -> "false");   // DayEndIT closes days itself
        registry.add("finedge.kyc.storage-dir", () -> "target/test-kyc");
        registry.add("finedge.bootstrap-admin.email", () -> ADMIN_EMAIL);
        registry.add("finedge.bootstrap-admin.password", () -> PASSWORD);
    }

    protected static String newEmail() {
        return "user-" + UUID.randomUUID() + "@test.local";
    }

    protected ResultActions postJson(String path, String json) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    protected ResultActions register(String email) throws Exception {
        return postJson("/api/v1/auth/register", """
                {"email":"%s","password":"%s","firstName":"Asha","lastName":"Rao",
                 "phone":"+919876543210","dateOfBirth":"1995-04-20"}""".formatted(email, PASSWORD));
    }

    protected ResultActions login(String email, String password) throws Exception {
        return postJson("/api/v1/auth/login",
                "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password));
    }

    protected String accessToken(String email) throws Exception {
        return read(login(email, PASSWORD).andExpect(status().isOk()).andReturn(), "$.accessToken");
    }

    protected Cookie refreshCookie(String email) throws Exception {
        return login(email, PASSWORD).andExpect(status().isOk()).andReturn()
                .getResponse().getCookie("finedge_refresh");
    }

    /** Registers a customer and returns their Authorization header. */
    protected String newCustomer() throws Exception {
        String email = newEmail();
        register(email).andExpect(status().isCreated());
        return bearer(accessToken(email));
    }

    protected String admin() throws Exception {
        return bearer(accessToken(ADMIN_EMAIL));
    }

    protected Employee newEmployee() throws Exception {
        return newStaff("BANK_EMPLOYEE");
    }

    protected Employee newStaff(String role) throws Exception {
        String email = newEmail();
        String id = read(mvc.perform(post("/api/v1/admin/users").header("Authorization", admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\",\"role\":\"%s\"}"
                        .formatted(email, PASSWORD, role)))
                .andExpect(status().isCreated()).andReturn(), "$.id");
        return new Employee(id, bearer(accessToken(email)));
    }

    public record Employee(String id, String authorization) {
    }

    protected String customerId(String authorization) throws Exception {
        return read(getJson("/api/v1/customers/me", authorization).andExpect(status().isOk()).andReturn(), "$.id");
    }

    protected ResultActions assign(String customerId, String employeeId) throws Exception {
        return putJson("/api/v1/customers/" + customerId + "/assignment", admin(),
                "{\"employeeId\":\"" + employeeId + "\"}");
    }

    protected ResultActions submitKyc(String authorization) throws Exception {
        return mvc.perform(multipart("/api/v1/kyc/submissions")
                .file(new MockMultipartFile("identityProof", "passport.pdf", "application/pdf", SAMPLE_PDF))
                .file(new MockMultipartFile("addressProof", "bill.pdf", "application/pdf", SAMPLE_PDF))
                .param("idType", "PASSPORT").param("idNumber", "SIM1234567").param("address", "1 Test Street, Pune")
                .header("Authorization", authorization));
    }

    protected ResultActions getJson(String path, String authorization) throws Exception {
        return mvc.perform(get(path).header("Authorization", authorization));
    }

    protected ResultActions postJson(String path, String authorization, String json) throws Exception {
        return mvc.perform(post(path).header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    protected ResultActions putJson(String path, String authorization, String json) throws Exception {
        return mvc.perform(put(path).header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    /** Runs all calls at the same time and returns their HTTP statuses. */
    protected static <T> List<T> inParallel(List<Callable<T>> requests) throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(requests.size())) {
            List<T> answers = new ArrayList<>();
            for (Future<T> future : pool.invokeAll(requests)) {
                answers.add(future.get());
            }
            return answers;
        }
    }

    /** For results that arrive through Kafka: tries again until the check passes or 20 seconds are over. */
    protected static void eventually(ThrowingRunnable check) {
        Awaitility.await().atMost(Duration.ofSeconds(20)).untilAsserted(check);
    }

    protected static String read(MvcResult result, String path) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), path);
    }

    protected static String bearer(String token) {
        return "Bearer " + token;
    }
}
