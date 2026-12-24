package com.orivo.OS.entity;

import com.orivo.OS.service.AppTime;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.InvoiceStatus;
import jakarta.persistence.*;
import java.util.UUID;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Represents a payment invoice issued to a customer: a deposit, a final balance or the story points of a period.
 *
 * @author Claude Code
 */
@Entity
@Table(name = "invoices")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Invoice {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Human-readable unique invoice number, e.g. "INV-2025-0001". */
    @Column(name = "invoice_number", unique = true)
    private String invoiceNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    /**
     * The Change Request this invoice belongs to (CR deposit invoice, US-30); null for the project's own invoices.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "change_request_id")
    private ChangeRequest changeRequest;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InvoiceKind kind;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private InvoiceStatus status = InvoiceStatus.PENDING;

    @Column(name = "payment_method")
    private String paymentMethod;

    /** Currency really paid or claimed (076, US-131); null while unpaid and on rows paid before 076. */
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_currency", length = 10)
    private BudgetCurrency paymentCurrency;

    /** Amount really paid or claimed, in {@link #paymentCurrency}; {@link #amount} and the project totals are never converted. */
    @Column(name = "payment_amount", precision = 18, scale = 2)
    private BigDecimal paymentAmount;

    /** VND per USD used for {@link #paymentAmount}; null when nothing was converted. */
    @Column(name = "exchange_rate", precision = 12, scale = 4)
    private BigDecimal exchangeRate;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "due_at")
    private LocalDateTime dueAt;

    /**
     * When the invoice was cancelled with its project (US-125) or voided (US-140), UTC. Kept when a late payment makes the invoice PAID:
     * PAID with this set means "paid after cancel, refund needed".
     */
    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    /** Unique order code sent to PayOS when a QR payment link is created for this invoice. */
    @Column(name = "payos_order_code", unique = true)
    private Long payosOrderCode;

    @Column(name = "payos_payment_link_id")
    private String payosPaymentLinkId;

    @Column(name = "payos_checkout_url", length = 2048)
    private String payosCheckoutUrl;

    /** Raw QR content string returned by PayOS, rendered as a QR code on the client. */
    @Column(name = "payos_qr_code", columnDefinition = "TEXT")
    private String payosQrCode;

    @Column(name = "payos_expired_at")
    private LocalDateTime payosExpiredAt;

    /** Whole VND amount of the current PayOS link (076); null on older links = the invoice amount. */
    @Column(name = "payos_amount")
    private Long payosAmount;

    /** VND per USD used for {@link #payosAmount}; null for a VND invoice. */
    @Column(name = "payos_exchange_rate", precision = 12, scale = 4)
    private BigDecimal payosExchangeRate;

    /** When the customer reported the SWIFT transfer (076, US-132, UTC); null = no current claim. Kept on cancel. */
    @Column(name = "transfer_reported_at")
    private LocalDateTime transferReportedAt;

    /** When an admin last returned a claim as not received (076, US-133, UTC); cleared by a new claim. */
    @Column(name = "transfer_rejected_at")
    private LocalDateTime transferRejectedAt;

    /** Reason of {@link #transferRejectedAt}; shown to the customer, never logged. */
    @Column(name = "transfer_rejection_reason", length = 1000)
    private String transferRejectionReason;

    /** First day billed by a PERIOD invoice (077, US-140), a business date; null for other kinds, like the next fields. */
    @Column(name = "period_start")
    private LocalDate periodStart;

    /** Last day billed, inclusive. */
    @Column(name = "period_end")
    private LocalDate periodEnd;

    /** Delivered story points; {@link #amount} = points x {@link #pointRate}. */
    @Column(name = "story_points")
    private Integer storyPoints;

    /** Copy of the project's locked rate per point. */
    @Column(name = "point_rate", precision = 12, scale = 2)
    private BigDecimal pointRate;

    /** Note of the admin; shown to the customer, never logged. */
    @Column(name = "note", length = 1000)
    private String note;

    /** Why the invoice was voided; shown to the customer, never logged. Null when cancelled with the project. */
    @Column(name = "cancel_reason", length = 1000)
    private String cancelReason;

    /** Client id of the form that created the invoice, so a double submit creates one invoice. */
    @Column(name = "request_id", unique = true, updatable = false)
    private UUID requestId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = AppTime.nowUtc();
    }
}
