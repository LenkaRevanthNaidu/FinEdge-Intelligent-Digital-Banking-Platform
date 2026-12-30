package com.finedge.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.BankingIT;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/** From the request through the outbox, Kafka and SMTP into a real Mailpit inbox. */
class EmailIT extends BankingIT {

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void customerGetsAMailForEachLoginButNotForAWrongPassword() throws Exception {
        String email = newEmail();
        register(email).andExpect(status().isCreated());
        login(email, "wrong-password-here").andExpect(status().isUnauthorized());
        login(email, PASSWORD).andExpect(status().isOk());
        eventually(() -> assertThat(subjects(email)).containsExactly("New login to your FinEdge account"));
        login(email, PASSWORD).andExpect(status().isOk());
        eventually(() -> assertThat(subjects(email)).hasSize(2));
        assertThat(newestText(email)).contains("IST").doesNotContain(PASSWORD);
    }

    @Test
    void staffGetNoLoginMail() throws Exception {
        long before = events();
        admin();
        assertThat(events()).isEqualTo(before);
    }

    @Test
    void transferSendsTheDebitToTheSenderAndTheCreditToTheReceiver() throws Exception {
        Holder asha = holder("500.00");
        Holder ravi = holder("0.00");
        addBeneficiary(asha, ravi.accountNumber()).andExpect(status().isCreated());
        String receipt = transfer(asha, ravi.accountNumber(), newKey(), "120.50").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String debited = "₹120.50 debited from account ****" + lastFour(asha);
        String credited = "₹120.50 credited to account ****" + lastFour(ravi);
        eventually(() -> {
            assertThat(subjects(emailOf(asha))).contains(debited).doesNotContain(credited);
            assertThat(subjects(emailOf(ravi))).contains(credited).doesNotContain(debited);
        });
        assertThat(textOf(emailOf(asha), debited)).contains(JsonPath.<String>read(receipt, "$.transactionId"))
                .contains("Transfer to account ****" + lastFour(ravi))
                .doesNotContain(asha.accountNumber()).doesNotContain(ravi.accountNumber());
        // The receiver learns nothing about the sender's account.
        assertThat(textOf(emailOf(ravi), credited)).doesNotContain(lastFour(asha) + "\n");
    }

    /** The receiver's address is refused at first. The sender must not get the debit mail twice because of that. */
    @Test
    void aRefusedMailIsTriedAgainWithoutRepeatingTheOtherOne() throws Exception {
        Holder asha = holder("500.00");
        Holder ravi = holder("0.00");
        addBeneficiary(asha, ravi.accountNumber()).andExpect(status().isCreated());
        eventually(() -> {
            assertThat(subjects(emailOf(asha))).hasSize(2);   // login and cash deposit
            assertThat(subjects(emailOf(ravi))).hasSize(1);
        });
        chaos("{\"Recipient\":{\"ErrorCode\":451,\"Probability\":100}}");
        try {
            // The money moves although no mail can be sent.
            transfer(asha, ravi.accountNumber(), newKey(), "50.00").andExpect(status().isCreated());
            assertThat(balance(ravi)).isEqualByComparingTo("50.00");
            Thread.sleep(700);
            assertThat(subjects(emailOf(asha))).hasSize(2);
        } finally {
            chaos("{}");
        }
        eventually(() -> {
            assertThat(subjects(emailOf(asha))).hasSize(3);
            assertThat(subjects(emailOf(ravi))).hasSize(2);
        });
    }

    private long events() {
        return jdbc.sql("select count(*) from outbox_events where topic = 'finedge.auth'").query(Long.class).single();
    }

    private String emailOf(Holder holder) {
        return jdbc.sql("""
                select u.email from users u join customers c on c.user_id = u.id where c.id = ?::uuid""")
                .param(holder.customerId()).query(String.class).single();
    }

    private static String lastFour(Holder holder) {
        return holder.accountNumber().substring(holder.accountNumber().length() - 4);
    }

    private List<String> subjects(String email) throws Exception {
        return JsonPath.read(search(email), "$.messages[*].Subject");
    }

    private String newestText(String email) throws Exception {
        return text(JsonPath.read(search(email), "$.messages[0].ID"));
    }

    private String textOf(String email, String subject) throws Exception {
        List<String> subjects = subjects(email);
        return text(JsonPath.read(search(email), "$.messages[" + subjects.indexOf(subject) + "].ID"));
    }

    private String text(String id) throws Exception {
        String mail = mailpit("GET", "/api/v1/message/" + id, "");
        assertThat(JsonPath.<String>read(mail, "$.HTML")).contains("FinEdge is a simulated bank");
        return JsonPath.read(mail, "$.Text");
    }

    private String search(String email) throws Exception {
        return mailpit("GET", "/api/v1/search?query="
                + URLEncoder.encode("to:\"" + email + "\"", StandardCharsets.UTF_8), "");
    }

    private void chaos(String json) throws Exception {
        mailpit("PUT", "/api/v1/chaos", json);
    }

    private String mailpit(String method, String path, String json) throws Exception {
        URI uri = URI.create("http://" + MAILPIT.getHost() + ":" + MAILPIT.getMappedPort(8025) + path);
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(uri)
                .method(method, HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return response.body();
    }
}
