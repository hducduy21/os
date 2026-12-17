package com.orivo.OS.entity;

import com.orivo.OS.entity.enums.ReminderStage;
import com.orivo.OS.service.AppTime;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One processed reminder stage of an invoice (US-54, SD-epic-5 §5.4, migration 055). Unique per
 * {@code (invoiceId, stage)}; recorded even when the customer has both reminder channels off. The invoice is a plain
 * id (no join).
 *
 * @author Claude Code
 */
@Entity
@Table(name = "invoice_reminders")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InvoiceReminder {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "invoice_id", nullable = false)
    private UUID invoiceId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReminderStage stage;

    /** Asia/Ho_Chi_Minh date of the job run that processed the stage. */
    @Column(name = "business_date", nullable = false)
    private LocalDate businessDate;

    /** UTC wall time. */
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = AppTime.nowUtc();
        }
    }
}
