package com.orivo.OS.service;

import com.orivo.OS.dto.request.ProjectLeadRequest;
import com.orivo.OS.dto.request.ValidationRules;
import com.orivo.OS.entity.FeatureSpec;
import com.orivo.OS.entity.NonFunctionalRequirement;
import com.orivo.OS.entity.ProjectEntityInfo;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.ProjectLinks;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.EntityType;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.enums.ProjectCurrency;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Service-level validation and normalisation of project lead data (US-101/US-102, SD-epic-10 §6.1), on top of the
 * Bean Validation of {@link ProjectLeadRequest}. Everything is checked before the lead is touched, so a rejected
 * request changes nothing. Pure static, no Spring.
 *
 * @author Claude Code
 */
public final class ProjectLeadFields {

    static final String NAME = "name";
    static final String TYPE = "type";
    static final String DESCRIPTION = "description";
    static final String CONTACT_EMAIL = "contactEmail";
    static final String BUDGET_CURRENCY = "budgetCurrency";
    static final String CONTRACT_TYPE = "contractType";

    /** Reason when neither contact email nor phone is given. */
    public static final String CONTACT_REQUIRED = "email or phone is required";
    /** Reason for a currency other than VND/USD. */
    public static final String CURRENCY_INVALID = "must be VND or USD";
    /** Reason for a contract type other than FIXED_PRICE. */
    public static final String CONTRACT_TYPE_INVALID = "must be one of: FIXED_PRICE, CONTINUOUS";

    private ProjectLeadFields() {
    }

    /**
     * Validates the request and copies every field onto the lead (full replace: absent, null or blank clears;
     * an absent country keeps the lead's, an absent currency becomes the default of the country).
     *
     * @param request             the request, already checked by Bean Validation
     * @param lead                the lead to fill; unchanged when an exception is thrown
     * @param descriptionRequired true when the lead is shared and must keep a description
     * @throws FieldValidationException {@code VALIDATION_ERROR} with all invalid fields, or
     *                                  {@code INVALID_PROJECT_SPECS} for the spec lists
     */
    public static void apply(ProjectLeadRequest request, ProjectLead lead, boolean descriptionRequired) {
        String email = clean(EmailNormalizer.normalize(request.getContactEmail()));
        String phone = clean(request.getContactPhone());
        String description = multiline(request.getDescription());
        String address = clean(request.getEntityAddress());
        CustomerCountry country = CustomerCountries.parse(request.getCountry(), lead.getCountry());
        Map<String, String> errors = new LinkedHashMap<>();
        if (email == null && phone == null) {
            errors.put(CONTACT_EMAIL, CONTACT_REQUIRED);
        }
        if (descriptionRequired && description == null) {
            errors.put(DESCRIPTION, ValidationRules.REQUIRED);
        }
        ProjectCurrency currency = parseCurrency(request.getBudgetCurrency(), country, errors);
        ProjectContractType contractType = parseContractType(request.getContractType(), errors);
        try {
            ProjectEntityFields.requireAddressForType(request.getEntityType(), address);
        } catch (FieldValidationException e) {
            errors.putAll(e.getFieldErrors());
        }
        if (!errors.isEmpty()) {
            throw new FieldValidationException(errors);
        }
        ProjectSpecs.Normalized specs = ProjectSpecs.normalize(
                featureSpecsWithoutNul(request.getFeatureSpecs()),
                nonFunctionalWithoutNul(request.getNonFunctional()));

        lead.setContactName(clean(request.getContactName()));
        lead.setContactEmail(email);
        lead.setContactPhone(phone);
        lead.setInternalNotes(multiline(request.getInternalNotes()));
        lead.setName(clean(request.getName()));
        lead.setType(request.getType());
        lead.setDescription(description);
        lead.setTimeline(request.getTimeline());
        lead.setBudget(request.getBudget());
        lead.setCountry(country);
        lead.setBudgetCurrency(currency.toBudgetCurrency());
        lead.setCurrentWebsiteUrl(clean(request.getCurrentWebsiteUrl()));
        lead.setStyleDescription(multiline(request.getStyleDescription()));
        lead.setStyleReferenceUrl(clean(request.getStyleReferenceUrl()));
        lead.setExpectedUsers(clean(request.getExpectedUsers()));
        lead.setContractType(contractType);
        lead.setNda(Boolean.TRUE.equals(request.getNda()));
        lead.setFeatures(ProjectSpecs.normalizeFeatures(featuresWithoutNul(request.getFeatures())));
        lead.setFeatureSpecs(specs.featureSpecs() == null ? new ArrayList<>() : specs.featureSpecs());
        lead.setNonFunctional(specs.nonFunctional() == null ? new ArrayList<>() : specs.nonFunctional());
        lead.setEntity(entityOf(request, address));
        // merge over an empty object: blank links become null
        lead.setLinks(request.getLinks() == null ? null : new ProjectLinks().merge(linksWithoutNul(request.getLinks())));
    }

