package com.finedge.customer.service;

import com.finedge.common.error.ApiException;
import com.finedge.customer.api.CustomerDirectory;
import com.finedge.customer.api.CustomerOnboarding;
import com.finedge.customer.domain.Customer;
import com.finedge.customer.domain.CustomerRepository;
import com.finedge.customer.domain.KycStatus;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerService implements CustomerOnboarding, CustomerDirectory {

    private static final int MINIMUM_AGE = 18;

    private final CustomerRepository customers;
    private final Clock clock;

    public CustomerService(CustomerRepository customers, Clock clock) {
        this.customers = customers;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void openProfile(NewCustomer request) {
        if (request.dateOfBirth().isAfter(LocalDate.now(clock).minusYears(MINIMUM_AGE))) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CUSTOMER_UNDERAGE",
                    "You must be at least " + MINIMUM_AGE + " years old.");
        }
        customers.save(new Customer(request.userId(), request.firstName().strip(), request.lastName().strip(),
                request.phone(), request.dateOfBirth()));
    }

    @Transactional(readOnly = true)
    public Customer getOwnProfile(UUID userId) {
        return customers.findByUserId(userId).orElseThrow(CustomerService::notFound);
    }

    /** Ownership is part of the query, so another customer's id looks exactly like an unknown id. */
    @Transactional(readOnly = true)
    public Customer getProfile(UUID customerId, UUID requesterId, boolean canReadAll) {
        return (canReadAll ? customers.findById(customerId) : customers.findVisibleTo(customerId, requesterId))
                .orElseThrow(CustomerService::notFound);
    }

    /** Staff list. Without canReadAll the caller sees only customers assigned to them. */
    @Transactional(readOnly = true)
    public Page<Customer> list(UUID requesterId, boolean canReadAll, KycStatus kycStatus, boolean onlyUnassigned,
                               int page, int size) {
        Specification<Customer> filter = Specification.allOf();
        if (!canReadAll) {
            filter = filter.and((customer, query, cb) -> cb.equal(customer.get("assignedEmployeeId"), requesterId));
        }
        if (kycStatus != null) {
            filter = filter.and((customer, query, cb) -> cb.equal(customer.get("kycStatus"), kycStatus));
        }
        if (onlyUnassigned) {
            filter = filter.and((customer, query, cb) -> cb.isNull(customer.get("assignedEmployeeId")));
        }
        return customers.findAll(filter, PageRequest.of(page, size, Sort.by("createdAt", "id")));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CustomerSummary> findByUserId(UUID userId) {
        return customers.findByUserId(userId).map(CustomerService::summary);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CustomerSummary> findById(UUID customerId) {
        return customers.findById(customerId).map(CustomerService::summary);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, String> fullNames(Collection<UUID> customerIds) {
        return customers.findAllById(customerIds).stream().collect(Collectors.toMap(Customer::getId, Customer::fullName));
    }

    private static CustomerSummary summary(Customer customer) {
        return new CustomerSummary(customer.getId(), customer.getUserId(), customer.fullName(),
                customer.getKycStatus() == KycStatus.VERIFIED, customer.getAssignedEmployeeId());
    }

    static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Customer not found.");
    }
}
