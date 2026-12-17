package com.orivo.OS.service;

import com.orivo.OS.dto.request.SignerInfoRequest;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.enums.SignerIdType;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Validation and normalisation of the signer information sent with a contract regeneration (US-38,
 * SD-epic-3 §13). Every field is required and trimmed:
 * <ul>
 *   <li>{@code name}: non-blank, at most {@value #MAX_NAME_LENGTH} characters;</li>
 *   <li>{@code idType}: one of {@link SignerIdType} (exact enum name);</li>
 *   <li>{@code idNumber}: non-blank and matching the rule of its type ({@link SignerIdType#isValidNumber});</li>
 *   <li>{@code phone}: {@code ^\+?[0-9 .-]{8,20}$};</li>
 *   <li>{@code email}: a valid address, at most {@value #MAX_EMAIL_LENGTH} characters;</li>
 *   <li>{@code address}: non-blank, at most {@value #MAX_ADDRESS_LENGTH} characters.</li>
 * </ul>
 * All problems are reported at once as 400 {@link ErrorCode#INVALID_SIGNER_INFO} with one reason per field.
 * Reasons never contain the submitted values (the ID number must not leak into logs or responses).
 *
 * @author Claude Code
 */
public final class SignerInfoValidator {

    public static final String NAME_FIELD = "name";
    public static final String ID_TYPE_FIELD = "idType";
    public static final String ID_NUMBER_FIELD = "idNumber";
    public static final String PHONE_FIELD = "phone";
    public static final String EMAIL_FIELD = "email";
    public static final String ADDRESS_FIELD = "address";

    public static final int MAX_NAME_LENGTH = 255;
    public static final int MAX_EMAIL_LENGTH = 255;
    public static final int MAX_ADDRESS_LENGTH = 500;

    static final Pattern PHONE_PATTERN = Pattern.compile("^\\+?[0-9 .-]{8,20}$");

    /**
     * Pragmatic e-mail check: one {@code @}, a local part of allowed characters without leading, trailing or
     * double dots, and a domain of dot-separated labels (letters, digits, hyphens) with at least one dot.
     */
    static final Pattern EMAIL_PATTERN = Pattern.compile(
            "^[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*"
                    + "@(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\\.)+[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?$");

    static final String REQUIRED = "must not be blank";

    private SignerInfoValidator() {
    }

    /**
     * Validates the request and returns the trimmed value object to store ({@code updatedAt} not set).
     *
     * @param request the submitted signer information; null counts as every field missing
     * @return the normalised signer info
     * @throws FieldValidationException ({@code INVALID_SIGNER_INFO}) with every invalid field when any rule fails
     */
    public static SignerInfo normalize(SignerInfoRequest request) {
        SignerInfoRequest in = request != null ? request : new SignerInfoRequest();
        Map<String, String> errors = new LinkedHashMap<>();

        String name = trim(in.getName());
        if (name == null) {
            errors.put(NAME_FIELD, REQUIRED);
        } else if (name.length() > MAX_NAME_LENGTH) {
            errors.put(NAME_FIELD, "must be at most " + MAX_NAME_LENGTH + " characters");
        }

        SignerIdType idType = parseIdType(trim(in.getIdType()), errors);

        String idNumber = trim(in.getIdNumber());
        if (idNumber == null) {
            errors.put(ID_NUMBER_FIELD, REQUIRED);
        } else if (idType != null && !idType.isValidNumber(idNumber)) {
            errors.put(ID_NUMBER_FIELD, idNumberRule(idType));
        }

        String phone = trim(in.getPhone());
        if (phone == null) {
            errors.put(PHONE_FIELD, REQUIRED);
        } else if (!PHONE_PATTERN.matcher(phone).matches()) {
            errors.put(PHONE_FIELD, "must be 8 to 20 digits, spaces, dots or hyphens, optionally starting with +");
        }

        String email = trim(in.getEmail());
        if (email == null) {
            errors.put(EMAIL_FIELD, REQUIRED);
        } else if (email.length() > MAX_EMAIL_LENGTH) {
            errors.put(EMAIL_FIELD, "must be at most " + MAX_EMAIL_LENGTH + " characters");
        } else if (!EMAIL_PATTERN.matcher(email).matches()) {
            errors.put(EMAIL_FIELD, "must be a valid email address");
        }

        String address = trim(in.getAddress());
        if (address == null) {
            errors.put(ADDRESS_FIELD, REQUIRED);
        } else if (address.length() > MAX_ADDRESS_LENGTH) {
            errors.put(ADDRESS_FIELD, "must be at most " + MAX_ADDRESS_LENGTH + " characters");
        }

        if (!errors.isEmpty()) {
            throw new FieldValidationException(ErrorCode.INVALID_SIGNER_INFO, errors);
        }
        return SignerInfo.builder()
                .name(name)
                .idType(idType)
                .idNumber(idNumber)
                .phone(phone)
                .email(email)
                .address(address)
                .build();
    }

    private static SignerIdType parseIdType(String raw, Map<String, String> errors) {
        if (raw == null) {
            errors.put(ID_TYPE_FIELD, REQUIRED);
            return null;
        }
        for (SignerIdType type : SignerIdType.values()) {
            if (type.name().equals(raw)) {
                return type;
            }
        }
        errors.put(ID_TYPE_FIELD, "must be one of CCCD, PASSPORT, OTHER");
        return null;
    }

    private static String idNumberRule(SignerIdType idType) {
        return switch (idType) {
            case CCCD -> "must be exactly 12 digits";
            case PASSPORT -> "must be 6 to 9 letters or digits";
            case OTHER -> "must be at most 50 characters";
        };
    }

    /** Trims the value; null or blank becomes null. */
    private static String trim(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