    /**
     * Requires the data a customer must be able to see before the lead is shared (US-103/US-104).
     *
     * @param lead                 the lead
     * @param contactEmailRequired true when the link is about to be emailed
     * @throws FieldValidationException {@code PROJECT_LEAD_INCOMPLETE} with every missing field
     */
    public static void requireShareable(ProjectLead lead, boolean contactEmailRequired) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (isBlank(lead.getName())) {
            errors.put(NAME, ValidationRules.REQUIRED);
        }
        if (lead.getType() == null) {
            errors.put(TYPE, ValidationRules.REQUIRED);
        }
        if (isBlank(lead.getDescription())) {
            errors.put(DESCRIPTION, ValidationRules.REQUIRED);
        }
        if (contactEmailRequired && isBlank(lead.getContactEmail())) {
            errors.put(CONTACT_EMAIL, ValidationRules.REQUIRED);
        }
        if (!errors.isEmpty()) {
            throw new FieldValidationException(ErrorCode.PROJECT_LEAD_INCOMPLETE, errors);
        }
    }

    /**
     * Normalises a single-line value: NUL characters (not storable in Postgres) removed, trimmed, blank -> null.
     *
     * @param raw the raw value; may be null
     * @return the value to store
     */
    public static String clean(String raw) {
        return ProjectEntityFields.blankToNull(withoutNul(raw));
    }

    /**
     * Normalises a multi-line text: NUL characters removed, blank -> null, otherwise kept as sent.
     *
     * @param raw the raw value; may be null
     * @return the value to store
     */
    public static String multiline(String raw) {
        String text = withoutNul(raw);
        return isBlank(text) ? null : text;
    }

    private static List<String> featuresWithoutNul(List<String> features) {
        return features == null ? null : features.stream().map(ProjectLeadFields::withoutNul).toList();
    }

    /** Null list and null entries are kept, so {@link ProjectSpecs} still reports them. */
    private static List<FeatureSpec> featureSpecsWithoutNul(List<FeatureSpec> specs) {
        return specs == null ? null : specs.stream()
                .map(spec -> spec == null ? null : new FeatureSpec(withoutNul(spec.getName()),
                        withoutNul(spec.getDescription()), withoutNul(spec.getAcceptance())))
                .toList();
    }

    private static List<NonFunctionalRequirement> nonFunctionalWithoutNul(List<NonFunctionalRequirement> items) {
        return items == null ? null : items.stream()
                .map(item -> item == null ? null : new NonFunctionalRequirement(withoutNul(item.getItem()),
                        withoutNul(item.getRequirement()), withoutNul(item.getTestMethod())))
                .toList();
    }

    private static ProjectLinks linksWithoutNul(ProjectLinks links) {
        return ProjectLinks.builder()
                .designLink(withoutNul(links.getDesignLink()))
                .documentsLink(withoutNul(links.getDocumentsLink()))
                .repoLink(withoutNul(links.getRepoLink()))
                .meetingLink(withoutNul(links.getMeetingLink()))
                .boardLink(withoutNul(links.getBoardLink()))
                .build();
    }

    private static ProjectEntityInfo entityOf(ProjectLeadRequest request, String address) {
        EntityType type = request.getEntityType();
        ProjectEntityInfo entity = ProjectEntityInfo.builder()
                .type(type)
                .name(clean(request.getEntityName()))
                .phone(clean(request.getEntityPhone()))
                .email(clean(request.getEntityEmail()))
                .address(address)
                .taxId(clean(request.getEntityTaxId()))
                .timezone(clean(request.getEntityTimezone()))
                .userPosition(ProjectEntityFields.positionForType(type, clean(request.getEntityUserPosition())))
                .build();
        return entity.isEmpty() ? null : entity;
    }

    private static ProjectCurrency parseCurrency(String raw, CustomerCountry country, Map<String, String> errors) {
        try {
            return ProjectMoney.parseCreateCurrency(raw).orElse(country.defaultCurrency());
        } catch (AppException e) {
            errors.put(BUDGET_CURRENCY, CURRENCY_INVALID);
            return null;
        }
    }

    private static ProjectContractType parseContractType(String raw, Map<String, String> errors) {
        if (isBlank(raw)) {
            return null;
        }
        for (ProjectContractType type : ProjectContractType.values()) {
            if (type.isAvailable() && type.name().equals(raw)) {
                return type;
            }
        }
        errors.put(CONTRACT_TYPE, CONTRACT_TYPE_INVALID);
        return null;
    }

    private static String withoutNul(String raw) {
        return raw == null ? null : raw.replace("\u0000", "");
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
