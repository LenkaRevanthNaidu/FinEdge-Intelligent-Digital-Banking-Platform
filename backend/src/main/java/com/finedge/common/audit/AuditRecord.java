package com.finedge.common.audit;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** One audit record to read. actorUserId is null when the bank's own system acted. */
public record AuditRecord(long id, UUID actorUserId, String action, String entityType, String entityId,
                          Map<String, Object> details, Instant createdAt) {
}
