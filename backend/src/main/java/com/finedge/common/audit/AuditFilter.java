package com.finedge.common.audit;

import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/** What to look for. Null means "any". from is included, until is not. */
public record AuditFilter(UUID actorUserId, String action, String entityType, String entityId, Instant from,
                          Instant until) {

    /** Adds one WHERE condition for each value that is set. Values are bound, never pasted into the SQL. */
    Specification<AuditLog> toSpecification() {
        return (log, query, builder) -> {
            List<Predicate> conditions = new ArrayList<>();
            if (actorUserId != null) {
                conditions.add(builder.equal(log.get("actorUserId"), actorUserId));
            }
            if (action != null) {
                conditions.add(builder.equal(log.get("action"), action));
            }
            if (entityType != null) {
                conditions.add(builder.equal(log.get("entityType"), entityType));
            }
            if (entityId != null) {
                conditions.add(builder.equal(log.get("entityId"), entityId));
            }
            if (from != null) {
                conditions.add(builder.greaterThanOrEqualTo(log.get("createdAt"), from));
            }
            if (until != null) {
                conditions.add(builder.lessThan(log.get("createdAt"), until));
            }
            return builder.and(conditions.toArray(Predicate[]::new));
        };
    }
}
