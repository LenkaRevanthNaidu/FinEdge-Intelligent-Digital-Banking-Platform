package com.finedge.account.web;

import com.finedge.account.domain.AccountStatus;
import com.finedge.account.domain.AccountType;
import com.finedge.account.domain.BankAccount;
import com.finedge.account.service.AccountService;
import com.finedge.account.service.AccountSummary;
import com.finedge.account.service.AccountSummaryService;
import com.finedge.common.web.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class AccountController {

    record OpenAccountRequest(@NotNull AccountType type) {
    }

    record ChangeStatusRequest(@NotNull AccountStatus status, @NotBlank @Size(max = 300) String reason) {
    }

    record AccountResponse(UUID id, String accountNumber, AccountType type, AccountStatus status,
                           BigDecimal balance, Instant openedAt) {

        static AccountResponse from(BankAccount account) {
            return new AccountResponse(account.getId(), account.getAccountNumber(), account.getAccountType(),
                    account.getStatus(), account.getBalance(), account.getCreatedAt());
        }
    }

    private final AccountService accountService;
    private final AccountSummaryService summaries;

    AccountController(AccountService accountService, AccountSummaryService summaries) {
        this.accountService = accountService;
        this.summaries = summaries;
    }

    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ACCOUNT_OPEN')")
    AccountResponse open(@Valid @RequestBody OpenAccountRequest request, Authentication authentication) {
        return AccountResponse.from(accountService.open(CurrentUser.id(authentication), request.type()));
    }

    @GetMapping("/accounts")
    @PreAuthorize("hasAuthority('ACCOUNT_READ_OWN')")
    List<AccountResponse> mine(Authentication authentication) {
        return accountService.listOwn(CurrentUser.id(authentication)).stream().map(AccountResponse::from).toList();
    }

    /** For the dashboard. It may come from the cache, so nothing that moves money may rely on it. */
    @GetMapping("/accounts/summary")
    @PreAuthorize("hasAuthority('ACCOUNT_READ_OWN')")
    AccountSummary summary(Authentication authentication) {
        return summaries.forUser(CurrentUser.id(authentication));
    }

    @GetMapping("/accounts/{id}")
    @PreAuthorize("hasAnyAuthority('ACCOUNT_READ_OWN', 'CUSTOMER_READ_ASSIGNED')")
    AccountResponse byId(@PathVariable UUID id, Authentication authentication) {
        return AccountResponse.from(accountService.get(CurrentUser.id(authentication), id));
    }

    @GetMapping("/customers/{customerId}/accounts")
    @PreAuthorize("hasAuthority('CUSTOMER_READ_ASSIGNED')")
    List<AccountResponse> ofCustomer(@PathVariable UUID customerId, Authentication authentication) {
        return accountService.listForAssignedCustomer(CurrentUser.id(authentication), customerId).stream()
                .map(AccountResponse::from).toList();
    }

    @PutMapping("/accounts/{id}/status")
    @PreAuthorize("hasAuthority('ACCOUNT_FREEZE')")
    AccountResponse changeStatus(@PathVariable UUID id, @Valid @RequestBody ChangeStatusRequest request,
                                 Authentication authentication) {
        return AccountResponse.from(accountService.changeStatus(CurrentUser.id(authentication), id,
                request.status(), request.reason()));
    }
}
