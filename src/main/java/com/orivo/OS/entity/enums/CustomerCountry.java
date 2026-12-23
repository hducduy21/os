package com.orivo.OS.entity.enums;

import java.util.Optional;

/**
 * Where a customer is based (US-126, SD-epic-14 §2). Carries the defaults that depend on it, so services never switch
 * on the country. Stored by name on {@code users}, {@code projects} and {@code project_leads} (074).
 *
 * @author Claude Code
 */
public enum CustomerCountry {
    VIETNAM(ProjectCurrency.VND, EmailLanguage.VI),
    GLOBAL(ProjectCurrency.USD, EmailLanguage.EN);

    /** Country of a request that names none, and of every row created before 074. */
    public static final CustomerCountry DEFAULT = VIETNAM;

    private final ProjectCurrency defaultCurrency;
    private final EmailLanguage defaultEmailLanguage;

    CustomerCountry(ProjectCurrency defaultCurrency, EmailLanguage defaultEmailLanguage) {
        this.defaultCurrency = defaultCurrency;
        this.defaultEmailLanguage = defaultEmailLanguage;
    }

    /**
     * Returns the project currency used when the customer names none.
     *
     * @return the default currency
     */
    public ProjectCurrency defaultCurrency() {
        return defaultCurrency;
    }

    /**
     * Returns the email language of a new account whose visitor chose none.
     *
     * @return the default email language
     */
    public EmailLanguage defaultEmailLanguage() {
        return defaultEmailLanguage;
    }

    /**
     * Returns the language of the contract documents of a project in this country (US-135, SD-epic-16 §2). It does not
     * depend on the language the customer reads emails or the UI in.
     *
     * @return English for GLOBAL, Vietnamese for VIETNAM
     */
    public EmailLanguage documentLanguage() {
        return this == GLOBAL ? EmailLanguage.EN : EmailLanguage.VI;
    }

    /**
     * Finds the country with the given name (exact, case-sensitive match).
     *
     * @param name the name, may be null
     * @return the matching country, or empty for null or an unknown name
     */
    public static Optional<CustomerCountry> fromName(String name) {
        for (CustomerCountry country : values()) {
            if (country.name().equals(name)) {
                return Optional.of(country);
            }
        }
        return Optional.empty();
    }
}
