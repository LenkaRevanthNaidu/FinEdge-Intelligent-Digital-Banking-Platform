package com.finedge.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.finedge.common.error.ApiException;
import com.finedge.customer.api.CustomerOnboarding.NewCustomer;
import com.finedge.customer.domain.Customer;
import com.finedge.customer.domain.CustomerRepository;
import com.finedge.customer.domain.KycStatus;
import com.finedge.customer.service.CustomerService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Unit test: no Spring and no database, so it runs in milliseconds. */
@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

    @Mock
    private CustomerRepository customers;

    private CustomerService service;

    @BeforeEach
    void setUp() {
        Clock fixed = Clock.fixed(Instant.parse("2026-06-15T10:00:00Z"), ZoneOffset.UTC);
        service = new CustomerService(customers, fixed);
    }

    @Test
    void acceptsSomeoneOnTheir18thBirthday() {
        service.openProfile(born(LocalDate.of(2008, 6, 15)));

        ArgumentCaptor<Customer> saved = ArgumentCaptor.forClass(Customer.class);
        verify(customers).save(saved.capture());
        assertThat(saved.getValue().getKycStatus()).isEqualTo(KycStatus.NOT_SUBMITTED);
    }

    @Test
    void refusesSomeoneOneDayBeforeTheir18thBirthday() {
        assertThatThrownBy(() -> service.openProfile(born(LocalDate.of(2008, 6, 16))))
                .isInstanceOf(ApiException.class).hasMessageContaining("18");
        verify(customers, never()).save(any());
    }

    private static NewCustomer born(LocalDate dateOfBirth) {
        return new NewCustomer(UUID.randomUUID(), "Asha", "Rao", "+919876543210", dateOfBirth);
    }
}
