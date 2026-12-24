package com.orivo.OS.dto.request;

import com.orivo.OS.entity.enums.ProjectTimeline;
import com.orivo.OS.entity.enums.ProjectType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Project request of the public home page form (US-107, SD-epic-10 §6.2).
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class WebsiteLeadRequest {

    @NotNull(message = ValidationRules.REQUIRED)
    private ProjectType type;

    @NotBlank(message = ValidationRules.REQUIRED)
    @Size(max = ValidationRules.DESCRIPTION_MAX, message = ValidationRules.MAX_10000)
    private String description;

    /** Absent or null counts as {@link ProjectTimeline#ORIVO_ESTIMATE}. */
    private ProjectTimeline timeline;

    @NotBlank(message = ValidationRules.REQUIRED)
    @Email(regexp = ValidationRules.EMAIL_DOMAIN_REGEX, message = ValidationRules.INVALID_EMAIL)
    @Size(max = ValidationRules.EMAIL_MAX, message = ValidationRules.MAX_255)
    private String email;

    @NotBlank(message = ValidationRules.REQUIRED)
    @Size(max = ValidationRules.PHONE_MAX, message = ValidationRules.MAX_20)
    @Pattern(regexp = ValidationRules.PHONE_OR_BLANK_REGEX, message = ValidationRules.INVALID_PHONE)
    private String phone;

    /** {@code VIETNAM} or {@code GLOBAL} (US-127); absent counts as VIETNAM. Also sets the lead currency. */
    @Pattern(regexp = ValidationRules.COUNTRY_REGEX, message = ValidationRules.INVALID_COUNTRY)
    private String country;

    /** Honeypot: hidden in the form, so only bots fill it. Deliberately not validated. */
    private String referralNote;

    /**
     * Sets the email without surrounding whitespace, so a padded value is not a format error.
     *
     * @param email the raw value; may be null
     */
    public void setEmail(String email) {
        this.email = email == null ? null : email.trim();
    }
}
