package com.orivo.OS.entity;

import com.orivo.OS.entity.enums.EmailOutboxStatus;
import com.orivo.OS.service.AppTime;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One queued email (transactional outbox, SD-epic-5 §5.3, migration 054): rendered at enqueue time in the
 * recipient's language and sent by {@code EmailOutboxWorker}. Unique per {@code (recipientUserId, dedupKey)},
 * lead emails per {@code (projectLeadId, dedupKey)}.
 * References are plain ids (no joins). Timestamps are UTC wall time; {@code toString} is not generated so the
 * address and body never reach a log by accident.
 *
 * @author Claude Code
 */
@Entity
@Table(name = "email_outbox")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmailOutbox {

    /** {@code subject} is VARCHAR(500). */
    public static final int SUBJECT_MAX = 500;
    /** {@code last_error} is VARCHAR(500). */
    public static final int LAST_ERROR_MAX = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Null only for the contact of a project lead, who has no account (068): then {@link #projectLeadId} is set. */
    @Column(name = "recipient_user_id")
    private UUID recipientUserId;

    /** Snapshot of the recipient's account email at enqueue time. */
    @Column(name = "to_email", nullable = false)
    private String toEmail;

    /** Language code ({@code vi}/{@code en}) the content was rendered in. */
    @Column(nullable = false, length = 5)
    private String language;

    /** {@link com.orivo.OS.entity.enums.NotificationType} name. */
    @Column(name = "notification_type", nullable = false, length = 60)
    private String notificationType;

    @Column(name = "dedup_key", nullable = false, length = 200)
    private String dedupKey;

    @Column(name = "invoice_id")
    private UUID invoiceId;

    @Column(name = "project_id")
    private UUID projectId;

    /** Chat channel of a {@code CHAT_UNREAD_MESSAGES} email (064, US-58), used by the send-time guard; else null. */
    @Column(name = "chat_channel_id")
    private UUID chatChannelId;

    /** Project lead of an invite email (068, US-104), used by the send-time guard; else null. */
    @Column(name = "project_lead_id")
    private UUID projectLeadId;

    /** Subject without CR/LF, at most {@link #SUBJECT_MAX} code points. */
    @Column(nullable = false, length = SUBJECT_MAX)
    private String subject;

    @Column(name = "body_text", nullable = false, columnDefinition = "TEXT")
    private String bodyText;

    @Column(name = "body_html", nullable = false, columnDefinition = "TEXT")
    private String bodyHtml;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private EmailOutboxStatus status = EmailOutboxStatus.PENDING;

    @Column(nullable = false)
    @Builder.Default
    private int attempts = 0;

    @Column(name = "next_attempt_at", nullable = false)
    private LocalDateTime nextAttemptAt;

    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;

    /** Exception class and SMTP reply code only; never credentials, addresses or content. */
    @Column(name = "last_error", length = LAST_ERROR_MAX)
    private String lastError;

    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = AppTime.nowUtc();
        if (nextAttemptAt == null) {
            nextAttemptAt = createdAt;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = AppTime.nowUtc();
    }
}
