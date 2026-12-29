package com.finedge.common.audit;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * Saves and reads only: application code cannot edit or delete audit records. That is why this does not
 * extend JpaRepository or JpaSpecificationExecutor, which both bring delete methods.
 */
interface AuditLogRepository extends Repository<AuditLog, Long> {

    AuditLog save(AuditLog auditLog);

    Page<AuditLog> findAll(Specification<AuditLog> filter, Pageable page);

    @Query("select distinct a.action from AuditLog a order by a.action")
    List<String> findActions();
}
