package com.finedge.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.AbstractIT;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class AuthFlowIT extends AbstractIT {

    @Test
    void registersLogsInAndReadsOwnProfile() throws Exception {
        String email = newEmail();
        register(email.toUpperCase(Locale.ROOT)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.roles[0]").value("CUSTOMER"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        mvc.perform(get("/api/v1/customers/me").header("Authorization", bearer(accessToken(email))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Asha"))
                .andExpect(jsonPath("$.kycStatus").value("NOT_SUBMITTED"));

        String hash = jdbc.sql("select password_hash from users where email = ?").param(email)
                .query(String.class).single();
        assertThat(hash).startsWith("$2a$").doesNotContain(PASSWORD);
    }

    @Test
    void ignoresARoleSentByTheClient() throws Exception {
        postJson("/api/v1/auth/register", """
                {"email":"%s","password":"%s","firstName":"A","lastName":"B","phone":"12345678",
                 "dateOfBirth":"1990-01-01","role":"ADMIN","roles":["ADMIN"]}""".formatted(newEmail(), PASSWORD))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roles", containsInAnyOrder("CUSTOMER")));
    }

    @Test
    void refusesDuplicateEmailAndInvalidFields() throws Exception {
        String email = newEmail();
        register(email).andExpect(status().isCreated());
        register(email).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_REGISTERED"));

        postJson("/api/v1/auth/register", "{\"email\":\"nope\",\"password\":\"short\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[*].field",
                        containsInAnyOrder("email", "password", "firstName", "lastName", "phone", "dateOfBirth")));
    }

    @Test
    void refusesPasswordLongerThanBcryptCanRead() throws Exception {
        String thirtyCharactersButNinetyBytes = "\u20ac".repeat(30);
        postJson("/api/v1/auth/register", """
                {"email":"%s","password":"%s","firstName":"A","lastName":"B","phone":"12345678",
                 "dateOfBirth":"1990-01-01"}""".formatted(newEmail(), thirtyCharactersButNinetyBytes))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PASSWORD_TOO_LONG"));
    }

    @Test
    void rollsBackTheLoginWhenTheProfileIsRefused() throws Exception {
        String email = newEmail();
        postJson("/api/v1/auth/register", """
                {"email":"%s","password":"%s","firstName":"Young","lastName":"Person","phone":"12345678",
                 "dateOfBirth":"2020-01-01"}""".formatted(email, PASSWORD))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CUSTOMER_UNDERAGE"));

        assertThat(jdbc.sql("select count(*) from users where email = ?").param(email).query(Long.class).single())
                .isZero();
    }

    @Test
    void parallelRegistrationsCreateOneUser() throws Exception {
        String email = newEmail();
        assertThat(inParallel(() -> register(email).andReturn().getResponse().getStatus()))
                .containsExactlyInAnyOrder(201, 409);
    }

    @Test
    void unknownEmailAndWrongPasswordLookTheSame() throws Exception {
        String email = newEmail();
        register(email);
        String wrongPassword = login(email, "wrong-password").andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        String unknownEmail = login(newEmail(), "wrong-password").andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        assertThat(wrongPassword).isEqualTo(unknownEmail);
    }

    @Test
    void locksAfterFiveWrongPasswordsAndUnlocksLater() throws Exception {
        String email = newEmail();
        register(email);
        for (int i = 0; i < 5; i++) {
            login(email, "wrong-password").andExpect(status().isUnauthorized());
        }
        login(email, PASSWORD).andExpect(status().isUnauthorized());

        jdbc.sql("update users set locked_until = now() - interval '1 second' where email = ?").param(email).update();
        login(email, PASSWORD).andExpect(status().isOk());
        assertThat(jdbc.sql("select count(*) from users where email = ? and locked_until is null").param(email)
                .query(Long.class).single()).isOne();
    }

    @Test
    void refreshCookieIsProtectedAndStoredOnlyAsAHash() throws Exception {
        String email = newEmail();
        register(email);
        String raw = login(email, PASSWORD)
                .andExpect(cookie().httpOnly("finedge_refresh", true))
                .andExpect(cookie().secure("finedge_refresh", true))
                .andExpect(cookie().path("finedge_refresh", "/api/v1/auth"))
                .andExpect(cookie().attribute("finedge_refresh", "SameSite", "Strict"))
                .andReturn().getResponse().getCookie("finedge_refresh").getValue();
        assertThat(jdbc.sql("select count(*) from refresh_tokens where token_hash = ?").param(raw)
                .query(Long.class).single()).isZero();
    }

    @Test
    void reusingARefreshTokenEndsTheWholeSession() throws Exception {
        String email = newEmail();
        register(email);
        Cookie first = refreshCookie(email);
        Cookie second = refresh(first).andExpect(status().isOk()).andReturn()
                .getResponse().getCookie("finedge_refresh");

        refresh(first).andExpect(status().isUnauthorized());
        refresh(second).andExpect(status().isUnauthorized());
    }

    @Test
    void parallelRefreshesCannotBothSucceed() throws Exception {
        String email = newEmail();
        register(email);
        Cookie token = refreshCookie(email);
        assertThat(inParallel(() -> refresh(token).andReturn().getResponse().getStatus()))
                .containsExactlyInAnyOrder(200, 401);
    }

    @Test
    void refusesExpiredRefreshToken() throws Exception {
        String email = newEmail();
        register(email);
        Cookie token = refreshCookie(email);
        jdbc.sql("""
                update refresh_tokens set expires_at = now() - interval '1 second'
                where user_id = (select id from users where email = ?)""").param(email).update();
        refresh(token).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutEndsTheSessionAndCanBeRepeated() throws Exception {
        String email = newEmail();
        register(email);
        Cookie token = refreshCookie(email);
        mvc.perform(post("/api/v1/auth/logout").cookie(token)).andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("finedge_refresh", 0));
        mvc.perform(post("/api/v1/auth/logout").cookie(token)).andExpect(status().isNoContent());
        refresh(token).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/refresh")).andExpect(status().isUnauthorized());
    }

    @Test
    void securityEventsAreAudited() throws Exception {
        String email = newEmail();
        register(email);
        login(email, "wrong-password");
        login(email, PASSWORD);
        assertThat(jdbc.sql("""
                select a.action from audit_logs a join users u on u.id = a.actor_user_id
                where u.email = ? order by a.id""").param(email).query(String.class).list())
                .containsExactly("USER_REGISTERED", "LOGIN_FAILED", "LOGIN_SUCCEEDED");
    }

    private ResultActions refresh(Cookie token) throws Exception {
        return mvc.perform(post("/api/v1/auth/refresh").cookie(token));
    }

    private static List<Integer> inParallel(Callable<Integer> request) throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : pool.invokeAll(List.of(request, request))) {
                statuses.add(future.get());
            }
            return statuses;
        }
    }
}
