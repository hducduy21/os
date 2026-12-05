package com.fis.OS.entity.enums;

/**
 * Type of the identity document of the person who signs the contract for the customer (US-38,
 * SD-epic-3 §6.2). The title is printed in the contract instead of the fixed "Số CCCD" label.
 *
 * @author Claude Code
 */
public enum SignerIdType {
    /** Vietnamese citizen identity card (CCCD). */
    CCCD("ID number"),
    /** Passport. */
    PASSPORT("Passport number"),
    /** Any other identity document. */
    OTHER("Other ID number");

    private final String title;

    SignerIdType(String title) {
        this.title = title;
    }

    /**
     * Returns the label of the ID number for this type, as printed in the contract.
     *
     * @return the title, e.g. {@code "ID number"} for CCCD
     */
    public String title() {
        return title;
    }
}
