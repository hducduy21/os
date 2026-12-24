package com.orivo.OS.entity.enums;

/**
 * How an admin verified the signer's identity outside the system (US-116, SD-epic-3 §24.2). Stored by name.
 *
 * @author Claude Code
 */
public enum IdentityVerificationMethod {
    VIDEO_CALL,
    IN_PERSON,
    PHONE_CALL,
    OTHER
}
