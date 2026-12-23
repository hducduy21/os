package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.ProjectStatus;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.Instant;
import java.util.List;

/**
 * Full Change Request view for the project owner and admins (SD-epic-4-change-request §7, schema
 * {@code ChangeRequestDetail}) = {@link ChangeRequestSummary} + content, attachments, reasons and signing dates.
 * Never carries storage keys or the ids of the admins who rejected/verified/signed.
 *
 * @author Claude Code
 */
@Getter
@SuperBuilder
@NoArgsConstructor
public class ChangeRequestDetail extends ChangeRequestSummary {
    private String projectCode;
    private String projectName;
    private String description;
    /** Always an array (empty when none). */
    private List<ChangeRequestAttachmentResponse> attachments;
    private String rejectionReason;
    private Instant rejectedAt;
    private String cancelReason;
    private Instant cancelledAt;
    private Instant priceSentAt;
    private Instant priceConfirmedAt;
    /** True when an appendix PDF has been generated. */
    private boolean appendixAvailable;
    private Instant appendixGeneratedAt;
    private String signPlace;
    private Instant customerSignedAt;
    private Instant identityVerifiedAt;
    private Instant orivoSignedAt;
    /** CR deposit invoice; null until Orivo sign and when the deposit is 0 (US-30). */
    private ChangeRequestDepositInvoiceResponse depositInvoice;
    /** When an admin marked the CR completed (US-65); null otherwise. */
    private Instant completedAt;
    /** CR balance invoice (price - deposit); null until completion and when the balance is 0 (US-65). */
    private ChangeRequestDepositInvoiceResponse balanceInvoice;
    /** True when the project is cancelled: the CR is frozen (viewable, every action refused). */
    private boolean projectCancelled;
    /** Status of the project (US-124): every CR action is refused while it is PAUSED or CANCELLED. */
    private ProjectStatus projectStatus;
    private Instant updatedAt;
}
