package com.fis.OS.dto.request;

import lombok.Getter;
import lombok.Setter;

/**
 * Request body for updating the user's Personal Data Processing Policy consent.
 *
 * @author Claude Code
 */
@Getter
@Setter
public class PrivacyPolicyConsentRequest {

    /** {@code true} to accept the policy, {@code false} to withdraw consent. */
    private boolean accepted;
}
