package com.finedge.fraud.web;

import com.finedge.common.web.CurrentUser;
import com.finedge.common.web.PageResponse;
import com.finedge.fraud.domain.FraudAlertStatus;
import com.finedge.fraud.service.FraudAlertView;
import com.finedge.fraud.service.FraudInvestigationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/fraud/alerts")
@PreAuthorize("hasAuthority('FRAUD_INVESTIGATE')")
class FraudController {

    record CloseRequest(@NotNull Boolean confirmedFraud, @NotBlank @Size(max = 1000) String notes) {
    }

    private final FraudInvestigationService investigations;

    FraudController(FraudInvestigationService investigations) {
        this.investigations = investigations;
    }

    @GetMapping
    PageResponse<FraudAlertView> list(@RequestParam(defaultValue = "OPEN") FraudAlertStatus status,
                                      @RequestParam(defaultValue = "0") @Min(0) int page,
                                      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.from(investigations.list(status, page, size));
    }

    @GetMapping("/{id}")
    FraudAlertView byId(@PathVariable UUID id) {
        return investigations.get(id);
    }

    @PostMapping("/{id}/investigate")
    FraudAlertView investigate(@PathVariable UUID id, Authentication authentication) {
        return investigations.start(CurrentUser.id(authentication), id);
    }

    @PostMapping("/{id}/freeze-account")
    FraudAlertView freezeAccount(@PathVariable UUID id, Authentication authentication) {
        return investigations.freezeAccount(CurrentUser.id(authentication), id);
    }

    /** Can be repeated with a new key until the whole transfer is returned. */
    @PostMapping("/{id}/return-money")
    FraudAlertView returnMoney(@PathVariable UUID id,
                               @RequestHeader("Idempotency-Key") @Pattern(regexp = "^[A-Za-z0-9-]{8,64}$") String key,
                               Authentication authentication) {
        return investigations.returnMoney(CurrentUser.id(authentication), key, id);
    }

    @PostMapping("/{id}/close")
    FraudAlertView close(@PathVariable UUID id, @Valid @RequestBody CloseRequest request,
                         Authentication authentication) {
        return investigations.close(CurrentUser.id(authentication), id, request.confirmedFraud(), request.notes());
    }
}
