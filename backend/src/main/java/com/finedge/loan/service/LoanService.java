package com.finedge.loan.service;

import com.finedge.account.api.AccountDirectory;
import com.finedge.common.audit.AuditService;
import com.finedge.common.error.ApiException;
import com.finedge.common.messaging.EventOutbox;
import com.finedge.customer.api.CustomerDirectory;
import com.finedge.customer.api.CustomerDirectory.CustomerSummary;
import com.finedge.loan.api.LoanEvents;
import com.finedge.loan.api.LoanEvents.LoanApproved;
import com.finedge.loan.api.LoanEvents.LoanInstalmentPaid;
import com.finedge.loan.api.LoanEvents.LoanRejected;
import com.finedge.loan.api.LoanInstalments;
import com.finedge.loan.domain.EmiCalculator;
import com.finedge.loan.domain.EmiCalculator.Instalment;
import com.finedge.loan.domain.LoanApplication;
import com.finedge.loan.domain.LoanApplicationRepository;
import com.finedge.loan.domain.LoanRepayment;
import com.finedge.loan.domain.LoanStatus;
import com.finedge.loan.domain.LoanType;
import com.finedge.loan.service.LoanProperties.Product;
import com.finedge.transaction.api.LoanPostings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LoanService implements LoanInstalments {

    public record ApplyCommand(LoanType type, BigDecimal amount, int termMonths, BigDecimal monthlyIncome,
                               UUID accountId) {
    }

    public record Quote(LoanType type, BigDecimal amount, int termMonths, BigDecimal annualRate,
                        BigDecimal monthlyInstalment, BigDecimal totalInterest, BigDecimal totalPayable) {
    }

    public record ReviewItem(LoanApplication loan, String customerName) {
    }

    private final LoanApplicationRepository loans;
    private final CustomerDirectory customers;
    private final AccountDirectory accounts;
    private final LoanPostings postings;
    private final AuditService audit;
    private final EventOutbox outbox;
    private final LoanProperties properties;
    private final Clock clock;

    LoanService(LoanApplicationRepository loans, CustomerDirectory customers, AccountDirectory accounts,
                LoanPostings postings, AuditService audit, EventOutbox outbox, LoanProperties properties,
                Clock clock) {
        this.loans = loans;
        this.customers = customers;
        this.accounts = accounts;
        this.postings = postings;
        this.audit = audit;
        this.outbox = outbox;
        this.properties = properties;
        this.clock = clock;
    }

    public Map<LoanType, Product> products() {
        return properties.products();
    }

    /** The EMI calculator. It saves nothing. */
    public Quote quote(LoanType type, BigDecimal amount, int termMonths) {
        Product product = productFor(type, amount, termMonths);
        List<Instalment> schedule = EmiCalculator.schedule(amount, product.annualRate(), termMonths, today());
        BigDecimal interest = schedule.stream().map(Instalment::interest).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Quote(type, amount, termMonths, product.annualRate(), schedule.getFirst().amount(), interest,
                amount.add(interest));
    }

    @Transactional
    public LoanApplication apply(UUID userId, ApplyCommand command) {
        CustomerSummary customer = customer(userId);
        if (!customer.kycVerified()) {
            throw rule("KYC_REQUIRED", "Your KYC must be verified before you can apply for a loan.");
        }
        accounts.findOwnedBy(command.accountId(), customer.id()).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Account not found."));
        if (loans.existsByCustomerIdAndStatus(customer.id(), LoanStatus.PENDING)) {
            throw alreadyPending();
        }
        Product product = productFor(command.type(), command.amount(), command.termMonths());
        LoanApplication application = new LoanApplication(customer.id(), command.accountId(), command.type(),
                command.amount(), command.termMonths(), product.annualRate(), command.monthlyIncome(),
                clock.instant());
        requireAffordable(application);
        try {
            loans.saveAndFlush(application);
        } catch (DataIntegrityViolationException ex) {
            // Two requests passed the check together. uk_loan_applications_one_pending stopped the second.
            throw alreadyPending();
        }
        audit.record(userId, "LOAN_APPLIED", "LOAN", application.getId(), Map.of("type", command.type().name()));
        return application;
    }

    @Transactional(readOnly = true)
    public List<LoanApplication> listOwn(UUID userId) {
        return loans.findByCustomerIdOrderBySubmittedAtDesc(customer(userId).id());
    }

    @Transactional(readOnly = true)
    public Page<ReviewItem> listForReview(LoanStatus status, int page, int size) {
        Page<LoanApplication> found = loans.findByStatusOrderBySubmittedAt(status, PageRequest.of(page, size));
        Map<UUID, String> names = customers.fullNames(
                found.getContent().stream().map(LoanApplication::getCustomerId).distinct().toList());
        return found.map(loan -> new ReviewItem(loan, names.get(loan.getCustomerId())));
    }

    /** Loan officers see every application. A customer sees only their own. */
    @Transactional(readOnly = true)
    public LoanView get(UUID userId, boolean canReview, UUID loanId) {
        return loans.findById(loanId)
                .filter(loan -> canReview || customers.findById(loan.getCustomerId())
                        .filter(owner -> owner.isOwnedBy(userId)).isPresent())
                .map(this::view).orElseThrow(LoanService::notFound);
    }

    /** One transaction: the decision, the schedule and the money are saved together or not at all. */
    @Transactional
    public LoanView approve(UUID officerId, UUID loanId) {
        LoanApplication loan = loans.lock(loanId).orElseThrow(LoanService::notFound);
        loan.approve(officerId, EmiCalculator.schedule(loan.getAmount(), loan.getAnnualRate(),
                loan.getTermMonths(), today()), clock.instant());
        loan.recordPayOut(postings.payOut(loanId, officerId, loan.getAccountId(), loan.getAmount()));
        audit.record(officerId, "LOAN_APPROVED", "LOAN", loanId, Map.of());
        outbox.add(LoanEvents.TOPIC, loanId, new LoanApproved(loanId, ownerOf(loan), loan.getAmount(),
                loan.getMonthlyInstalment(), loan.getTermMonths()));
        return view(loan);
    }

    @Transactional
    public LoanView reject(UUID officerId, UUID loanId, String reason) {
        LoanApplication loan = loans.lock(loanId).orElseThrow(LoanService::notFound);
        loan.reject(officerId, reason.strip(), clock.instant());
        audit.record(officerId, "LOAN_REJECTED", "LOAN", loanId, Map.of("reason", reason.strip()));
        outbox.add(LoanEvents.TOPIC, loanId, new LoanRejected(loanId, ownerOf(loan), loan.getAmount(), reason.strip()));
        return view(loan);
    }

    /**
     * Paying the same instalment again changes nothing and returns the loan as it is. The instalment
     * number does the job that the Idempotency-Key header does for transfers.
     */
    @Transactional
    public LoanView payInstalment(UUID userId, UUID loanId, int number, UUID fromAccountId) {
        CustomerSummary customer = customer(userId);
        LoanApplication loan = loans.lockOwn(loanId, customer.id()).orElseThrow(LoanService::notFound);
        LoanRepayment instalment = loan.instalmentToPay(number);
        if (instalment.isPaid()) {
            return view(loan);
        }
        accounts.findOwnedBy(fromAccountId, customer.id()).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Account not found."));
        UUID transactionId = postings.collect(loanId, number, userId, fromAccountId, instalment.getAmount());
        recordPayment(userId, loan, instalment, transactionId);
        return view(loan);
    }

    @Override
    @Transactional(readOnly = true)
    public InstalmentDue due(UUID userId, UUID loanId, int number) {
        LoanApplication loan = loans.findById(loanId)
                .filter(found -> found.getCustomerId().equals(customer(userId).id())).orElseThrow(LoanService::notFound);
        LoanRepayment instalment = loan.instalmentToPay(number);
        if (instalment.isPaid()) {
            throw new ApiException(HttpStatus.CONFLICT, "INSTALMENT_ALREADY_PAID", "This instalment is already paid.");
        }
        return new InstalmentDue(instalment.getAmount(), loan.getAccountId());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<UUID> payOnline(UUID userId, UUID loanId, int number) {
        LoanApplication loan = loans.lockOwn(loanId, customer(userId).id()).orElseThrow(LoanService::notFound);
        LoanRepayment instalment = loan.instalmentToPay(number);
        if (instalment.isPaid()) {
            return Optional.empty();
        }
        UUID transactionId = postings.collectOnline(loanId, number, userId, instalment.getAmount());
        recordPayment(userId, loan, instalment, transactionId);
        return Optional.of(transactionId);
    }

    private void recordPayment(UUID userId, LoanApplication loan, LoanRepayment instalment, UUID transactionId) {
        int number = instalment.getInstalmentNumber();
        loan.recordPayment(instalment, transactionId, clock.instant());
        audit.record(userId, "LOAN_INSTALMENT_PAID", "LOAN", loan.getId(), Map.of("instalment", number));
        outbox.add(LoanEvents.TOPIC, loan.getId(), new LoanInstalmentPaid(loan.getId(), userId, number,
                loan.getTermMonths(), instalment.getAmount(), loan.getStatus() == LoanStatus.CLOSED));
    }

    private Product productFor(LoanType type, BigDecimal amount, int termMonths) {
        Product product = properties.products().get(type);
        if (amount.compareTo(properties.minimumAmount()) < 0 || amount.compareTo(product.maxAmount()) > 0) {
            throw rule("LOAN_AMOUNT_NOT_ALLOWED", "This loan can be between " + properties.minimumAmount().toPlainString()
                    + " and " + product.maxAmount().toPlainString() + ".");
        }
        if (termMonths > product.maxMonths()) {
            throw rule("LOAN_TERM_NOT_ALLOWED", "This loan can run for at most " + product.maxMonths() + " months.");
        }
        return product;
    }

    /** All instalments together, old and new, may use only part of the monthly income. */
    private void requireAffordable(LoanApplication application) {
        BigDecimal existing = Optional.ofNullable(loans.sumActiveInstalments(application.getCustomerId()))
                .orElse(BigDecimal.ZERO);
        BigDecimal allowed = application.getMonthlyIncome().multiply(properties.maxEmiShareOfIncome())
                .setScale(2, RoundingMode.DOWN);
        if (existing.add(application.getMonthlyInstalment()).compareTo(allowed) > 0) {
            throw rule("NOT_ELIGIBLE", "The monthly instalments would be " + existing.add(
                    application.getMonthlyInstalment()).toPlainString() + ", but your income allows at most "
                    + allowed.toPlainString() + ".");
        }
    }

    private LoanView view(LoanApplication loan) {
        CustomerSummary owner = customers.findById(loan.getCustomerId()).orElseThrow();
        return LoanView.from(loan, owner.fullName(), today());
    }

    private UUID ownerOf(LoanApplication loan) {
        return customers.findById(loan.getCustomerId()).orElseThrow().userId();
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(properties.bankZone()));
    }

    private CustomerSummary customer(UUID userId) {
        return customers.findByUserId(userId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Customer not found."));
    }

    private static ApiException alreadyPending() {
        return new ApiException(HttpStatus.CONFLICT, "LOAN_ALREADY_PENDING",
                "You already have an application waiting for a decision.");
    }

    private static ApiException rule(String code, String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "LOAN_NOT_FOUND", "Loan not found.");
    }
}
