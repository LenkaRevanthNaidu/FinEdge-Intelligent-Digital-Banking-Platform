package com.finedge.customer.api;

import java.time.LocalDate;
import java.util.UUID;

/**
 * The customer module's public door. Other modules may use only this package, so the customer
 * module could later move to its own service by replacing this call with REST or an event.
 */
public interface CustomerOnboarding {

    void openProfile(NewCustomer customer);

    record NewCustomer(UUID userId, String firstName, String lastName, String phone, LocalDate dateOfBirth) {
    }
}
