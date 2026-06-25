package com.fis.OS.entity;

import jakarta.persistence.*;
import lombok.*;
import java.util.UUID;

/**
 * Stores a user's notification channel preferences for different event categories.
 * Created automatically when a user registers.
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
    private boolean proposalReady = true;

    @Column(name = "proposal_ready_email", nullable = false)
    @Builder.Default
    private boolean proposalReadyEmail = true;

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

    @Column(nullable = false)
    @Builder.Default
    private boolean productUpdates = false;

    @Column(name = "product_updates_email", nullable = false)
    @Builder.Default
    private boolean productUpdatesEmail = false;
}
