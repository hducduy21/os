package com.orivo.OS.entity;

import com.orivo.OS.entity.converter.EmailLanguageConverter;
import com.orivo.OS.entity.enums.EmailLanguage;
import jakarta.persistence.*;
import lombok.*;
import java.util.UUID;

/**
 * Stores a user's notification channel preferences for different event categories.
 * Created automatically when a user registers; a user without a row gets the builder defaults (US-50) and the row
 * is created on the first preference update.
 *
 * @author Claude Code
 */
@Entity
@Table(name = "notification_preferences")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class NotificationPreference {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", unique = true, nullable = false)
    private User user;

    @Column(nullable = false)
    @Builder.Default
    private boolean stageChanges = true;

    @Column(name = "stage_changes_email", nullable = false)
    @Builder.Default
    private boolean stageChangesEmail = true;

    @Column(nullable = false)
    @Builder.Default
    private boolean paymentReceipts = true;

    @Column(name = "payment_receipts_email", nullable = false)
    @Builder.Default
    private boolean paymentReceiptsEmail = true;

    @Column(nullable = false)
    @Builder.Default
    private boolean teamMessages = true;

    /** Email for new chat messages (063, US-57); on by default, also for rows created before the column. */
    @Column(name = "team_messages_email", nullable = false)
    @Builder.Default
    private boolean teamMessagesEmail = true;

    @Column(nullable = false)
    @Builder.Default
    private boolean productUpdates = false;

    @Column(name = "product_updates_email", nullable = false)
    @Builder.Default
    private boolean productUpdatesEmail = false;

    /**
     * Language of notification emails and stored notification text (053, US-50); default {@code vi}. Unknown
     * stored values are read as {@code vi}, see {@link EmailLanguageConverter}.
     */
    @Convert(converter = EmailLanguageConverter.class)
    @Column(name = "email_language", nullable = false, length = 5)
    @Builder.Default
    private EmailLanguage emailLanguage = EmailLanguage.DEFAULT;
}
