package com.orivo.OS.entity;

import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.ChangeRequestStatus;
import com.orivo.OS.entity.enums.IdentityVerificationMethod;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.service.AppTime;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.domain.Persistable;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A Change Request of a project (SD-epic-4-change-request §3, §5): work outside the contract scope with its
 * own step (stage derived; same values and transition table as the project), status, price, deposit and appendix PDF.
 * CR actions never change the project. The id is assigned in code before the attachment upload so the R2 keys
 * and the row share it ({@link Persistable}: {@link #isNew()} is true until the first persist/load, so
 * {@code save} inserts without a select).
 *
 * @author Claude Code
 */
@Entity
@Table(name = "change_requests")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChangeRequest implements StepHolder, Persistable<UUID> {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false, updatable = false)
    private Project project;

    /** Per-project number (1, 2, ...); the code {@code CR-%02d} is derived, never stored. */
    @Column(name = "seq", nullable = false, updatable = false)
    private Integer seq;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "description", nullable = false, columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "step", nullable = false, length = 60)
    @Builder.Default
    private ProjectStep step = ProjectStep.REQUIREMENT_ANALYSIS;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private ChangeRequestStatus status = ChangeRequestStatus.ACTIVE;

    /** Snapshot of the project currency at creation (null project currency -> VND); never converted. */
    @Enumerated(EnumType.STRING)
    @Column(name = "currency", nullable = false, length = 10)
    @Builder.Default
    private BudgetCurrency currency = BudgetCurrency.VND;

    @Column(name = "price", precision = 12, scale = 2)
    private BigDecimal price;

    @Column(name = "deposit", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal deposit = BigDecimal.ZERO;

    @Column(name = "price_sent_at")
    private LocalDateTime priceSentAt;

    @Column(name = "price_confirmed_at")
    private LocalDateTime priceConfirmedAt;

    @Column(name = "rejection_reason", length = 1000)
    private String rejectionReason;

    /** Admin who rejected the CR; stored, never exposed. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "rejected_by")
    private User rejectedBy;

    @Column(name = "rejected_at")
    private LocalDateTime rejectedAt;

    /** Customer withdrawal text or the admin cancel reason (US-65, <= 1000 code points). */
    @Column(name = "cancel_reason", length = 1000)
    private String cancelReason;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    /** Admin who cancelled the CR (US-65); null for customer withdrawals; stored, never exposed. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cancelled_by")
    private User cancelledBy;

    /** When an admin marked the CR completed (status COMPLETED, US-65). */
    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    /** Private R2 key of the appendix PDF; never exposed. */
    @Column(name = "appendix_file_key", length = 512)
    private String appendixFileKey;

    @Column(name = "appendix_generated_at")
    private LocalDateTime appendixGeneratedAt;

    /** Version of the unsigned appendix, same rule as {@link Contract#getRevision()}. */
    @Column(name = "appendix_revision", nullable = false)
    private int appendixRevision;

    /** Place of signing entered by the customer at appendix sign. */
    @Column(name = "sign_place", length = 100)
    private String signPlace;

    @Column(name = "customer_signed_at")
    private LocalDateTime customerSignedAt;

    /** Admin who verified the identity; only the name is exposed, to admins. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "identity_verified_by")
    private User identityVerifiedBy;

    @Column(name = "identity_verified_at")
    private LocalDateTime identityVerifiedAt;

    /** How the identity was verified (US-117); null when verified before it. Admins only. */
    @Enumerated(EnumType.STRING)
    @Column(name = "identity_verification_method", length = 20)
    private IdentityVerificationMethod identityVerificationMethod;

    /** The admin's verification note (US-117), personal data: never logged, never in a customer response. */
    @Column(name = "identity_verification_note", length = 1000)
    private String identityVerificationNote;

    /** Admin who signed the appendix for Orivo; stored, never exposed. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "orivo_signed_by")
    private User orivoSignedBy;

    @Column(name = "orivo_signed_at")
    private LocalDateTime orivoSignedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /** True until the entity has been persisted or loaded (drives {@link #isNew()}). */
    @Transient
    @Builder.Default
    private boolean newEntity = true;

    /**
     * Tells Spring Data whether {@code save} must insert (assigned id, no generator).
     *
     * @return true before the first persist/load
     */
    @Override
    public boolean isNew() {
        return newEntity;
    }

    @PrePersist
    protected void onCreate() {
        createdAt = AppTime.nowUtc();
        updatedAt = createdAt;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = AppTime.nowUtc();
    }

    @PostPersist
    @PostLoad
    protected void markNotNew() {
        newEntity = false;
    }
}
