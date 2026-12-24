package com.orivo.OS.service;

import com.orivo.OS.dto.request.ValidationRules;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.exception.FieldValidationException;

/**
 * Reads the country and language of a request (US-126/US-127, SD-epic-14 §2). The DTOs reject bad values first; the
 * checks here keep the services safe for other callers. Pure static, no Spring.
 *
 * @author Claude Code
 */
public final class CustomerCountries {

    private static final String COUNTRY = "country";
    private static final String LANGUAGE = "language";

    private CustomerCountries() {
    }

    /**
     * Parses a request country.
     *
     * @param raw      the request value; null means not sent
     * @param fallback the country used when none was sent
     * @return the country
     * @throws FieldValidationException {@code VALIDATION_ERROR} on {@code country} for an unknown value
     */
    public static CustomerCountry parse(String raw, CustomerCountry fallback) {
        if (raw == null) {
            return fallback;
        }
        return CustomerCountry.fromName(raw)
                .orElseThrow(() -> new FieldValidationException(COUNTRY, ValidationRules.INVALID_COUNTRY));
    }

    /**
     * Decides the email language of a new account: the language the visitor chose, else the country's default.
     *
     * @param raw     the request language; null when the visitor did not choose one
     * @param country the country of the new account
     * @return the email language
     * @throws FieldValidationException {@code VALIDATION_ERROR} on {@code language} for an unknown value
     */
    public static EmailLanguage emailLanguage(String raw, CustomerCountry country) {
        if (raw == null) {
            return country.defaultEmailLanguage();
        }
        return EmailLanguage.fromCode(raw)
                .orElseThrow(() -> new FieldValidationException(LANGUAGE, ValidationRules.INVALID_LANGUAGE));
    }
}
