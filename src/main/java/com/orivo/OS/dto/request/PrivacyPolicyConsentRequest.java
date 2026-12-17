package com.orivo.OS.dto.request;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

/**
 * Request body for updating the user's Personal Data Processing Policy consent. {@code accepted} is required
 * (US-9, SD-epic-1 §9): a missing or {@code null} value -> 400 {@code VALIDATION_ERROR} with
 * {@code data.fieldErrors.accepted}.
 *
 * @author Claude Code
 */
@Getter
@Setter
public class PrivacyPolicyConsentRequest {

    /** {@code true} to accept the policy, {@code false} to withdraw consent. Required. */
    @NotNull(message = ValidationRules.REQUIRED)
    private Boolean accepted;
}
