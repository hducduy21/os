package com.orivo.OS.service;

/**
 * Masks contact details for the public view of a lead (SD-epic-10 §6.2).
 *
 * @author Claude Code
 */
public final class ContactMasker {

    private static final String MASK = "***";
    private static final int VISIBLE_DIGITS = 3;

    private ContactMasker() {
    }

    /**
     * Masks an email: first character, {@code ***@}, domain ({@code nam@example.com} -> {@code n***@example.com}).
     *
     * @param email the email; may be null
     * @return the masked email, null for null or blank; only the mask when the value is not an email
     */
    public static String email(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        int at = email.lastIndexOf('@');
        if (at <= 0) {
            return MASK;
        }
        return email.substring(0, email.offsetByCodePoints(0, 1)) + MASK + email.substring(at);
    }

    /**
     * Masks a phone number: {@code ***} and its last 3 digits, separators ignored.
     *
     * @param phone the phone number; may be null
     * @return the masked number, null for null or blank; only the mask when there are no more than 3 digits
     */
    public static String phone(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }
        String digits = phone.replaceAll("\\D", "");
        return digits.length() <= VISIBLE_DIGITS ? MASK : MASK + digits.substring(digits.length() - VISIBLE_DIGITS);
    }
}
