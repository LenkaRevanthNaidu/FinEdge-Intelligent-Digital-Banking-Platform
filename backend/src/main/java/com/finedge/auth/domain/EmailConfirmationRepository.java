package com.finedge.auth.domain;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmailConfirmationRepository extends JpaRepository<EmailConfirmation, UUID> {

    Optional<EmailConfirmation> findFirstByUserIdOrderByRequestedAtDesc(UUID userId);

    long countByUserIdAndRequestedAtAfter(UUID userId, Instant time);

    long countByRequestedAtAfter(Instant time);
}
