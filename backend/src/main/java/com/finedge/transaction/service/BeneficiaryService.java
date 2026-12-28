package com.finedge.transaction.service;

import com.finedge.account.api.AccountDirectory;
import com.finedge.account.api.AccountDirectory.AccountRef;
import com.finedge.account.api.AccountNumber;
import com.finedge.common.audit.AuditService;
import com.finedge.common.error.ApiException;
import com.finedge.customer.api.CustomerDirectory;
import com.finedge.customer.api.CustomerDirectory.CustomerSummary;
import com.finedge.transaction.domain.Beneficiary;
import com.finedge.transaction.domain.BeneficiaryRepository;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BeneficiaryService {

    /** holderName is only shown when adding, partly hidden, so the customer can spot a wrong number. */
    public record BeneficiaryView(UUID id, String nickname, String accountNumber, String holderName) {
    }

    private final BeneficiaryRepository beneficiaries;
    private final AccountDirectory accounts;
    private final CustomerDirectory customers;
    private final AuditService audit;
    private final Clock clock;

    BeneficiaryService(BeneficiaryRepository beneficiaries, AccountDirectory accounts, CustomerDirectory customers,
                       AuditService audit, Clock clock) {
        this.beneficiaries = beneficiaries;
        this.accounts = accounts;
        this.customers = customers;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public BeneficiaryView add(UUID userId, String accountNumber, String nickname) {
        if (!AccountNumber.isValid(accountNumber)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ACCOUNT_NUMBER",
                    "This account number has a typing mistake. Check it and try again.");
        }
        CustomerSummary customer = customer(userId);
        AccountRef account = accounts.findByNumber(accountNumber).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "No account has this number."));
        if (account.customerId().equals(customer.id())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "OWN_ACCOUNT",
                    "You can already transfer between your own accounts.");
        }
        Beneficiary beneficiary = new Beneficiary(customer.id(), account.id(), nickname.strip(), clock.instant());
        try {
            beneficiaries.saveAndFlush(beneficiary);
        } catch (DataIntegrityViolationException ex) {
            throw new ApiException(HttpStatus.CONFLICT, "BENEFICIARY_EXISTS", "You already saved this account.");
        }
        audit.record(userId, "BENEFICIARY_ADDED", "BENEFICIARY", beneficiary.getId(), Map.of());
        String holder = customers.findById(account.customerId()).orElseThrow().fullName();
        return new BeneficiaryView(beneficiary.getId(), beneficiary.getNickname(), accountNumber, mask(holder));
    }

    @Transactional(readOnly = true)
    public List<BeneficiaryView> list(UUID userId) {
        List<Beneficiary> saved = beneficiaries.findByCustomerIdOrderByNickname(customer(userId).id());
        Map<UUID, String> numbers = accounts.accountNumbers(saved.stream().map(Beneficiary::getAccountId).toList());
        return saved.stream().map(beneficiary -> new BeneficiaryView(beneficiary.getId(), beneficiary.getNickname(),
                numbers.get(beneficiary.getAccountId()), null)).toList();
    }

    @Transactional
    public void remove(UUID userId, UUID beneficiaryId) {
        Beneficiary beneficiary = beneficiaries.findByIdAndCustomerId(beneficiaryId, customer(userId).id())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "BENEFICIARY_NOT_FOUND",
                        "Beneficiary not found."));
        beneficiaries.delete(beneficiary);
        audit.record(userId, "BENEFICIARY_REMOVED", "BENEFICIARY", beneficiaryId, Map.of());
    }

    /** "Asha Rao" becomes "A*** R***". */
    private static String mask(String name) {
        return Arrays.stream(name.split("\\s+")).map(part -> part.charAt(0) + "***")
                .collect(Collectors.joining(" "));
    }

    private CustomerSummary customer(UUID userId) {
        return customers.findByUserId(userId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Customer not found."));
    }
}
