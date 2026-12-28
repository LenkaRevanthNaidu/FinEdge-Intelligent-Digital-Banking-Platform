package com.finedge.fraud.service;

import com.finedge.fraud.domain.FraudRule;
import com.finedge.fraud.domain.FraudSeverity;
import com.finedge.transaction.api.TransactionEvents.TransferCompleted;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Pure rules without database or Kafka, so they are easy to test. Every matching rule adds its points. */
@Component
class FraudScorer {

    private static final int MAX_SCORE = 100;

    record Assessment(int score, FraudSeverity severity, List<FraudRule> reasons, boolean suspicious) {
    }

    private final FraudProperties rules;

    FraudScorer(FraudProperties rules) {
        this.rules = rules;
    }

    /** recentTransfers counts this transfer too. */
    Assessment assess(TransferCompleted transfer, long recentTransfers) {
        Map<FraudRule, Integer> matched = new EnumMap<>(FraudRule.class);
        BigDecimal amount = transfer.amount();
        if (amount.compareTo(rules.highValue().amount()) >= 0) {
            matched.put(FraudRule.HIGH_VALUE, rules.highValue().points());
        }
        if (recentTransfers >= rules.velocity().transfers()) {
            matched.put(FraudRule.VELOCITY, rules.velocity().points());
        }
        if (amount.compareTo(rules.newBeneficiary().minimumAmount()) >= 0 && transfer.beneficiaryAddedAt() != null
                && transfer.beneficiaryAddedAt().isAfter(
                        transfer.completedAt().minus(rules.newBeneficiary().addedWithin()))) {
            matched.put(FraudRule.NEW_BENEFICIARY, rules.newBeneficiary().points());
        }
        BigDecimal balanceBefore = transfer.balanceAfter().add(amount);
        if (amount.compareTo(rules.emptiedAccount().minimumAmount()) >= 0 && transfer.balanceAfter()
                .compareTo(balanceBefore.multiply(rules.emptiedAccount().remainingShare())) <= 0) {
            matched.put(FraudRule.EMPTIED_ACCOUNT, rules.emptiedAccount().points());
        }
        int score = Math.min(MAX_SCORE, matched.values().stream().mapToInt(Integer::intValue).sum());
        FraudSeverity severity = score >= rules.highSeverityScore() ? FraudSeverity.HIGH : FraudSeverity.MEDIUM;
        return new Assessment(score, severity, List.copyOf(matched.keySet()), score >= rules.alertScore());
    }
}
