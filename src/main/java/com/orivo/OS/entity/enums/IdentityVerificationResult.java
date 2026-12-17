package com.orivo.OS.entity.enums;

/**
 * Outcome of the admin's identity verification of the customer who signed the contract
 * (column {@code projects.identity_verification_result}).
 *
 * @author Claude Code
 */
public enum IdentityVerificationResult {
    /** Identity confirmed; the contract moves on to the Orivo signature. */
    VERIFIED,
    /** Identity rejected; the project is cancelled. */
    CANCELLED
}
