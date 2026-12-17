package com.orivo.OS.entity.enums;

import java.util.regex.Pattern;

/**
 * Type of the identity document of the person who signs the contract for the customer (US-38,
 * SD-epic-3 §6.2, §12, §13). Each type carries its title, printed in the contract instead of the fixed
 * "Số CCCD" label, and the rule its ID number must match.
 *
 * @author Claude Code
 */
public enum SignerIdType {
    /** Vietnamese citizen identity card (CCCD): exactly 12 digits. */
    CCCD("ID number", Pattern.compile("^\\d{12}$")),
    /** Passport: 6 to 9 letters or digits. */
    PASSPORT("Passport number", Pattern.compile("^[A-Za-z0-9]{6,9}$")),
    /** Any other identity document: any non-blank text of at most 50 characters. */
    OTHER("Other ID number", Pattern.compile("^(?=.*\\S).{1,50}$", Pattern.DOTALL));

    private final String title;
    private final Pattern numberPattern;

    SignerIdType(String title, Pattern numberPattern) {
        this.title = title;
        this.numberPattern = numberPattern;
    }

    /**
     * Returns the label of the ID number for this type, as printed in the contract.
     *
     * @return the title, e.g. {@code "ID number"} for CCCD
     */
    public String title() {
        return title;
    }

    /**
     * Returns the pattern an ID number of this type must match (applied to the trimmed value).
     *
     * @return the validation pattern
     */
    public Pattern numberPattern() {
        return numberPattern;
    }

    /**
     * Checks an ID number against the rule of this type. The value is trimmed first; null or blank is invalid.
     *
     * @param idNumber the ID number as entered, may be null
     * @return true when the trimmed value matches this type's pattern
     */
    public boolean isValidNumber(String idNumber) {
        if (idNumber == null) {
            return false;
        }
        String trimmed = idNumber.trim();
        return !trimmed.isEmpty() && numberPattern.matcher(trimmed).matches();
    }
}
