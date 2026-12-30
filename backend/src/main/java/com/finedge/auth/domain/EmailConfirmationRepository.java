package com.finedge.auth.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface EmailConfirmationRepository extends JpaRepository<EmailConfirmation, UUID> {

    Optional<EmailConfirmation> findFirstByUserIdOrderByRequestedAtDesc(UUID userId);

    /** Codes on the screen send no mail, so they do not count here. */
    @Query("""
            select c from EmailConfirmation c
            where c.requestedAt > :time and (c.channel is null or c.channel <> EmailChannel.SCREEN)
              and c.userId = :userId order by c.requestedAt desc""")
    List<EmailConfirmation> findMailed(UUID userId, Instant time);

    @Query("""
            select count(c) from EmailConfirmation c
            where c.requestedAt > :time and (c.channel is null or c.channel <> EmailChannel.SCREEN)""")
    long countMailed(Instant time);
}
