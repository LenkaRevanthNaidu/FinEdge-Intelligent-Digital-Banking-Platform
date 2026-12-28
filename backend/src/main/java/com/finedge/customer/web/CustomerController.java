package com.finedge.customer.web;

import com.finedge.common.web.CurrentUser;
import com.finedge.common.web.PageResponse;
import com.finedge.customer.domain.Customer;
import com.finedge.customer.domain.KycStatus;
import com.finedge.customer.service.CustomerAssignmentService;
import com.finedge.customer.service.CustomerService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/customers")
class CustomerController {

    private final CustomerService customerService;
    private final CustomerAssignmentService assignmentService;

    CustomerController(CustomerService customerService, CustomerAssignmentService assignmentService) {
        this.customerService = customerService;
        this.assignmentService = assignmentService;
    }

    record AssignRequest(@NotNull UUID employeeId) {
    }

    record CustomerResponse(UUID id, String firstName, String lastName, String phone,
                            LocalDate dateOfBirth, KycStatus kycStatus, UUID assignedEmployeeId) {

        static CustomerResponse from(Customer customer) {
            return new CustomerResponse(customer.getId(), customer.getFirstName(), customer.getLastName(),
                    customer.getPhone(), customer.getDateOfBirth(), customer.getKycStatus(),
                    customer.getAssignedEmployeeId());
        }
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('CUSTOMER')")
    CustomerResponse me(Authentication authentication) {
        return CustomerResponse.from(customerService.getOwnProfile(CurrentUser.id(authentication)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('CUSTOMER') or hasAnyAuthority('CUSTOMER_READ_ASSIGNED', 'CUSTOMER_READ_ALL')")
    CustomerResponse byId(@PathVariable UUID id, Authentication authentication) {
        boolean canReadAll = CurrentUser.has(authentication, "CUSTOMER_READ_ALL");
        return CustomerResponse.from(customerService.getProfile(id, CurrentUser.id(authentication), canReadAll));
    }

    /** Administrators see everyone. Bank employees see only the customers assigned to them. */
    @GetMapping
    @PreAuthorize("hasAnyAuthority('CUSTOMER_READ_ASSIGNED', 'CUSTOMER_READ_ALL')")
    PageResponse<CustomerResponse> list(@RequestParam(required = false) KycStatus kycStatus,
                                        @RequestParam(defaultValue = "false") boolean unassigned,
                                        @RequestParam(defaultValue = "0") @Min(0) int page,
                                        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
                                        Authentication authentication) {
        return PageResponse.from(customerService.list(CurrentUser.id(authentication),
                CurrentUser.has(authentication, "CUSTOMER_READ_ALL"), kycStatus, unassigned, page, size)
                .map(CustomerResponse::from));
    }

    @PutMapping("/{id}/assignment")
    @PreAuthorize("hasAuthority('CUSTOMER_ASSIGN')")
    CustomerResponse assign(@PathVariable UUID id, @Valid @RequestBody AssignRequest request,
                            Authentication authentication) {
        return CustomerResponse.from(
                assignmentService.assign(CurrentUser.id(authentication), id, request.employeeId()));
    }
}
