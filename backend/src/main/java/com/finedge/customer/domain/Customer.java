package com.finedge.customer.domain;

import com.finedge.common.error.ApiException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.http.HttpStatus;

@Entity
@Table(name = "customers")
public class Customer {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Only the id, not a User object: the customer module must not depend on the auth module's entities. */
    @Column(nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false)
    private String firstName;

    @Column(nullable = false)
    private String lastName;

    @Column(nullable = false)
    private String phone;

    @Column(nullable = false)
    private LocalDate dateOfBirth;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private KycStatus kycStatus;

    /** The bank employee responsible for this customer, or null. */
    private UUID assignedEmployeeId;

    @Version
    private long version;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    protected Customer() {
    }

    public Customer(UUID userId, String firstName, String lastName, String phone, LocalDate dateOfBirth) {
        this.userId = userId;
        this.firstName = firstName;
        this.lastName = lastName;
        this.phone = phone;
        this.dateOfBirth = dateOfBirth;
        this.kycStatus = KycStatus.NOT_SUBMITTED;
    }

    public void assignTo(UUID employeeId) {
        this.assignedEmployeeId = employeeId;
    }

    void markKycVerified() {
        this.kycStatus = KycStatus.VERIFIED;
    }

    void markKycRejected() {
        this.kycStatus = KycStatus.REJECTED;
    }

    public void markKycPending() {
        if (kycStatus == KycStatus.PENDING_REVIEW || kycStatus == KycStatus.VERIFIED) {
            throw kycNotAllowed();
        }
        this.kycStatus = KycStatus.PENDING_REVIEW;
    }

    public static ApiException kycNotAllowed() {
        return new ApiException(HttpStatus.CONFLICT, "KYC_NOT_ALLOWED",
                "Your KYC is already waiting for review or verified.");
    }

    public String fullName() {
        return firstName + " " + lastName;
    }

    public UUID getAssignedEmployeeId() {
        return assignedEmployeeId;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public String getPhone() {
        return phone;
    }

    public LocalDate getDateOfBirth() {
        return dateOfBirth;
    }

    public KycStatus getKycStatus() {
        return kycStatus;
    }
}
