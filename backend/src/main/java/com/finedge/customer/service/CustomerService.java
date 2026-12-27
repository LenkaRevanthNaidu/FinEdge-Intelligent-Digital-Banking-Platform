package com.finedge.customer.service;

import com.finedge.common.error.ApiException;
import com.finedge.customer.api.CustomerOnboarding;
import com.finedge.customer.domain.Customer;
import com.finedge.customer.domain.CustomerRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerService implements CustomerOnboarding {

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
        return (canReadAll ? customers.findById(customerId) : customers.findByIdAndUserId(customerId, requesterId))
                .orElseThrow(CustomerService::notFound);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Customer not found.");
    }
}
