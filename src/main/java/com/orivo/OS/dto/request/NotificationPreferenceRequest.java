package com.orivo.OS.dto.request;

import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request payload for updating a user's notification channel preferences. The booleans are a full overwrite
 * (omitted = false); {@code emailLanguage} is optional: null keeps the stored value, any value other than
 * {@code vi} / {@code en} is rejected with 400 {@code VALIDATION_ERROR} (US-50). {@code teamMessagesEmail} (US-57) is
 * a {@link Boolean}: null/absent keeps the stored value (a new row starts with {@code true}), so an old client never
 * turns chat emails off.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class NotificationPreferenceRequest {

    private boolean stageChanges;
    private boolean stageChangesEmail;
    private boolean paymentReceipts;
    private boolean paymentReceiptsEmail;
    private boolean teamMessages;

    /** Email for new chat messages (US-57); null keeps the stored value. */
    private Boolean teamMessagesEmail;
    private boolean productUpdates;
    private boolean productUpdatesEmail;

    /** Optional email language code ({@code vi} or {@code en}); null keeps the stored value. */
    @Pattern(regexp = "^(vi|en)$", message = "must be one of: vi, en")
    private String emailLanguage;
}
