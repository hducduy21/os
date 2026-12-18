package com.orivo.OS.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Response payload containing a user's notification preference settings.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationPreferenceResponse {

    private boolean stageChanges;
    private boolean stageChangesEmail;
    private boolean paymentReceipts;
    private boolean paymentReceiptsEmail;
    private boolean teamMessages;
    private boolean teamMessagesEmail;
    private boolean productUpdates;
    private boolean productUpdatesEmail;

    /** Email language code ({@code vi} or {@code en}); always present. */
    private String emailLanguage;
}
