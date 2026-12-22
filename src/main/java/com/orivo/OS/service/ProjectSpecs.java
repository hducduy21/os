package com.orivo.OS.service;

import com.orivo.OS.entity.FeatureSpec;
import com.orivo.OS.entity.NonFunctionalRequirement;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Validation and normalisation of a project's feature specifications and non-functional requirements
 * (US-34, SD-epic-3 §13). A sent list replaces the stored list as a whole, in the order sent.
 * <ul>
 *   <li>at most {@value #MAX_ENTRIES} entries per list;</li>
 *   <li>{@code name} / {@code item}: required, trimmed, non-blank, at most {@value #MAX_TITLE_LENGTH} characters;</li>
 *   <li>{@code description}, {@code acceptance}, {@code requirement}, {@code testMethod}: optional, stored
 *       unchanged (multi-line text kept as sent), at most {@value #MAX_TEXT_LENGTH} characters.</li>
 * </ul>
 * All problems of both lists are collected and reported at once as 400 {@link ErrorCode#INVALID_PROJECT_SPECS}
 * with field keys such as {@code featureSpecs}, {@code featureSpecs[2].name}, {@code nonFunctional[0].testMethod}.
 * Lengths are counted in UTF-16 code units ({@link String#length()}), like the browser.
 *
 * @author Claude Code
 */
public final class ProjectSpecs {

    /** Request field name of the feature specification list. */
    public static final String FEATURE_SPECS_FIELD = "featureSpecs";

    /** Request field name of the non-functional requirement list. */
    public static final String NON_FUNCTIONAL_FIELD = "nonFunctional";

    /** Maximum number of entries per list. */
    public static final int MAX_ENTRIES = 50;

    /** Maximum length of {@code name} / {@code item} after trimming. */
    public static final int MAX_TITLE_LENGTH = 255;

    /** Maximum length of each free-text field. */
    public static final int MAX_TEXT_LENGTH = 5000;

    private static final String REQUIRED = "must not be blank";
    private static final String NOT_NULL = "must not be null";

    private ProjectSpecs() {
    }

    /**
     * Result of {@link #normalize}: the lists to store; a null list means "not sent, keep the stored one".
     *
     * @param featureSpecs  normalised feature specifications, or null when not sent
     * @param nonFunctional normalised non-functional requirements, or null when not sent
     */
    public record Normalized(List<FeatureSpec> featureSpecs, List<NonFunctionalRequirement> nonFunctional) {
    }

    /**
     * Validates both lists and returns copies ready to store (titles trimmed, other text unchanged, order kept).
     *
     * @param featureSpecs  the feature specifications sent by the client; null = no change
     * @param nonFunctional the non-functional requirements sent by the client; null = no change
     * @return the normalised lists (null where not sent)
     * @throws FieldValidationException ({@code INVALID_PROJECT_SPECS}) with every invalid field when any rule fails
     */
    public static Normalized normalize(List<FeatureSpec> featureSpecs, List<NonFunctionalRequirement> nonFunctional) {
        Map<String, String> errors = new LinkedHashMap<>();
        List<FeatureSpec> specs = featureSpecs == null ? null : normalizeFeatureSpecs(featureSpecs, errors);
        List<NonFunctionalRequirement> nfrs = nonFunctional == null ? null : normalizeNonFunctional(nonFunctional, errors);
        if (!errors.isEmpty()) {
            throw new FieldValidationException(ErrorCode.INVALID_PROJECT_SPECS, errors);
        }
        return new Normalized(specs, nfrs);
    }

    /**
     * Trims each free-text feature and drops blank and duplicate entries, keeping the first-seen order.
     *
     * @param features the features sent by the client; null gives an empty list
     * @return a new list ready to store
     */
    public static List<String> normalizeFeatures(List<String> features) {
        if (features == null) {
            return new ArrayList<>();
        }
        return new ArrayList<>(features.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(feature -> !feature.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new)));
    }

    private static List<FeatureSpec> normalizeFeatureSpecs(List<FeatureSpec> input, Map<String, String> errors) {
        checkSize(FEATURE_SPECS_FIELD, input.size(), errors);
        List<FeatureSpec> result = new ArrayList<>(input.size());
        for (int i = 0; i < input.size(); i++) {
            String prefix = FEATURE_SPECS_FIELD + "[" + i + "]";
            FeatureSpec spec = input.get(i);
            if (spec == null) {
                errors.put(prefix, NOT_NULL);
                continue;
            }
            String name = checkTitle(prefix + ".name", spec.getName(), errors);
            checkText(prefix + ".description", spec.getDescription(), errors);
            checkText(prefix + ".acceptance", spec.getAcceptance(), errors);
            result.add(new FeatureSpec(name, spec.getDescription(), spec.getAcceptance()));
        }
        return result;
    }

    private static List<NonFunctionalRequirement> normalizeNonFunctional(List<NonFunctionalRequirement> input,
                                                                         Map<String, String> errors) {
        checkSize(NON_FUNCTIONAL_FIELD, input.size(), errors);
        List<NonFunctionalRequirement> result = new ArrayList<>(input.size());
        for (int i = 0; i < input.size(); i++) {
            String prefix = NON_FUNCTIONAL_FIELD + "[" + i + "]";
            NonFunctionalRequirement nfr = input.get(i);
            if (nfr == null) {
                errors.put(prefix, NOT_NULL);
                continue;
            }
            String item = checkTitle(prefix + ".item", nfr.getItem(), errors);
            checkText(prefix + ".requirement", nfr.getRequirement(), errors);
            checkText(prefix + ".testMethod", nfr.getTestMethod(), errors);
            result.add(new NonFunctionalRequirement(item, nfr.getRequirement(), nfr.getTestMethod()));
        }
        return result;
    }

    private static void checkSize(String field, int size, Map<String, String> errors) {
        if (size > MAX_ENTRIES) {
            errors.put(field, "must contain at most " + MAX_ENTRIES + " entries");
        }
    }

    /** Returns the trimmed title, recording an error when it is blank or too long. */
    private static String checkTitle(String field, String raw, Map<String, String> errors) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) {
            errors.put(field, REQUIRED);
        } else if (trimmed.length() > MAX_TITLE_LENGTH) {
            errors.put(field, "must be at most " + MAX_TITLE_LENGTH + " characters");
        }
        return trimmed;
    }

    private static void checkText(String field, String value, Map<String, String> errors) {
        if (value != null && value.length() > MAX_TEXT_LENGTH) {
            errors.put(field, "must be at most " + MAX_TEXT_LENGTH + " characters");
        }
    }
}
