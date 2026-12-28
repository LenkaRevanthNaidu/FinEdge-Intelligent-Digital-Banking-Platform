package com.finedge.fraud.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.finedge.fraud.domain.FraudRule;
import com.finedge.fraud.domain.FraudSeverity;
import com.finedge.fraud.service.FraudProperties.EmptiedAccount;
import com.finedge.fraud.service.FraudProperties.HighValue;
import com.finedge.fraud.service.FraudProperties.NewBeneficiary;
import com.finedge.fraud.service.FraudProperties.Velocity;
import com.finedge.fraud.service.FraudScorer.Assessment;
import com.finedge.transaction.api.TransactionEvents.TransferCompleted;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FraudScorerTest {

    private static final Instant NOW = Instant.parse("2026-12-28T10:00:00Z");
    private static final Instant LONG_AGO = NOW.minus(Duration.ofDays(90));

    private final FraudScorer scorer = new FraudScorer(new FraudProperties(50, 80,
            new HighValue(new BigDecimal("50000"), 50), new Velocity(5, Duration.ofMinutes(10), 50),
            new NewBeneficiary(Duration.ofHours(24), new BigDecimal("10000"), 30),
            new EmptiedAccount(new BigDecimal("0.10"), new BigDecimal("10000"), 30)));

    @Test
    void ordinaryTransferScoresZero() {
        Assessment result = scorer.assess(transfer("49999.99", "100000", LONG_AGO), 4);
        assertThat(result.score()).isZero();
        assertThat(result.suspicious()).isFalse();
    }

    @Test
    void limitsAreIncluded() {
        assertThat(scorer.assess(transfer("50000.00", "100000", LONG_AGO), 1).reasons())
                .containsExactly(FraudRule.HIGH_VALUE);
        assertThat(scorer.assess(transfer("1.00", "100000", LONG_AGO), 5).reasons())
                .containsExactly(FraudRule.VELOCITY);
        // 10,000 of 11,111.11 sent: 1,111.11 left is just under a tenth.
        assertThat(scorer.assess(transfer("10000.00", "1111.11", LONG_AGO), 1).reasons())
                .containsExactly(FraudRule.EMPTIED_ACCOUNT);
        assertThat(scorer.assess(transfer("10000.00", "1111.12", LONG_AGO), 1).reasons()).isEmpty();
    }

    @Test
    void oneWeakSignalIsNotEnoughButTwoAre() {
        assertThat(scorer.assess(transfer("10000.00", "50000", NOW), 1).suspicious()).isFalse();
        Assessment both = scorer.assess(transfer("10000.00", "0.00", NOW), 1);
        assertThat(both.suspicious()).isTrue();
        assertThat(both.score()).isEqualTo(60);
        assertThat(both.severity()).isEqualTo(FraudSeverity.MEDIUM);
    }

    @Test
    void scoreStopsAt100() {
        Assessment all = scorer.assess(transfer("60000.00", "0.00", NOW), 9);
        assertThat(all.score()).isEqualTo(100);
        assertThat(all.severity()).isEqualTo(FraudSeverity.HIGH);
        assertThat(all.reasons()).hasSize(4);
    }

    private static TransferCompleted transfer(String amount, String balanceAfter, Instant beneficiaryAddedAt) {
        UUID id = UUID.randomUUID();
        return new TransferCompleted(id, id, id, id, "100000000017", id, "100000000025", new BigDecimal(amount),
                new BigDecimal(balanceAfter), false, beneficiaryAddedAt, NOW);
    }
}
