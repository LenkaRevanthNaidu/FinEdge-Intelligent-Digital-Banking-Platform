package com.finedge.transaction.web;

import com.finedge.common.web.CurrentUser;
import com.finedge.common.web.PageResponse;
import com.finedge.transaction.api.TransferReversals.Reversal;
import com.finedge.transaction.service.AccountStatementService;
import com.finedge.transaction.service.AccountStatementService.AccountStatement;
import com.finedge.transaction.service.MoneyMovementService;
import com.finedge.transaction.service.MoneyMovementService.DepositCommand;
import com.finedge.transaction.service.MoneyMovementService.TransferCommand;
import com.finedge.transaction.service.ReconciliationService;
import com.finedge.transaction.service.ReconciliationService.ReconciliationReport;
import com.finedge.transaction.service.ReversalService;
import com.finedge.transaction.service.SentCode;
import com.finedge.transaction.service.StatementService;
import com.finedge.transaction.service.StatementService.StatementLine;
import com.finedge.transaction.service.TransactionReceipt;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class TransactionController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    private static final String KEY_FORMAT = "^[A-Za-z0-9-]{8,64}$";

    record TransferRequest(
            @NotNull UUID fromAccountId,
            @NotBlank @Pattern(regexp = "^[0-9]{12}$", message = "must be 12 digits") String toAccountNumber,
            @NotNull @Positive @Digits(integer = 15, fraction = 2) BigDecimal amount,
            @Size(max = 140) String description,
            @Pattern(regexp = "^[0-9]{6}$", message = "must be 6 digits") String otp) {

        TransferCommand toCommand() {
            return new TransferCommand(fromAccountId, toAccountNumber, twoDecimals(amount), clean(description));
        }
    }

    record DepositRequest(
            @NotBlank @Pattern(regexp = "^[0-9]{12}$", message = "must be 12 digits") String toAccountNumber,
            @NotNull @Positive @Digits(integer = 15, fraction = 2) BigDecimal amount,
            @Size(max = 140) String description) {
    }

    /** A bank may not take money back from a customer who does not agree, unless it is confirmed fraud. */
    record ReversalRequest(
            @NotBlank @Size(max = 300) String reason,
            @AssertTrue(message = "the receiver must agree first") boolean receiverAgreed) {
    }

    private final MoneyMovementService movements;
    private final ReversalService reversals;
    private final StatementService statements;
    private final AccountStatementService accountStatements;
    private final StatementPdf statementPdf;
    private final ReconciliationService reconciliation;

    TransactionController(MoneyMovementService movements, ReversalService reversals,
                          StatementService statements, AccountStatementService accountStatements,
                          StatementPdf statementPdf, ReconciliationService reconciliation) {
        this.movements = movements;
        this.reversals = reversals;
        this.statements = statements;
        this.accountStatements = accountStatements;
        this.statementPdf = statementPdf;
        this.reconciliation = reconciliation;
    }

    @PostMapping("/transfers")
    @PreAuthorize("hasAuthority('TRANSFER_CREATE')")
    ResponseEntity<TransactionReceipt> transfer(
            @RequestHeader(IDEMPOTENCY_KEY) @Pattern(regexp = KEY_FORMAT) String idempotencyKey,
            @Valid @RequestBody TransferRequest request, Authentication authentication) {
        return respond(movements.transfer(CurrentUser.id(authentication), idempotencyKey,
                request.toCommand(), request.otp()));
    }

    /** Called with the key and body of a transfer that answered OTP_REQUIRED. Also sends a new code. */
    @PostMapping("/transfers/otp")
    @PreAuthorize("hasAuthority('TRANSFER_CREATE')")
    @ResponseStatus(HttpStatus.CREATED)
    SentCode sendCode(
            @RequestHeader(IDEMPOTENCY_KEY) @Pattern(regexp = KEY_FORMAT) String idempotencyKey,
            @Valid @RequestBody TransferRequest request, Authentication authentication) {
        return movements.sendCode(CurrentUser.id(authentication), idempotencyKey, request.toCommand());
    }

    @PostMapping("/transfers/{transferId}/reversals")
    @PreAuthorize("hasAuthority('TRANSFER_REVERSE')")
    ResponseEntity<Reversal> reverse(
            @PathVariable UUID transferId,
            @RequestHeader(IDEMPOTENCY_KEY) @Pattern(regexp = KEY_FORMAT) String idempotencyKey,
            @Valid @RequestBody ReversalRequest request, Authentication authentication) {
        Reversal reversal = reversals.reverseWrongTransfer(CurrentUser.id(authentication), idempotencyKey, transferId,
                request.reason().strip());
        return ResponseEntity.status(reversal.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(reversal);
    }

    @PostMapping("/deposits")
    @PreAuthorize("hasAuthority('CASH_DEPOSIT')")
    ResponseEntity<TransactionReceipt> deposit(
            @RequestHeader(IDEMPOTENCY_KEY) @Pattern(regexp = KEY_FORMAT) String idempotencyKey,
            @Valid @RequestBody DepositRequest request, Authentication authentication) {
        return respond(movements.deposit(CurrentUser.id(authentication), idempotencyKey,
                new DepositCommand(request.toAccountNumber(), twoDecimals(request.amount()),
                        clean(request.description()))));
    }

    @GetMapping("/accounts/{accountId}/transactions")
    @PreAuthorize("hasAnyAuthority('ACCOUNT_READ_OWN', 'CUSTOMER_READ_ASSIGNED')")
    PageResponse<StatementLine> history(
            @PathVariable UUID accountId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            Authentication authentication) {
        return PageResponse.from(statements.history(CurrentUser.id(authentication), accountId, from, to, page, size));
    }

    /** Both dates are included. The file is made for this one answer and never saved on the server. */
    @GetMapping(value = "/accounts/{accountId}/statement", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAuthority('ACCOUNT_READ_OWN')")
    ResponseEntity<byte[]> statement(
            @PathVariable UUID accountId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        AccountStatement statement =
                accountStatements.create(CurrentUser.id(authentication), accountId, from, to);
        ContentDisposition attachment = ContentDisposition.attachment()
                .filename("FinEdge-statement-%s-to-%s.pdf".formatted(from, to)).build();
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, attachment.toString())
                .body(statementPdf.render(statement));
    }

    @GetMapping("/reports/reconciliation")
    @PreAuthorize("hasAuthority('REPORT_READ')")
    ReconciliationReport reconcile() {
        return reconciliation.reconcile();
    }

    /** 201 when money moved now, 200 when this is the answer to a repeated request. */
    private static ResponseEntity<TransactionReceipt> respond(TransactionReceipt receipt) {
        return ResponseEntity.status(receipt.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(receipt);
    }

    /** 100 becomes 100.00. UNNECESSARY means "fail rather than round"; @Digits already refused 100.001. */
    private static BigDecimal twoDecimals(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static String clean(String description) {
        return description == null || description.isBlank() ? null : description.strip();
    }
}
