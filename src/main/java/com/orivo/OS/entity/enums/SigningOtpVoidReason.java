package com.orivo.OS.entity.enums;

/**
 * Why an emailed signing code can no longer be used (US-119, SD-epic-3 §24.4).
 *
 * @author Claude Code
 */
public enum SigningOtpVoidReason {
    /** A newer code was requested. */
    REPLACED,
    /** The email could not be sent. */
    SEND_FAILED,
    /** The allowed wrong tries were used up. */
    TOO_MANY_ATTEMPTS,
    /** The document was regenerated, or the stored PDF is not the one the code was issued for. */
    DOCUMENT_CHANGED,
    /** The Change Request was closed (US-120). */
    CR_CLOSED
}
