package com.finedge.auth.web;

import com.finedge.auth.service.AuditTrailService;
import com.finedge.auth.service.AuditTrailService.AuditLine;
import com.finedge.auth.service.AuditTrailService.AuditSearch;
import com.finedge.common.web.PageResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Reading only. There is no endpoint that changes or deletes an audit record. */
@RestController
@RequestMapping("/api/v1/admin/audit")
@PreAuthorize("hasAuthority('AUDIT_READ')")
class AuditController {

    private final AuditTrailService auditTrail;

    AuditController(AuditTrailService auditTrail) {
        this.auditTrail = auditTrail;
    }

    @GetMapping
    PageResponse<AuditLine> search(
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String entityId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.from(auditTrail.search(
                new AuditSearch(actor, action, entityType, entityId, from, to), page, size));
    }

    @GetMapping("/actions")
    List<String> actions() {
        return auditTrail.recordedActions();
    }
}
