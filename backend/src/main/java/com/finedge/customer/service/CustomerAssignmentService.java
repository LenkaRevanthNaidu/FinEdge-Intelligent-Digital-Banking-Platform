package com.finedge.customer.service;

import com.finedge.common.audit.AuditService;
import com.finedge.common.error.ApiException;
import com.finedge.customer.api.StaffDirectory;
import com.finedge.customer.domain.Customer;
import com.finedge.customer.domain.CustomerRepository;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerAssignmentService {

    private final CustomerRepository customers;
    private final StaffDirectory staff;
    private final AuditService audit;

    CustomerAssignmentService(CustomerRepository customers, StaffDirectory staff, AuditService audit) {
        this.customers = customers;
        this.staff = staff;
        this.audit = audit;
    }

    /** Assigning again moves the customer: the previous employee loses access at once. */
    @Transactional
    public Customer assign(UUID adminId, UUID customerId, UUID employeeId) {
        Customer customer = customers.findById(customerId).orElseThrow(CustomerService::notFound);
        if (!staff.isActiveBankEmployee(employeeId)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "NOT_A_BANK_EMPLOYEE",
                    "Choose an active user with the BANK_EMPLOYEE role.");
        }
        customer.assignTo(employeeId);
        audit.record(adminId, "CUSTOMER_ASSIGNED", "CUSTOMER", customerId, Map.of("employeeId", employeeId.toString()));
        return customer;
    }
}
