package com.finedge.customer.service;

import com.finedge.customer.domain.KycDocument;
import com.finedge.customer.domain.KycDocumentType;
import com.finedge.customer.domain.KycIdType;
import com.finedge.customer.domain.KycSubmission;
import com.finedge.customer.domain.KycSubmissionStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record KycView(UUID id, UUID customerId, String customerName, LocalDate dateOfBirth, KycIdType idType,
                      String idNumber, String address, KycSubmissionStatus status, Instant submittedAt,
                      Instant reviewedAt, String rejectionReason, List<DocumentView> documents) {

    public record DocumentView(UUID id, KycDocumentType type, String fileName, String contentType, long sizeBytes) {

        static DocumentView from(KycDocument document) {
            return new DocumentView(document.getId(), document.getDocumentType(), document.getFileName(),
                    document.getContentType(), document.getSizeBytes());
        }
    }

    private static final int VISIBLE_DIGITS = 4;

    /** Reviewers need the whole number to compare it with the document. */
    static KycView forReviewer(KycSubmission submission) {
        return from(submission, submission.getIdNumber());
    }

    /** The customer knows their own number, so the screen shows only its last four characters. */
    static KycView forCustomer(KycSubmission submission) {
        String number = submission.getIdNumber();
        int hidden = Math.max(0, number.length() - VISIBLE_DIGITS);
        return from(submission, "*".repeat(hidden) + number.substring(hidden));
    }

    private static KycView from(KycSubmission submission, String idNumber) {
        return new KycView(submission.getId(), submission.getCustomer().getId(), submission.getCustomer().fullName(),
                submission.getCustomer().getDateOfBirth(), submission.getIdType(), idNumber, submission.getAddress(),
                submission.getStatus(), submission.getSubmittedAt(), submission.getReviewedAt(),
                submission.getRejectionReason(), submission.getDocuments().stream().map(DocumentView::from).toList());
    }
}
