package com.finedge.payment.web;

import com.finedge.common.web.CurrentUser;
import com.finedge.payment.domain.PaymentOrder;
import com.finedge.payment.domain.PaymentOutcome;
import com.finedge.payment.domain.PaymentStatus;
import com.finedge.payment.service.PaymentService;
import com.finedge.payment.service.PaymentService.Checkout;
import com.finedge.payment.service.PaymentService.Settings;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payments")
class PaymentController {

    record StartRequest(@NotNull UUID accountId,
                        @NotNull @Positive @Digits(integer = 15, fraction = 2) BigDecimal amount) {
    }

    record StartInstalmentRequest(@NotNull UUID loanId, @Min(1) int instalmentNumber) {
    }

    record ConfirmRequest(@NotBlank @Size(max = 64) String razorpayPaymentId,
                          @NotBlank @Size(max = 128) String razorpaySignature) {
    }

    record PaymentView(UUID id, UUID accountId, UUID loanId, Integer instalmentNumber,
                       BigDecimal amount, PaymentStatus status, PaymentOutcome outcome, UUID transactionId,
                       Instant createdAt, Instant paidAt) {

        static PaymentView from(PaymentOrder order) {
            return new PaymentView(order.getId(), order.getAccountId(), order.getLoanId(),
                    order.getInstalmentNumber(), order.getAmount(), order.getStatus(), order.getOutcome(),
                    order.getTransactionId(), order.getCreatedAt(), order.getPaidAt());
        }
    }

    private final PaymentService payments;

    PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    @GetMapping("/settings")
    @PreAuthorize("hasAuthority('PAYMENT_CREATE')")
    Settings settings() {
        return payments.settings();
    }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PAYMENT_CREATE')")
    Checkout start(@Valid @RequestBody StartRequest request, Authentication authentication) {
        return payments.start(CurrentUser.id(authentication), request.accountId(),
                request.amount().setScale(2, RoundingMode.UNNECESSARY));
    }

    @PostMapping("/loan-instalments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PAYMENT_CREATE')")
    Checkout startInstalment(@Valid @RequestBody StartInstalmentRequest request, Authentication authentication) {
        return payments.startInstalment(CurrentUser.id(authentication), request.loanId(), request.instalmentNumber());
    }

    @GetMapping("/orders")
    @PreAuthorize("hasAuthority('PAYMENT_CREATE')")
    List<PaymentView> mine(Authentication authentication) {
        return payments.listOwn(CurrentUser.id(authentication)).stream().map(PaymentView::from).toList();
    }

    @PostMapping("/orders/{id}/confirm")
    @PreAuthorize("hasAuthority('PAYMENT_CREATE')")
    PaymentView confirm(@PathVariable UUID id, @Valid @RequestBody ConfirmRequest request,
                        Authentication authentication) {
        return PaymentView.from(payments.confirm(CurrentUser.id(authentication), id, request.razorpayPaymentId(),
                request.razorpaySignature()));
    }

    @PostMapping("/orders/{id}/check")
    @PreAuthorize("hasAuthority('PAYMENT_CREATE')")
    PaymentView check(@PathVariable UUID id, Authentication authentication) {
        return PaymentView.from(payments.check(CurrentUser.id(authentication), id));
    }

    /** Called by Razorpay's servers, not by our website. byte[] keeps the body exactly as it was signed. */
    @PostMapping("/razorpay/webhook")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void webhook(@RequestBody byte[] body,
                 @RequestHeader(name = "X-Razorpay-Signature", required = false) String signature) {
        payments.receiveWebhook(body, signature);
    }
}
