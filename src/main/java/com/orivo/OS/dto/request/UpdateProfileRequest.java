package com.orivo.OS.dto.request;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request payload for updating a user's basic profile information. All fields are optional (a {@code null}
 * field is left unchanged). Bean Validation rules (US-9, SD-epic-1 §9): fullName not blank if present and at
 * most 255; companyName and displayTitle at most 255; phone optional (pattern, at most 20, empty string
 * accepted). Violations -> 400 {@code VALIDATION_ERROR} with {@code data.fieldErrors} keyed by field name.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class UpdateProfileRequest {

    @Pattern(regexp = ValidationRules.NOT_BLANK_REGEX, message = ValidationRules.NOT_BLANK)
    @Size(max = ValidationRules.NAME_MAX, message = ValidationRules.MAX_255)
    private String fullName;

    @Size(max = ValidationRules.PHONE_MAX, message = ValidationRules.MAX_20)
    @Pattern(regexp = ValidationRules.PHONE_REGEX, message = ValidationRules.INVALID_PHONE)
    private String phone;

    @Size(max = ValidationRules.NAME_MAX, message = ValidationRules.MAX_255)
    private String companyName;

    @Size(max = ValidationRules.NAME_MAX, message = ValidationRules.MAX_255)
    private String displayTitle;

    /** {@code VIETNAM} or {@code GLOBAL} (US-126). Affects new projects only; confirms an unconfirmed country. */
    @Pattern(regexp = ValidationRules.COUNTRY_REGEX, message = ValidationRules.INVALID_COUNTRY)
    private String country;
}
