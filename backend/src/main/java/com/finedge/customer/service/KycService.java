package com.finedge.customer.service;

import com.finedge.common.audit.AuditService;
import com.finedge.common.error.ApiException;
import com.finedge.common.messaging.EventOutbox;
import com.finedge.customer.api.CustomerEvents;
import com.finedge.customer.api.CustomerEvents.KycSubmitted;
import com.finedge.customer.domain.Customer;
import com.finedge.customer.domain.CustomerRepository;
import com.finedge.customer.domain.KycDocument;
import com.finedge.customer.domain.KycDocumentType;
import com.finedge.customer.domain.KycIdType;
import com.finedge.customer.domain.KycSubmission;
import com.finedge.customer.domain.KycSubmissionRepository;
import com.finedge.customer.domain.KycSubmissionStatus;
import com.finedge.customer.storage.DocumentStorage;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** NOT_SUBMITTED or REJECTED → submit → PENDING_REVIEW → approve or reject → VERIFIED or REJECTED. */
@Service
public class KycService {

    public record SubmitCommand(KycIdType idType, String idNumber, String address,
                                UploadedDocument identityProof, UploadedDocument addressProof) {
    }

    public record DocumentFile(String fileName, String contentType, byte[] content) {
    }

    private final KycSubmissionRepository submissions;
    private final CustomerRepository customers;
    private final DocumentStorage storage;
    private final AuditService audit;
    private final EventOutbox outbox;
    private final Clock clock;

    KycService(KycSubmissionRepository submissions, CustomerRepository customers, DocumentStorage storage,
               AuditService audit, EventOutbox outbox, Clock clock) {
        this.submissions = submissions;
        this.customers = customers;
        this.storage = storage;
        this.audit = audit;
        this.outbox = outbox;
        this.clock = clock;
    }

    @Transactional
    public KycView submit(UUID userId, SubmitCommand command) {
        Customer customer = customers.findByUserId(userId).orElseThrow(CustomerService::notFound);
        customer.markKycPending();   // refuses if a review is waiting or already passed

        KycSubmission submission = new KycSubmission(customer, command.idType(), command.idNumber().strip(),
                command.address().strip(), clock.instant());
        attach(submission, KycDocumentType.IDENTITY_PROOF, command.identityProof());
        attach(submission, KycDocumentType.ADDRESS_PROOF, command.addressProof());
        try {
            submissions.saveAndFlush(submission);
        } catch (DataIntegrityViolationException ex) {
            // Two requests passed the status check together. uk_kyc_submissions_one_pending stopped the second.
            throw Customer.kycNotAllowed();
        }
        audit.record(userId, "KYC_SUBMITTED", "KYC_SUBMISSION", submission.getId(), Map.of());
        outbox.add(CustomerEvents.TOPIC, customer.getId(), new KycSubmitted(submission.getId(), userId));
        return KycView.forCustomer(submission);
    }

    @Transactional(readOnly = true)
    public List<KycView> listOwn(UUID userId) {
        return submissions.findByCustomerUserIdOrderBySubmittedAtDesc(userId).stream()
                .map(KycView::forCustomer).toList();
    }

    @Transactional(readOnly = true)
    public Page<KycView> listPending(UUID employeeId, int page, int size) {
        Sort oldestFirst = Sort.by("submittedAt", "id");
        return submissions.findByCustomerAssignedEmployeeIdAndStatus(employeeId, KycSubmissionStatus.PENDING,
                PageRequest.of(page, size, oldestFirst)).map(KycView::forReviewer);
    }

    @Transactional(readOnly = true)
    public KycView getForReview(UUID employeeId, UUID submissionId) {
        return KycView.forReviewer(assignedSubmission(employeeId, submissionId));
    }

    @Transactional
    public KycView approve(UUID employeeId, UUID submissionId) {
        KycSubmission submission = assignedSubmission(employeeId, submissionId);
        submission.approve(employeeId, clock.instant());
        audit.record(employeeId, "KYC_APPROVED", "KYC_SUBMISSION", submissionId, Map.of());
        return KycView.forReviewer(submission);
    }

    @Transactional
    public KycView reject(UUID employeeId, UUID submissionId, String reason) {
        KycSubmission submission = assignedSubmission(employeeId, submissionId);
        submission.reject(employeeId, reason.strip(), clock.instant());
        audit.record(employeeId, "KYC_REJECTED", "KYC_SUBMISSION", submissionId, Map.of());
        return KycView.forReviewer(submission);
    }

    /** Not read-only: opening someone's identity document is itself written to the audit log. */
    @Transactional
    public DocumentFile openDocument(UUID userId, UUID submissionId, UUID documentId) {
        KycDocument document = submissions.findVisibleTo(submissionId, userId).orElseThrow(KycService::notFound)
                .getDocuments().stream().filter(candidate -> candidate.getId().equals(documentId)).findFirst()
                .orElseThrow(KycService::notFound);
        audit.record(userId, "KYC_DOCUMENT_VIEWED", "KYC_DOCUMENT", documentId, Map.of());
        return new DocumentFile(document.getFileName(), document.getContentType(),
                storage.read(document.getStorageKey()));
    }

    private KycSubmission assignedSubmission(UUID employeeId, UUID submissionId) {
        return submissions.findByIdAndCustomerAssignedEmployeeId(submissionId, employeeId)
                .orElseThrow(KycService::notFound);
    }

    private void attach(KycSubmission submission, KycDocumentType type, UploadedDocument document) {
        String key = UUID.randomUUID().toString();
        deleteIfRolledBack(key);
        storage.save(key, document.content());
        submission.addDocument(type, document.fileName(), document.contentType(), document.content().length, key);
    }

    /** A database rollback cannot undo a file on disk, so we do that part ourselves. */
    private void deleteIfRolledBack(String key) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    storage.delete(key);
                }
            }
        });
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "KYC_SUBMISSION_NOT_FOUND", "KYC submission not found.");
    }
}
