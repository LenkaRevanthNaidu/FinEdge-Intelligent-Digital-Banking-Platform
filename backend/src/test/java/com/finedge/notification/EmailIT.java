package com.finedge.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.BankingIT;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** From the request through the outbox, Kafka and SMTP into a real Mailpit inbox. */
class EmailIT extends BankingIT {

    private static final String CONFIRMATION = "/api/v1/email-confirmation";

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void customerGetsAMailForEachLoginButNotForAWrongPassword() throws Exception {
        String email = newEmail();
        register(email).andExpect(status().isCreated());
        login(email, "wrong-password-here").andExpect(status().isUnauthorized());
        login(email, PASSWORD).andExpect(status().isOk());
        eventually(() -> assertThat(subjects(email)).containsExactlyInAnyOrder("Confirm your email for FinEdge",
                "New login to your FinEdge account"));
        login(email, PASSWORD).andExpect(status().isOk());
        eventually(() -> assertThat(subjects(email)).hasSize(3));
        assertThat(newestText(email)).contains("IST").doesNotContain(PASSWORD);
    }

    @Test
    void aStaffLoginIsReportedToTheBankAndNotToTheStaff() throws Exception {
        newStaff("FRAUD_ANALYST");
        String email = jdbc.sql("select email from users order by created_at desc limit 1").query(String.class).single();
        eventually(() -> assertThat(bankMails("Staff login to FinEdge")).anySatisfy(text ->
                assertThat(text).contains("Login: " + email).contains("Role: fraud analyst")));
        assertThat(subjects(email)).isEmpty();
    }

    @Test
    void newKycDocumentsAreReportedToTheBankWithoutTheIdentityNumber() throws Exception {
        submitKyc(newCustomer()).andExpect(status().isCreated());
        String reference = jdbc.sql("select id from kyc_submissions order by submitted_at desc limit 1")
                .query(String.class).single();
        eventually(() -> assertThat(bankMails("New KYC documents to review")).anySatisfy(text ->
                assertThat(text).contains(reference).contains("Customer: Asha Rao").doesNotContain("SIM1234567")));
    }

    @Test
    void aDummyAddressIsConfirmedOnTheScreenForTheDemoOnly() throws Exception {
        String email = newEmail();
        register(email).andExpect(status().isCreated());
        String customer = bearer(accessToken(email));
        eventually(() -> assertThat(codes(email)).hasSize(1));
        String code = read(postJson(CONFIRMATION + "/demo-code", customer, "").andExpect(status().isOk()).andReturn(),
                "$.code");
        confirm(customer, code).andExpect(status().isOk()).andExpect(jsonPath("$.confirmed").value(false))
                .andExpect(jsonPath("$.confirmedForDemo").value(true))
                .andExpect(jsonPath("$.codeRequested").value(false));
        assertThat(jdbc.sql("select email_confirmed_by from users where email = ?").param(email)
                .query(String.class).single()).isEqualTo("SCREEN");
        // The code on the screen sent no mail and used up none. The real confirmation still works.
        postJson(CONFIRMATION, customer, "").andExpect(status().isAccepted());
        eventually(() -> assertThat(codes(email)).hasSize(2));
        confirm(customer, codes(email).getFirst()).andExpect(jsonPath("$.confirmed").value(true))
                .andExpect(jsonPath("$.confirmedForDemo").value(false));
        postJson(CONFIRMATION + "/demo-code", customer, "").andExpect(status().isConflict());
    }

