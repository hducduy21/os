package com.orivo.OS.entity.enums;

/**
 * Commercial arrangement (cooperation model) of a project. The type answers what the model allows, so services never
 * compare names (SD-epic-17 §1). A null type of a stored project counts as {@link #FIXED_PRICE}, see
 * {@link #orDefault(ProjectContractType)}.
 *
 * @author Claude Code
 */
public enum ProjectContractType {
    /** Single agreed price for the full scope. */
    FIXED_PRICE,
    /** Pay per hour/day worked (coming soon). */
    TIME_MATERIAL,
    /** Fixed monthly retainer (coming soon). */
    RETAINER,
    /** Continuous development billed per delivered story point (US-137). */
    CONTINUOUS;

    /**
     * Returns the effective type.
     *
     * @param type the stored or requested type; may be null
     * @return {@link #FIXED_PRICE} for null, otherwise the type itself
     */
    public static ProjectContractType orDefault(ProjectContractType type) {
        return type == null ? FIXED_PRICE : type;
    }

    /**
     * Tells whether projects of this type can be created.
     *
     * @return false for the announced types that are not built yet
     */
    public boolean isAvailable() {
        return this == FIXED_PRICE || this == CONTINUOUS;
    }

    /**
     * Tells whether the project is billed per story point: a rate instead of a price, no deposit and no balance.
     *
     * @return true for {@link #CONTINUOUS}
     */
    public boolean isContinuous() {
        return this == CONTINUOUS;
    }

    /**
     * Tells whether the project ends with the HANDOVER step.
     *
     * @return false when BUILD lasts until the project is completed or cancelled
     */
    public boolean hasHandover() {
        return !isContinuous();
    }

    /**
     * Tells whether changes go through Change Requests.
     *
     * @return false when changes are handled in the backlog
     */
    public boolean allowsChangeRequests() {
        return !isContinuous();
    }
}
