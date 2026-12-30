package com.finedge.auth.web;

import com.finedge.auth.service.EmailConfirmationService;
import com.finedge.auth.service.EmailConfirmationService.DemoCode;
import com.finedge.auth.service.EmailConfirmationService.Status;
import com.finedge.common.web.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Always about the caller's own address. The address itself is never taken from the request. */
@RestController
@RequestMapping("/api/v1/email-confirmation")
@PreAuthorize("isAuthenticated()")
class EmailConfirmationController {

    record ConfirmRequest(@NotNull @Pattern(regexp = "[0-9]{6}", message = "must be 6 digits") String code) {
    }

    private final EmailConfirmationService confirmations;

    EmailConfirmationController(EmailConfirmationService confirmations) {
        this.confirmations = confirmations;
    }

    @GetMapping
    Status status(Authentication authentication) {
        return confirmations.status(CurrentUser.id(authentication));
    }

    /** 202: accepted, the mail follows through Kafka. */
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    Status requestCode(Authentication authentication) {
        return confirmations.requestCode(CurrentUser.id(authentication));
    }

    /** For demos: the answer holds the code instead of a mail. */
    @PostMapping("/demo-code")
    DemoCode showCode(Authentication authentication) {
        return confirmations.showCode(CurrentUser.id(authentication));
    }

    @PostMapping("/confirm")
    Status confirm(@Valid @RequestBody ConfirmRequest request, Authentication authentication) {
        return confirmations.confirm(CurrentUser.id(authentication), request.code());
    }
}
