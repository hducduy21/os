package com.orivo.OS.entity;

import com.orivo.OS.service.AppTime;
import com.orivo.OS.entity.enums.ProjectContractType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Contract record of a project (one per project, SD-epic-3 §9): number, type, private file key and
 * signing data. The number ({@code FP-{year}-{NNNN}}) is allocated once and reused by every
 * regeneration, retry and signing step.
 *
 * @author Claude Code
 */
@Entity
@Table(name = "contracts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Contract {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Owning project (unique, {@code uk_contracts_project}); plain id, no join. */
    @Column(name = "project_id", nullable = false, updatable = false, unique = true)
    private UUID projectId;

    /** Resolved contract type (a null project contract type counts as {@code FIXED_PRICE}). */
    @Enumerated(EnumType.STRING)
    @Column(name = "contract_type", nullable = false, length = 30, updatable = false)
    private ProjectContractType contractType;

    /** Year of the number (Asia/Ho_Chi_Minh, at record creation). */
    @Column(name = "number_year", nullable = false, updatable = false)
    private Integer numberYear;

    /** Sequence within (type, year), starting at 1. */
    @Column(name = "number_seq", nullable = false, updatable = false)
    private Integer numberSeq;

    /** Human-readable number, e.g. {@code FP-2026-0001}. */
    @Column(name = "contract_number", nullable = false, length = 30, unique = true, updatable = false)
    private String contractNumber;

    /** Private R2 key of the PDF; null until the first successful upload. Never exposed. */
    @Column(name = "file_key", length = 512)
    private String fileKey;

    /**
     * Version of the unsigned document: 1 for the first generation, +1 per regeneration, unchanged by signatures; 0 =
     * generated before US-116.
     */
    @Column(name = "revision", nullable = false)
    private int revision;

    /** Date of the latest generation before customer sign. */
    @Column(name = "sign_date")
    private LocalDate signDate;

    /** Last successful (re)generation. */
    @Column(name = "generated_at")
    private LocalDateTime generatedAt;

    /**
     * Snapshot of the signer info submitted with the last regeneration (US-38, JSON); null until then. Never
     * changed by later edits of the user's profile signer info.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "signer_info")
    @ToString.Exclude
    private SignerInfo signerInfo;

    @Column(name = "signer_info_submitted_at")
    private LocalDateTime signerInfoSubmittedAt;

    /** Place of signing entered by the customer at customer sign (US-21). */
    @Column(name = "sign_place", length = 100)
    private String signPlace;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = AppTime.nowUtc();
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = AppTime.nowUtc();
    }
}
