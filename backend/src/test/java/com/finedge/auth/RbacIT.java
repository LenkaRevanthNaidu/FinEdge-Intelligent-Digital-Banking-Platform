package com.finedge.auth;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.AbstractIT;
import com.finedge.auth.domain.RoleName;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class RbacIT extends AbstractIT {

    private static final String USERS = "/api/v1/admin/users";

    @Test
    void anonymousVisitorsGet401AndUnknownPathsAreClosedToo() throws Exception {
        mvc.perform(get(USERS)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/v1/not-built-yet")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void tokenSignedWithAnotherKeyIsRefused() throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer("finedge").subject(UUID.randomUUID().toString())
                .expirationTime(Date.from(Instant.now().plusSeconds(600)))
                .claim("authorities", List.of("ROLE_ADMIN", "USER_READ")).build();
        SignedJWT forged = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        forged.sign(new MACSigner("an-attacker-key-that-is-32-bytes-long!!"));
        mvc.perform(get(USERS).header("Authorization", bearer(forged.serialize())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void customerCannotUseAdminEndpoints() throws Exception {
        String email = newEmail();
        register(email);
        String token = bearer(accessToken(email));
        mvc.perform(get(USERS).header("Authorization", token)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        createStaff(token, newEmail(), "ADMIN").andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @EnumSource(value = RoleName.class, names = {"BANK_EMPLOYEE", "LOAN_OFFICER", "FRAUD_ANALYST"})
    void staffCanLogInButCannotManageUsersOrReadCustomers(RoleName role) throws Exception {
        String email = newEmail();
        createStaff(admin(), email, role.name()).andExpect(status().isCreated())
                .andExpect(jsonPath("$.roles[0]").value(role.name()));
        String token = bearer(accessToken(email));
        mvc.perform(get(USERS).header("Authorization", token)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/customers/me").header("Authorization", token)).andExpect(status().isForbidden());
    }

    @Test
    void adminListsUsersButCannotCreateACustomer() throws Exception {
        // All test classes share one database and the newest users come first, so look for a new one.
        String newest = newEmail();
        createStaff(admin(), newest, "LOAN_OFFICER").andExpect(status().isCreated());
        mvc.perform(get(USERS).param("size", "100").header("Authorization", admin())).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].email", hasItem(newest)));
        mvc.perform(get(USERS).param("size", "101").header("Authorization", admin()))
                .andExpect(status().isBadRequest());
        createStaff(admin(), newEmail(), "CUSTOMER").andExpect(status().isBadRequest());
    }

    @Test
    void customerReadsOnlyTheirOwnProfileAndAdminReadsAny() throws Exception {
        String owner = newEmail();
        String stranger = newEmail();
        register(owner);
        register(stranger);
        String ownerToken = bearer(accessToken(owner));
        String customerId = read(mvc.perform(get("/api/v1/customers/me").header("Authorization", ownerToken))
                .andReturn(), "$.id");
        String path = "/api/v1/customers/" + customerId;

        mvc.perform(get(path).header("Authorization", ownerToken)).andExpect(status().isOk());
        mvc.perform(get(path).header("Authorization", admin())).andExpect(status().isOk());
        mvc.perform(get(path).header("Authorization", bearer(accessToken(stranger))))
                .andExpect(status().isNotFound());
    }

    @Test
    void disablingAUserEndsTheirSessionsAndBlocksLogin() throws Exception {
        String email = newEmail();
        String userId = read(register(email).andReturn(), "$.id");
        Cookie session = refreshCookie(email);

        setStatus(userId, "DISABLED").andExpect(status().isOk());
        mvc.perform(post("/api/v1/auth/refresh").cookie(session)).andExpect(status().isUnauthorized());
        login(email, PASSWORD).andExpect(status().isUnauthorized());

        setStatus(userId, "ACTIVE").andExpect(status().isOk());
        login(email, PASSWORD).andExpect(status().isOk());
    }

    @Test
    void adminCannotDisableThemselves() throws Exception {
        String adminId = jdbc.sql("select id from users where email = ?").param(ADMIN_EMAIL)
                .query(UUID.class).single().toString();
        setStatus(adminId, "DISABLED").andExpect(status().isConflict());
    }

    private ResultActions createStaff(String authorization, String email, String role) throws Exception {
        return mvc.perform(post(USERS).header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\",\"role\":\"%s\"}".formatted(email, PASSWORD, role)));
    }

    private ResultActions setStatus(String userId, String value) throws Exception {
        return mvc.perform(put(USERS + "/" + userId + "/status").header("Authorization", admin())
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + value + "\"}"));
    }
}
