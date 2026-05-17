package com.fis.OS.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request payload for updating a user's notification channel preferences.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class NotificationPreferenceRequest {

    private boolean proposalReady;
    private boolean proposalReadyEmail;
    private boolean stageChanges;
    private boolean stageChangesEmail;
    private boolean paymentReceipts;
    private boolean paymentReceiptsEmail;
    private boolean teamMessages;
    private boolean productUpdates;
    private boolean productUpdatesEmail;
}
