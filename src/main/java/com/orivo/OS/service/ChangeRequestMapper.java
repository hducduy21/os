package com.orivo.OS.service;

import com.orivo.OS.dto.response.ChangeRequestAttachmentResponse;
import com.orivo.OS.dto.response.ChangeRequestDepositInvoiceResponse;
import com.orivo.OS.dto.response.ChangeRequestDetail;
import com.orivo.OS.dto.response.ChangeRequestSummary;
import com.orivo.OS.dto.response.IdentityVerificationResponse;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.ChangeRequestAttachment;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.ProjectStatus;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * Maps Change Request entities to their API views (SD-epic-4-change-request §7). Date-times become
 * {@link java.time.Instant} via {@link AppTime#toInstant}; storage keys and admin ids are never mapped.
 * Stateless and null-safe.
 *
 * @author Claude Code
 */
@Component
public class ChangeRequestMapper {

    /**
     * Formats a CR number as its display code: {@code CR-01} .. {@code CR-99}, then {@code CR-100}.
     *
     * @param seq the per-project number, may be null
     * @return the code, or null when {@code seq} is null
     */
    public static String code(Integer seq) {
        return seq == null ? null : String.format(Locale.ROOT, "CR-%02d", seq);
    }

    /**
     * Maps a CR to its list view.
     *
     * @param cr the CR, may be null
     * @return the summary, or null
     */
    public ChangeRequestSummary toSummary(ChangeRequest cr) {
        if (cr == null) {
            return null;
        }
        return fillSummary(ChangeRequestSummary.builder(), cr).build();
    }

    /**
     * Maps a CR with its attachments and deposit invoice to the customer's detail view.
     *
     * @param cr             the CR, may be null
     * @param attachments    the CR's attachments, may be null (mapped as an empty list)
     * @param depositInvoice the CR deposit invoice, or null when none exists
     * @return the detail, or null when {@code cr} is null
     */
    public ChangeRequestDetail toDetail(ChangeRequest cr, List<ChangeRequestAttachment> attachments,
                                        Invoice depositInvoice) {
        return toDetail(cr, attachments, depositInvoice, null, false);
    }

    /**
     * Maps a CR with its attachments, deposit invoice and balance invoice (US-65) to the detail view.
     *
     * @param cr             the CR, may be null
     * @param attachments    the CR's attachments, may be null (mapped as an empty list)
     * @param depositInvoice the CR deposit invoice, or null when none exists
     * @param balanceInvoice the CR balance invoice, or null when none exists
     * @param admin          whether the caller is an admin; the identity verification record is mapped only then
     * @return the detail, or null when {@code cr} is null
     */
    public ChangeRequestDetail toDetail(ChangeRequest cr, List<ChangeRequestAttachment> attachments,
                                        Invoice depositInvoice, Invoice balanceInvoice, boolean admin) {
        if (cr == null) {
            return null;
        }
        Project project = cr.getProject();
        ChangeRequestDetail.ChangeRequestDetailBuilder<?, ?> builder = ChangeRequestDetail.builder();
        fillSummary(builder, cr);
        return builder
                .projectCode(project != null ? project.getCode() : null)
                .projectName(project != null ? project.getName() : null)
                .description(cr.getDescription())
                .attachments(toAttachments(attachments))
                .rejectionReason(cr.getRejectionReason())
                .rejectedAt(AppTime.toInstant(cr.getRejectedAt()))
                .cancelReason(cr.getCancelReason())
                .cancelledAt(AppTime.toInstant(cr.getCancelledAt()))
                .priceSentAt(AppTime.toInstant(cr.getPriceSentAt()))
                .priceConfirmedAt(AppTime.toInstant(cr.getPriceConfirmedAt()))
                .appendixAvailable(cr.getAppendixFileKey() != null && !cr.getAppendixFileKey().isBlank())
                .appendixGeneratedAt(AppTime.toInstant(cr.getAppendixGeneratedAt()))
                .appendixRevision(cr.getAppendixRevision())
                .signPlace(cr.getSignPlace())
                .customerSignedAt(AppTime.toInstant(cr.getCustomerSignedAt()))
                .identityVerifiedAt(AppTime.toInstant(cr.getIdentityVerifiedAt()))
                .identityVerification(admin
                        ? IdentityVerificationResponse.of(cr.getIdentityVerificationMethod(),
                                cr.getIdentityVerificationNote(), cr.getIdentityVerifiedBy(),
                                cr.getIdentityVerifiedAt())
                        : null)
                .orivoSignedAt(AppTime.toInstant(cr.getOrivoSignedAt()))
                .depositInvoice(toInvoice(depositInvoice))
                .completedAt(AppTime.toInstant(cr.getCompletedAt()))
                .balanceInvoice(toInvoice(balanceInvoice))
                .projectCancelled(project != null && project.getStatus() == ProjectStatus.CANCELLED)
                .projectStatus(project != null ? project.getStatus() : null)
                .updatedAt(AppTime.toInstant(cr.getUpdatedAt()))
                .build();
    }

    /**
     * Maps one attachment (no storage key).
     *
     * @param attachment the attachment, may be null
     * @return the response, or null
     */
    public ChangeRequestAttachmentResponse toAttachment(ChangeRequestAttachment attachment) {
        if (attachment == null) {
            return null;
        }
        return ChangeRequestAttachmentResponse.builder()
                .id(attachment.getId())
                .name(attachment.getName())
                .contentType(attachment.getContentType())
                .kind(attachment.getKind())
                .fileSize(attachment.getFileSize())
                .build();
    }

    private static <B extends ChangeRequestSummary.ChangeRequestSummaryBuilder<?, ?>> B fillSummary(
            B builder, ChangeRequest cr) {
        builder.id(cr.getId())
                .projectId(cr.getProject() != null ? cr.getProject().getId() : null)
                .code(code(cr.getSeq()))
                .title(cr.getTitle())
                .step(cr.getStep())
                .status(cr.getStatus())
                .currency(cr.getCurrency())
                .price(cr.getPrice())
                .deposit(cr.getDeposit())
                .createdAt(AppTime.toInstant(cr.getCreatedAt()));
        return builder;
    }

    private List<ChangeRequestAttachmentResponse> toAttachments(List<ChangeRequestAttachment> attachments) {
        if (attachments == null) {
            return List.of();
        }
        return attachments.stream().map(this::toAttachment).toList();
    }

    private static ChangeRequestDepositInvoiceResponse toInvoice(Invoice invoice) {
        if (invoice == null) {
            return null;
        }
        return ChangeRequestDepositInvoiceResponse.builder()
                .id(invoice.getId())
                .invoiceNumber(invoice.getInvoiceNumber())
                .amount(invoice.getAmount())
                .status(invoice.getStatus())
                .dueAt(AppTime.toInstant(invoice.getDueAt()))
                .paymentMethod(invoice.getPaymentMethod())
                .build();
    }
}