    @Test
    void afterADemoConfirmationTheTransferCodeStaysOnTheScreen() throws Exception {
        Holder asha = holder("500.00");
        Holder ravi = holder("0.00");
        String code = read(postJson(CONFIRMATION + "/demo-code", asha.authorization(), "").andReturn(), "$.code");
        confirm(asha.authorization(), code).andExpect(status().isOk());
        addNewBeneficiary(asha, ravi.accountNumber()).andExpect(status().isCreated());
        sendCode(asha, ravi.accountNumber(), newKey(), "10.00").andExpect(jsonPath("$.simulatedSms").isNotEmpty())
                .andExpect(jsonPath("$.emailedTo").doesNotExist());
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
            assertThat(subjects(emailOf(asha))).hasSize(3);   // confirmation, login and cash deposit
            assertThat(subjects(emailOf(ravi))).hasSize(2);
        });
        chaos("{\"Recipient\":{\"ErrorCode\":451,\"Probability\":100}}");
        try {
            // The money moves although no mail can be sent.
            transfer(asha, ravi.accountNumber(), newKey(), "50.00").andExpect(status().isCreated());
            assertThat(balance(ravi)).isEqualByComparingTo("50.00");
            Thread.sleep(700);
            assertThat(subjects(emailOf(asha))).hasSize(3);
        } finally {
            chaos("{}");
        }
        eventually(() -> {
            assertThat(subjects(emailOf(asha))).hasSize(4);
            assertThat(subjects(emailOf(ravi))).hasSize(3);
        });
    }

    @Test
    void aCustomerConfirmsTheAddressWithTheCodeFromTheMail() throws Exception {
        String email = newEmail();
        register(email).andExpect(status().isCreated());
        String customer = bearer(accessToken(email));
        eventually(() -> assertThat(codes(email)).hasSize(1));
        String first = codes(email).getFirst();
        confirm(customer, first.equals("000000") ? "000001" : "000000").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("Wrong code. Attempts left: 4."));
        confirm(newCustomer(), first).andExpect(status().isUnprocessableEntity());

        // A second code replaces the first one, and there is no fourth one on the same day.
        postJson(CONFIRMATION, customer, "").andExpect(status().isAccepted());
        eventually(() -> assertThat(codes(email)).hasSize(2));
        String second = codes(email).getFirst();
        if (!second.equals(first)) {
            confirm(customer, first).andExpect(status().isUnprocessableEntity());
        }
        postJson(CONFIRMATION, customer, "").andExpect(status().isAccepted());
        postJson(CONFIRMATION, customer, "").andExpect(status().isTooManyRequests());
        eventually(() -> assertThat(codes(email)).hasSize(3));

        confirm(customer, codes(email).getFirst()).andExpect(status().isOk());
        getJson(CONFIRMATION, customer).andExpect(jsonPath("$.confirmed").value(true));
        postJson(CONFIRMATION, customer, "").andExpect(status().isConflict());
        assertThat(jdbc.sql("select count(*) from outbox_events where payload like '%' || ? || '%'").param(email)
                .query(Long.class).single()).isZero();
    }

    @Test
    void fiveWrongGuessesEndACode() throws Exception {
        String email = newEmail();
        register(email).andExpect(status().isCreated());
        String customer = bearer(accessToken(email));
        eventually(() -> assertThat(codes(email)).hasSize(1));
        String code = codes(email).getFirst();
        String wrong = code.equals("000000") ? "000001" : "000000";
        inParallel(Collections.nCopies(8, () -> confirm(customer, wrong).andReturn().getResponse().getStatus()));
        confirm(customer, code).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("EMAIL_CODE_EXPIRED"));
    }

    @Test
    void aForgottenPasswordIsReplacedWithTheLinkFromTheMail() throws Exception {
        String email = newEmail();
        register(email).andExpect(status().isCreated());
        Cookie oldLogin = refreshCookie(email);
        askForReset(email).andExpect(status().isAccepted());
        askForReset(email.toUpperCase(Locale.ROOT)).andExpect(status().isAccepted());
        eventually(() -> assertThat(resetTokens(email)).hasSize(2));
        String token = resetTokens(email).getFirst();
        String other = resetTokens(email).getLast();

        // Too short, too many bytes, invented: refused, and the link still works afterwards.
        reset(token, "short").andExpect(status().isBadRequest());
        reset(token, "\u20ac".repeat(30)).andExpect(jsonPath("$.code").value("PASSWORD_TOO_LONG"));
        reset("invented", "a-brand-new-password").andExpect(jsonPath("$.code").value("RESET_LINK_EXPIRED"));

        List<Integer> answers = inParallel(Collections.nCopies(4,
                () -> reset(token, "a-brand-new-password").andReturn().getResponse().getStatus()));
        assertThat(answers).containsOnlyOnce(204);
        reset(other, "yet-another-password").andExpect(jsonPath("$.code").value("RESET_LINK_EXPIRED"));
        login(email, PASSWORD).andExpect(status().isUnauthorized());
        login(email, "a-brand-new-password").andExpect(status().isOk());
        mvc.perform(post("/api/v1/auth/refresh").cookie(oldLogin)).andExpect(status().isUnauthorized());
        eventually(() -> assertThat(subjects(email)).contains("Your FinEdge password was changed"));
        assertThat(jdbc.sql("select count(*) from outbox_events where payload like '%' || ? || '%'").param(token)
                .query(Long.class).single()).isZero();
    }

    @Test
    void askingForAResetTellsNothingAndIsLimited() throws Exception {
        String unknown = newEmail();
        String known = newEmail();
        register(known).andExpect(status().isCreated());
        String answer = askForReset(unknown).andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        for (int i = 0; i < 5; i++) {
            assertThat(askForReset(known).andExpect(status().isAccepted()).andReturn().getResponse()
                    .getContentAsString()).isEqualTo(answer);
        }
        assertThat(jdbc.sql("""
                select count(*) from password_resets r join users u on u.id = r.user_id where u.email = ?""")
                .param(known).query(Long.class).single()).isEqualTo(3);
    }

    @Test
    void aResetAlsoEndsTheLockAfterWrongPasswords() throws Exception {
        String email = newEmail();
        register(email).andExpect(status().isCreated());
        for (int i = 0; i < 5; i++) {
            login(email, "wrong-password-here").andExpect(status().isUnauthorized());
        }
        login(email, PASSWORD).andExpect(status().isUnauthorized());
        askForReset(email).andExpect(status().isAccepted());
        eventually(() -> assertThat(resetTokens(email)).hasSize(1));
        reset(resetTokens(email).getFirst(), "a-brand-new-password").andExpect(status().isNoContent());
        login(email, "a-brand-new-password").andExpect(status().isOk());
    }

    @Test
    void aConfirmedCustomerGetsTheTransferCodeByMailAndNotOnTheScreen() throws Exception {
        Holder asha = holder("500.00");
        Holder ravi = holder("0.00");
        String email = emailOf(asha);
        jdbc.sql("update users set email_confirmed_at = now(), email_confirmed_by = 'TEST_INBOX' where email = ?").param(email).update();
        addNewBeneficiary(asha, ravi.accountNumber()).andExpect(status().isCreated());
        String key = newKey();
        sendCode(asha, ravi.accountNumber(), key, "10.00").andExpect(status().isCreated())
                .andExpect(jsonPath("$.simulatedSms").doesNotExist()).andExpect(jsonPath("$.emailedTo").value(email));
        String subject = "Your code for a FinEdge transfer";
        eventually(() -> assertThat(subjects(email)).contains(subject));
        String text = textOf(email, subject);
        assertThat(text).contains("\u20b910.00").contains("****" + lastFour(ravi)).doesNotContain(ravi.accountNumber());
        String code = text.split("Your code: ")[1].substring(0, 6);
        transfer(asha, ravi.accountNumber(), key, "10.00", code.equals("000000") ? "000001" : "000000")
                .andExpect(jsonPath("$.code").value("OTP_WRONG"));
        transfer(asha, ravi.accountNumber(), key, "10.00", code).andExpect(status().isCreated());
        assertThat(balance(ravi)).isEqualByComparingTo("10.00");
    }

    @Test
    void aSuspiciousTransferIsReportedToTheBanksInboxAndANormalOneIsNot() throws Exception {
        Holder asha = holder("90000.00");
        Holder ravi = holder("0.00");
        addBeneficiary(asha, ravi.accountNumber()).andExpect(status().isCreated());
        transfer(asha, ravi.accountNumber(), newKey(), "100.00").andExpect(status().isCreated());
        String reference = read(transfer(asha, ravi.accountNumber(), newKey(), "51234.00")
                .andExpect(status().isCreated()).andReturn(), "$.transactionId");
        String subject = "Suspicious transfer of \u20b951234.00";
        eventually(() -> assertThat(subjects(BANK_INBOX)).contains(subject));
        assertThat(textOf(BANK_INBOX, subject)).contains(reference).contains("Why: high value")
                .contains("From: Asha Rao, account ****" + lastFour(asha))
                .contains("To: Asha Rao, account ****" + lastFour(ravi))
                .doesNotContain(asha.accountNumber()).doesNotContain(ravi.accountNumber());
        assertThat(subjects(BANK_INBOX)).doesNotContain("Suspicious transfer of \u20b9100.00");
        assertThat(subjects(emailOf(asha))).doesNotContain(subject);
    }

    private ResultActions askForReset(String email) throws Exception {
        return postJson("/api/v1/auth/password-reset", "{\"email\":\"" + email + "\"}");
    }

    private ResultActions reset(String token, String password) throws Exception {
        return postJson("/api/v1/auth/password-reset/confirm",
                "{\"token\":\"%s\",\"password\":\"%s\"}".formatted(token, password));
    }

    private List<String> resetTokens(String email) throws Exception {
        List<String> ids = JsonPath.read(search(email),
                "$.messages[?(@.Subject == 'Choose a new FinEdge password')].ID");
        List<String> tokens = new ArrayList<>();
        for (String id : ids) {
            tokens.add(text(id).split("http://localhost:5173/reset-password#token=")[1].split("\\s")[0]);
        }
        return tokens;
    }

    private ResultActions confirm(String customer, String code) throws Exception {
        return postJson(CONFIRMATION + "/confirm", customer, "{\"code\":\"" + code + "\"}");
    }

    /** Newest first. */
    private List<String> codes(String email) throws Exception {
        List<String> ids = JsonPath.read(search(email),
                "$.messages[?(@.Subject == 'Confirm your email for FinEdge')].ID");
        List<String> codes = new ArrayList<>();
        for (String id : ids) {
            codes.add(text(id).split("Your code: ")[1].substring(0, 6));
        }
        return codes;
    }

    private List<String> bankMails(String subject) throws Exception {
        List<String> ids = JsonPath.read(search(BANK_INBOX), "$.messages[?(@.Subject == '" + subject + "')].ID");
        List<String> texts = new ArrayList<>();
        for (String id : ids) {
            texts.add(text(id));
        }
        return texts;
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
