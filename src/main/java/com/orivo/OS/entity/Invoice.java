package com.orivo.OS.entity;

import com.orivo.OS.service.AppTime;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.InvoiceStatus;
import jakarta.persistence.*;
import java.util.UUID;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Represents a payment invoice issued to a customer for either a deposit or the final balance.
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

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "due_at")
    private LocalDateTime dueAt;

    /**
     * When the invoice was cancelled with its project (US-125, UTC). Kept when a late payment makes the invoice PAID:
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

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = AppTime.nowUtc();
    }
}
