package com.finedge.customer.web;

import com.finedge.customer.domain.Customer;
import com.finedge.customer.domain.KycStatus;
import com.finedge.customer.service.CustomerService;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/customers")
class CustomerController {

    private final CustomerService customerService;

    CustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }

    record CustomerResponse(UUID id, String firstName, String lastName, String phone,
                            LocalDate dateOfBirth, KycStatus kycStatus) {

        static CustomerResponse from(Customer customer) {
            return new CustomerResponse(customer.getId(), customer.getFirstName(), customer.getLastName(),
                    customer.getPhone(), customer.getDateOfBirth(), customer.getKycStatus());
        }
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('CUSTOMER')")
    CustomerResponse me(Authentication authentication) {
        return CustomerResponse.from(customerService.getOwnProfile(userId(authentication)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('CUSTOMER') or hasAuthority('CUSTOMER_READ_ALL')")
    CustomerResponse byId(@PathVariable UUID id, Authentication authentication) {
        boolean canReadAll = authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("CUSTOMER_READ_ALL"));
        return CustomerResponse.from(customerService.getProfile(id, userId(authentication), canReadAll));
    }

    /** The JWT subject is the user id, and Spring exposes it as the authentication name. */
    private static UUID userId(Authentication authentication) {
        return UUID.fromString(authentication.getName());
    }
}
