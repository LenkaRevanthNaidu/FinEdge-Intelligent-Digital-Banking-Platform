package com.finedge.common.audit;

import org.springframework.data.repository.Repository;

/** Exposes save only: application code cannot edit or delete audit records. */
interface AuditLogRepository extends Repository<AuditLog, Long> {

    AuditLog save(AuditLog auditLog);
}
