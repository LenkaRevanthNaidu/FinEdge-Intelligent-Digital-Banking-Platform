package com.finedge.common.web;

import java.util.UUID;
import org.springframework.security.core.Authentication;

/** Reads the caller from the verified JWT. Never take a user id from the request body instead. */
public final class CurrentUser {

    private CurrentUser() {
    }

    /** The JWT subject is the user id, and Spring exposes it as the authentication name. */
    public static UUID id(Authentication authentication) {
        return UUID.fromString(authentication.getName());
    }

    public static boolean has(Authentication authentication, String authority) {
        return authentication.getAuthorities().stream()
                .anyMatch(granted -> granted.getAuthority().equals(authority));
    }
}
