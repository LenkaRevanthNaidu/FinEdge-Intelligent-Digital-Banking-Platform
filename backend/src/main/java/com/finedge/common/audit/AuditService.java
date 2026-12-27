package com.finedge.common.audit;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {

    private final AuditLogRepository repository;
    private final Clock clock;

    public AuditService(AuditLogRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * MANDATORY means "join the caller's transaction or fail", so a business change and its audit
     * record are always saved, or rolled back, together. Never pass passwords or tokens in details.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID actorUserId, String action, String entityType, Object entityId,
                       Map<String, Object> details) {
        repository.save(new AuditLog(actorUserId, action, entityType,
                entityId == null ? null : entityId.toString(), details, clock.instant()));
    }
}
