package com.finedge.payment.domain;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface PaymentOrderRepository extends JpaRepository<PaymentOrder, UUID> {

    List<PaymentOrder> findTop10ByCustomerIdOrderByCreatedAtDesc(UUID customerId);

    Optional<PaymentOrder> findByIdAndCustomerId(UUID id, UUID customerId);

    List<PaymentOrder> findByLoanIdAndInstalmentNumber(UUID loanId, int instalmentNumber);

    Optional<PaymentOrder> findByLoanIdAndInstalmentNumberAndAmount(UUID loanId, int instalmentNumber,
                                                                    BigDecimal amount);

    /** The browser and the webhook can report one payment at the same moment. The second waits here. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from PaymentOrder o where o.razorpayOrderId = :razorpayOrderId")
    Optional<PaymentOrder> lockByRazorpayOrderId(String razorpayOrderId);
}
