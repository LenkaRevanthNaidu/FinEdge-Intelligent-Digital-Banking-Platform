package com.finedge.loan.web;

import com.finedge.common.web.CurrentUser;
import com.finedge.common.web.PageResponse;
import com.finedge.loan.domain.LoanApplication;
import com.finedge.loan.domain.LoanStatus;
import com.finedge.loan.domain.LoanType;
import com.finedge.loan.service.LoanProperties.Product;
import com.finedge.loan.service.LoanService;
import com.finedge.loan.service.LoanService.ApplyCommand;
import com.finedge.loan.service.LoanService.Quote;
import com.finedge.loan.service.LoanService.ReviewItem;
import com.finedge.loan.service.LoanView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/loans")
class LoanController {

    record QuoteRequest(@NotNull LoanType type,
                        @NotNull @Positive @Digits(integer = 15, fraction = 2) BigDecimal amount,
                        @Min(3) @Max(600) int termMonths) {
    }

    record ApplyRequest(@NotNull LoanType type,
                        @NotNull @Positive @Digits(integer = 15, fraction = 2) BigDecimal amount,
                        @Min(3) @Max(600) int termMonths,
                        @NotNull @Positive @Digits(integer = 15, fraction = 2) BigDecimal monthlyIncome,
                        @NotNull UUID accountId) {
    }

    record RejectRequest(@NotBlank @Size(max = 300) String reason) {
    }

    record PayRequest(@NotNull UUID fromAccountId) {
    }

    record LoanListItem(UUID id, UUID customerId, LoanType type, LoanStatus status, BigDecimal amount,
                        int termMonths, BigDecimal annualRate, BigDecimal monthlyInstalment, Instant submittedAt) {

        static LoanListItem from(LoanApplication loan) {
            return new LoanListItem(loan.getId(), loan.getCustomerId(), loan.getLoanType(), loan.getStatus(),
                    loan.getAmount(), loan.getTermMonths(), loan.getAnnualRate(), loan.getMonthlyInstalment(),
                    loan.getSubmittedAt());
        }
    }

    /** What an officer sees in a list. The customer's own list needs no name. */
    record LoanReviewItem(UUID id, UUID customerId, String customerName, LoanType type, LoanStatus status,
                          BigDecimal amount, int termMonths, BigDecimal annualRate, BigDecimal monthlyInstalment,
                          Instant submittedAt) {

        static LoanReviewItem from(ReviewItem item) {
            LoanApplication loan = item.loan();
            return new LoanReviewItem(loan.getId(), loan.getCustomerId(), item.customerName(), loan.getLoanType(),
                    loan.getStatus(), loan.getAmount(), loan.getTermMonths(), loan.getAnnualRate(),
                    loan.getMonthlyInstalment(), loan.getSubmittedAt());
        }
    }

    private final LoanService loanService;

    LoanController(LoanService loanService) {
        this.loanService = loanService;
    }

    @GetMapping("/products")
    @PreAuthorize("hasAnyAuthority('LOAN_APPLY', 'LOAN_REVIEW')")
    Map<LoanType, Product> products() {
        return loanService.products();
    }

    @PostMapping("/quote")
    @PreAuthorize("hasAnyAuthority('LOAN_APPLY', 'LOAN_REVIEW')")
    Quote quote(@Valid @RequestBody QuoteRequest request) {
        return loanService.quote(request.type(), twoDecimals(request.amount()), request.termMonths());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LOAN_APPLY')")
    LoanListItem apply(@Valid @RequestBody ApplyRequest request, Authentication authentication) {
        return LoanListItem.from(loanService.apply(CurrentUser.id(authentication), new ApplyCommand(request.type(),
                twoDecimals(request.amount()), request.termMonths(), twoDecimals(request.monthlyIncome()),
                request.accountId())));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('LOAN_APPLY')")
    List<LoanListItem> mine(Authentication authentication) {
        return loanService.listOwn(CurrentUser.id(authentication)).stream().map(LoanListItem::from).toList();
    }

    @GetMapping("/review")
    @PreAuthorize("hasAuthority('LOAN_REVIEW')")
    PageResponse<LoanReviewItem> forReview(@RequestParam(defaultValue = "PENDING") LoanStatus status,
                                           @RequestParam(defaultValue = "0") @Min(0) int page,
                                           @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.from(loanService.listForReview(status, page, size).map(LoanReviewItem::from));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('LOAN_APPLY', 'LOAN_REVIEW')")
    LoanView byId(@PathVariable UUID id, Authentication authentication) {
        return loanService.get(CurrentUser.id(authentication), CurrentUser.has(authentication, "LOAN_REVIEW"), id);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('LOAN_REVIEW')")
    LoanView approve(@PathVariable UUID id, Authentication authentication) {
        return loanService.approve(CurrentUser.id(authentication), id);
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('LOAN_REVIEW')")
    LoanView reject(@PathVariable UUID id, @Valid @RequestBody RejectRequest request, Authentication authentication) {
        return loanService.reject(CurrentUser.id(authentication), id, request.reason());
    }

    @PostMapping("/{id}/repayments/{number}/pay")
    @PreAuthorize("hasAuthority('LOAN_APPLY')")
    LoanView pay(@PathVariable UUID id, @PathVariable int number, @Valid @RequestBody PayRequest request,
                 Authentication authentication) {
        return loanService.payInstalment(CurrentUser.id(authentication), id, number, request.fromAccountId());
    }

    private static BigDecimal twoDecimals(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }
}
