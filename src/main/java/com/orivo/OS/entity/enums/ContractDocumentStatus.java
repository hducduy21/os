package com.orivo.OS.entity.enums;

/**
 * Signing status of a contract document (US-61, SD-epic-6 §4.2), derived by
 * {@code service/ContractDocumentStatusResolver}; same value for customers and admins. Not stored.
 *
 * @author Claude Code
 */
public enum ContractDocumentStatus {
    /** Waiting for the customer's signature. */
    AWAITING_CUSTOMER_SIGNATURE,
    /** Signed by the customer; Orivo has not verified the identity yet. */
    AWAITING_IDENTITY_VERIFICATION,
    /** Identity verified; waiting for the Orivo signature. */
    AWAITING_ORIVO_SIGNATURE,
    /** Signed by both parties. */
    FULLY_SIGNED,
    /** The holder (project or CR) was closed before the document was fully signed. */
    CANCELLED
}
