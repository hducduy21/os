package com.orivo.OS.entity;

import com.orivo.OS.service.AppTime;
import com.orivo.OS.entity.enums.NotificationKind;
import com.orivo.OS.entity.enums.NotificationType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.Map;
import java.util.UUID;

import java.time.LocalDateTime;

/**
 * In-app notification delivered to a user about project events, payments, or general updates.
 *
 * @author Claude Code
 */
@Entity
@Table(name = "notifications")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NotificationKind kind;

    /** Denormalised project name for quick display without a join. */
    @Column(name = "project_name")
    private String projectName;

    /** Optional project the notification refers to (navigation target); plain id, no join. */
    @Column(name = "project_id")
    private UUID projectId;

    /**
     * Event type name ({@link NotificationType}, migration 052); null on rows created before epic-5. Kept as text so
     * a value this build does not know is read and re-saved unchanged (no rewrite on mark-as-read).
     */
    @Column(name = "event_type", length = 60)
    private String eventType;

    /** Event parameters as plain strings (SD-epic-5 §3); null on older rows. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "params")
    private Map<String, String> params;

    /** Optional invoice the notification refers to; plain id, no join. */
    @Column(name = "invoice_id")
    private UUID invoiceId;

    /** Denormalised project code ({@code projects.code}). */
    @Column(name = "project_code", length = 50)
    private String projectCode;

    /** Denormalised customer (project owner) display name. */
    @Column(name = "customer_name")
    private String customerName;

    /** One notification per business event and recipient: unique with {@code user_id} when not null. */
    @Column(name = "dedup_key", length = 200)
    private String dedupKey;

    @Column(nullable = false)
    @Builder.Default
    private boolean read = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /**
     * Returns the event type as an enum.
     *
     * @return the type, or null when the row has none or a name this build does not know
     */
    public NotificationType type() {
        if (eventType == null) {
            return null;
        }
        try {
            return NotificationType.valueOf(eventType);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Sets the event type by enum.
     *
     * @param type the type, may be null
     */
    public void setType(NotificationType type) {
        this.eventType = type == null ? null : type.name();
    }

    @PrePersist
    protected void onCreate() {
        createdAt = AppTime.nowUtc();
    }
}
