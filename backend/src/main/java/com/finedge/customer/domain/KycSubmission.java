package com.finedge.customer.domain;

import com.finedge.common.error.ApiException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.BatchSize;
import org.springframework.http.HttpStatus;

/** One attempt by a customer to prove their (simulated) identity. */
@Entity
@Table(name = "kyc_submissions")
public class KycSubmission {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", updatable = false)
    private Customer customer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private KycIdType idType;

    @Column(nullable = false, updatable = false)
    private String idNumber;

    @Column(nullable = false, updatable = false)
    private String address;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private KycSubmissionStatus status;

    @Column(nullable = false, updatable = false)
    private Instant submittedAt;

    private UUID reviewedBy;

    private Instant reviewedAt;

    private String rejectionReason;

    @OneToMany(mappedBy = "submission", cascade = CascadeType.PERSIST)
    @OrderBy("documentType")
    @BatchSize(size = 50)
    private List<KycDocument> documents = new ArrayList<>();

    /** If two reviewers decide at the same moment, the second save fails with a 409. */
    @Version
    private long version;

    protected KycSubmission() {
    }

    public KycSubmission(Customer customer, KycIdType idType, String idNumber, String address, Instant submittedAt) {
        this.customer = customer;
        this.idType = idType;
        this.idNumber = idNumber;
        this.address = address;
        this.submittedAt = submittedAt;
        this.status = KycSubmissionStatus.PENDING;
    }

    public void addDocument(KycDocumentType type, String fileName, String contentType, long size, String storageKey) {
        documents.add(new KycDocument(this, type, fileName, contentType, size, storageKey, submittedAt));
    }

    public void approve(UUID reviewerId, Instant now) {
        decide(KycSubmissionStatus.APPROVED, reviewerId, now);
        customer.markKycVerified();
    }

    public void reject(UUID reviewerId, String reason, Instant now) {
        decide(KycSubmissionStatus.REJECTED, reviewerId, now);
        this.rejectionReason = reason;
        customer.markKycRejected();
    }

    private void decide(KycSubmissionStatus decision, UUID reviewerId, Instant now) {
        if (status != KycSubmissionStatus.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "KYC_ALREADY_DECIDED",
                    "This submission has already been reviewed.");
        }
        this.status = decision;
        this.reviewedBy = reviewerId;
        this.reviewedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public Customer getCustomer() {
        return customer;
    }

    public KycIdType getIdType() {
        return idType;
    }

    public String getIdNumber() {
        return idNumber;
    }

    public String getAddress() {
        return address;
    }

    public KycSubmissionStatus getStatus() {
        return status;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public List<KycDocument> getDocuments() {
        return List.copyOf(documents);
    }
}
