package com.orivo.OS.dto.request;

import com.fasterxml.jackson.annotation.JsonSetter;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * Request body for the customer registration endpoint. Bean Validation rules (US-9, SD-epic-1 §9): email
 * required, valid, at most 255; password 8 to 72; fullName required at most 255; phone optional (pattern,
 * at most 20); companyName at most 255. Violations -> 400 {@code VALIDATION_ERROR} with {@code data.fieldErrors}.
 *
 * @author Claude Code
 */
@Getter
@Setter
public class RegisterRequest {

    @NotBlank(message = ValidationRules.REQUIRED)
    @Email(regexp = ValidationRules.EMAIL_DOMAIN_REGEX, message = ValidationRules.INVALID_EMAIL)
    @Size(max = ValidationRules.EMAIL_MAX, message = ValidationRules.MAX_255)
    private String email;

    @NotBlank(message = ValidationRules.REQUIRED)
    @Size(min = ValidationRules.PASSWORD_MIN, max = ValidationRules.PASSWORD_MAX,
            message = ValidationRules.PASSWORD_LENGTH)
    private String password;

    @NotBlank(message = ValidationRules.REQUIRED)
    @Size(max = ValidationRules.NAME_MAX, message = ValidationRules.MAX_255)
    private String fullName;

    @Size(max = ValidationRules.PHONE_MAX, message = ValidationRules.MAX_20)
    @Pattern(regexp = ValidationRules.PHONE_REGEX, message = ValidationRules.INVALID_PHONE)
    private String phone;

    @Size(max = ValidationRules.NAME_MAX, message = ValidationRules.MAX_255)
    private String companyName;

    /** {@code VIETNAM} or {@code GLOBAL} (US-126); absent counts as VIETNAM. */
    @Pattern(regexp = ValidationRules.COUNTRY_REGEX, message = ValidationRules.INVALID_COUNTRY)
    private String country;

    /** {@code vi} or {@code en}; sent only when the visitor chose a language, else the country decides. */
    @Pattern(regexp = ValidationRules.LANGUAGE_REGEX, message = ValidationRules.INVALID_LANGUAGE)
    private String language;

    /**
     * Must be {@code true} — the user explicitly agrees to the Personal Data Processing Policy
     * (Nghị định 13/2023/NĐ-CP) before an account can be created. Absent, {@code null}, {@code false} or a non-boolean value (strict, BUG-081/082) -> 400
     * {@code PRIVACY_POLICY_NOT_ACCEPTED} (checked in the service, US-13).
     */
    private boolean privacyPolicyAccepted;

    /**
     * JSON binding of {@code privacyPolicyAccepted}: only the JSON boolean {@code true} is consent; {@code null},
     * {@code "true"}, {@code 1} or any other non-boolean value binds as {@code false} (BUG-081/082, strict boolean,
     * see {@link ConsentFlag}). Java callers use {@code setPrivacyPolicyAccepted(boolean)}.
     *
     * @param raw the raw JSON value
     */
    @JsonSetter("privacyPolicyAccepted")
    public void readPrivacyPolicyAccepted(Object raw) {
        this.privacyPolicyAccepted = ConsentFlag.isAccepted(raw);
    }
}
