package com.finedge.auth.web;

import com.finedge.auth.config.SecurityProperties;
import com.finedge.auth.service.AuthService;
import com.finedge.auth.service.AuthService.RegisterCommand;
import com.finedge.auth.service.AuthService.Session;
import com.finedge.auth.service.InvalidRefreshTokenException;
import com.finedge.auth.service.UserView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    static final String REFRESH_COOKIE = "finedge_refresh";

    record RegisterRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 12, max = 72) String password,
            @NotBlank @Size(max = 80) String firstName,
            @NotBlank @Size(max = 80) String lastName,
            @NotBlank @Pattern(regexp = "^\\+?[0-9]{8,15}$", message = "must be 8 to 15 digits") String phone,
            @NotNull @Past LocalDate dateOfBirth) {
    }

    record LoginRequest(@NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 200) String password) {
    }

    record TokenResponse(String accessToken, String tokenType, long expiresInSeconds, UserView user) {
    }

    private final AuthService authService;
    private final SecurityProperties properties;
    private final Clock clock;

    AuthController(AuthService authService, SecurityProperties properties, Clock clock) {
        this.authService = authService;
        this.properties = properties;
        this.clock = clock;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    UserView register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(new RegisterCommand(request.email(), request.password(), request.firstName(),
                request.lastName(), request.phone(), request.dateOfBirth()));
    }

    @PostMapping("/login")
    ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
        return respond(authService.login(request.email(), request.password()));
    }

    @PostMapping("/refresh")
    ResponseEntity<TokenResponse> refresh(@CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        if (refreshToken == null) {
            throw new InvalidRefreshTokenException();
        }
        return respond(authService.refresh(refreshToken));
    }

    @PostMapping("/logout")
    ResponseEntity<Void> logout(@CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        if (refreshToken != null) {
            authService.logout(refreshToken);
        }
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO))
                .build();
    }

    private ResponseEntity<TokenResponse> respond(Session session) {
        Duration remaining = Duration.between(clock.instant(), session.refreshExpiresAt());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, cookie(session.refreshToken(), remaining))
                .body(new TokenResponse(session.accessToken(), "Bearer", properties.accessTokenTtl().toSeconds(),
                        session.user()));
    }

    /** HttpOnly keeps the long-lived token out of JavaScript's reach, so an XSS bug cannot read it. */
    private String cookie(String value, Duration maxAge) {
        return ResponseCookie.from(REFRESH_COOKIE, value)
                .httpOnly(true)
                .secure(properties.refreshCookieSecure())
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(maxAge)
                .build().toString();
    }
}
