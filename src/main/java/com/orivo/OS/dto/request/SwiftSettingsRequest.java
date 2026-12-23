package com.orivo.OS.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Locale;

/**
 * Body of the admin SWIFT payment details save (US-130, SD-epic-15 §7), a full replace: an absent optional field clears
 * the stored value. Values are normalized before validation (NUL removed, trimmed, {@code swiftCode} upper case, blank
 * optional fields null), so surrounding whitespace never counts towards a length.
 *
 * @author Claude Code
 */
public record SwiftSettingsRequest(
        @NotBlank(message = ValidationRules.REQUIRED)
        @Size(max = ValidationRules.NAME_MAX, message = ValidationRules.MAX_255)
        String beneficiaryName,

        @NotBlank(message = ValidationRules.REQUIRED)
        @Size(max = ValidationRules.ADDRESS_MAX, message = ValidationRules.MAX_500)
        String beneficiaryAddress,

        @NotBlank(message = ValidationRules.REQUIRED)
        @Size(max = ValidationRules.ACCOUNT_NUMBER_MAX, message = ValidationRules.MAX_64)
        String accountNumber,

        @NotBlank(message = ValidationRules.REQUIRED)
        @Size(max = ValidationRules.NAME_MAX, message = ValidationRules.MAX_255)
        String bankName,

        @NotBlank(message = ValidationRules.REQUIRED)
        @Size(max = ValidationRules.ADDRESS_MAX, message = ValidationRules.MAX_500)
        String bankAddress,

        @NotBlank(message = ValidationRules.REQUIRED)
        @Pattern(regexp = ValidationRules.SWIFT_CODE_REGEX, message = ValidationRules.INVALID_SWIFT_CODE)
        String swiftCode,

        @Size(max = ValidationRules.ADDRESS_MAX, message = ValidationRules.MAX_500)
        String intermediaryBank,

        @Size(max = ValidationRules.PAYMENT_NOTE_MAX, message = ValidationRules.MAX_1000)
        String note) {

    /** Normalizes every value, see the class comment. */
    public SwiftSettingsRequest {
        beneficiaryName = clean(beneficiaryName);
        beneficiaryAddress = clean(beneficiaryAddress);
        accountNumber = clean(accountNumber);
        bankName = clean(bankName);
        bankAddress = clean(bankAddress);
        swiftCode = clean(swiftCode);
        swiftCode = swiftCode == null ? null : swiftCode.toUpperCase(Locale.ROOT);
        intermediaryBank = clean(intermediaryBank);
        note = clean(note);
    }

    private static String clean(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.replace("\u0000", "").strip();
        return value.isEmpty() ? null : value;
    }
}
