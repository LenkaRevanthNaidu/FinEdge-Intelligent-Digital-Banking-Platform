package com.finedge.transaction.domain;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransferOtpRepository extends JpaRepository<TransferOtp, UUID> {

    Optional<TransferOtp> findFirstByUserIdAndIdempotencyKeyOrderByCreatedAtDesc(UUID userId, String idempotencyKey);

    long countByFromAccountIdAndCreatedAtAfter(UUID fromAccountId, Instant since);
}
