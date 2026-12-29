package com.finedge.auth.service;

import com.finedge.auth.domain.User;
import com.finedge.auth.domain.UserRepository;
import com.finedge.common.audit.AuditFilter;
import com.finedge.common.audit.AuditRecord;
import com.finedge.common.audit.AuditService;
import com.finedge.common.calendar.BankCalendar;
import com.finedge.common.error.ApiException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Audit records with names. It lives in this module because only auth knows which email belongs to a user id. */
@Service
public class AuditTrailService {

    /** actorEmail is null when the bank's own system acted. entityEmail is set only when the record is about a user. */
    public record AuditLine(long id, Instant createdAt, String actorEmail, String action, String entityType,
                            String entityId, String entityEmail, Map<String, Object> details) {
    }

    /** Null means "any". Both dates are whole days in the bank's time zone, and both are included. */
    public record AuditSearch(String actorEmail, String action, String entityType, String entityId,
                              LocalDate from, LocalDate to) {
    }

    private static final String USER = "USER";

    private final AuditService audit;
    private final UserRepository users;
    private final BankCalendar calendar;

    AuditTrailService(AuditService audit, UserRepository users, BankCalendar calendar) {
        this.audit = audit;
        this.users = users;
        this.calendar = calendar;
    }

    @Transactional(readOnly = true)
    public Page<AuditLine> search(AuditSearch search, int page, int size) {
        LocalDate from = search.from();
        LocalDate to = search.to();
        if (from != null && to != null && from.isAfter(to)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DATE_RANGE", "The from date is after the to date.");
        }
        AuditFilter filter = new AuditFilter(userId(search.actorEmail()), search.action(), search.entityType(),
                search.entityId(), from == null ? null : calendar.endOf(from.minusDays(1)),
                to == null ? null : calendar.endOf(to));
        Page<AuditRecord> found = audit.search(filter, page, size);
        Map<UUID, String> emails = emails(found.getContent());
        return found.map(entry -> new AuditLine(entry.id(), entry.createdAt(),
                entry.actorUserId() == null ? null : emails.get(entry.actorUserId()), entry.action(),
                entry.entityType(), entry.entityId(),
                aboutAUser(entry) ? emails.get(UUID.fromString(entry.entityId())) : null, entry.details()));
    }

    public List<String> recordedActions() {
        return audit.recordedActions();
    }

    /** A mistyped email is an error. An empty list would look like "this person did nothing". */
    private UUID userId(String email) {
        if (email == null) {
            return null;
        }
        return users.findByEmail(User.normalizeEmail(email)).map(User::getId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "No user has this email."));
    }

    /** One query for the whole page, instead of one or two for every line (N+1). */
    private Map<UUID, String> emails(List<AuditRecord> page) {
        List<UUID> ids = page.stream().flatMap(entry -> Stream.of(entry.actorUserId(),
                        aboutAUser(entry) ? UUID.fromString(entry.entityId()) : null))
                .filter(Objects::nonNull).distinct().toList();
        return users.findAllById(ids).stream().collect(Collectors.toMap(User::getId, User::getEmail));
    }

    private static boolean aboutAUser(AuditRecord entry) {
        return USER.equals(entry.entityType()) && entry.entityId() != null;
    }
}
