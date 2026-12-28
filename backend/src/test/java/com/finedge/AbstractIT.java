package com.finedge;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.TimeZone;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Starts the whole application against a real, disposable PostgreSQL shared by all *IT classes. */
@SpringBootTest
@AutoConfigureMockMvc
public abstract class AbstractIT {

    protected static final String ADMIN_EMAIL = "admin@test.local";
    protected static final String PASSWORD = "correct-horse-battery";

    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    static {
        // Tests do not run FinEdgeApplication.main, so they set the time zone themselves.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        POSTGRES.start();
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
        registry.add("finedge.security.jwt-secret", () -> "dGVzdC1vbmx5LXNlY3JldC10aGF0LWlzLWxvbmctZW5vdWdoLTEyMw==");
        registry.add("finedge.security.refresh-cookie-secure", () -> "true");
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

    protected static String read(MvcResult result, String path) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), path);
    }

    protected static String bearer(String token) {
        return "Bearer " + token;
    }
}
