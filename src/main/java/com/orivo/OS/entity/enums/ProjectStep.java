package com.orivo.OS.entity.enums;

import java.util.EnumSet;
import java.util.Set;

/**
 * Lifecycle step of a project or change request: the only stored lifecycle field (US-67, SD-epic-3 §23).
 * The {@link ProjectStage} is derived from the step's prefix ({@code REQUIREMENT_ANALYSIS} -> REQUIREMENTS,
 * {@code CONFIRM_*} -> CONFIRM, {@code BUILD}, {@code HANDOVER}). Each step declares the steps it may move to;
 * the transition table is the single source of truth used by {@code ProjectStateMachine}.
 *
 * @author Claude Code
 */
public enum ProjectStep {

    /** New project; the team is analysing the customer's requirements. */
    REQUIREMENT_ANALYSIS(ProjectStage.REQUIREMENTS),

    /** Admin is estimating the price. */
    CONFIRM_PRICE_ESTIMATING(ProjectStage.CONFIRM),
    /** Admin set (or revised) the price; waiting for the customer's decision. */
    CONFIRM_PRICE_WAITING_CONFIRMATION(ProjectStage.CONFIRM),
    /** Customer confirmed the price (deposit invoice issued); the price is locked from here on. */
    CONFIRM_PRICE_CONFIRMED(ProjectStage.CONFIRM),
    /** Customer asked the admin to re-estimate the price. */
    CONFIRM_PRICE_RE_ESTIMATE(ProjectStage.CONFIRM),

    /** The contract PDF is being generated (or generation failed and awaits the admin retry). */
    CONFIRM_CONTRACT_GENERATING(ProjectStage.CONFIRM),
    /**
     * Unsigned document. Contract: the owner submits the signer information, or signs once the identity is verified
     * ({@code identityVerifiedAt} tells the two cases apart, SD-epic-3 §24.1).
     */
    CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN(ProjectStage.CONFIRM),
    /**
     * An admin verifies the signer's identity before the customer may sign (US-116). Documents signed before US-116
     * may still be here with the customer's signature; Orivo signs those from this step once verified.
     */
    CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION(ProjectStage.CONFIRM),
    /** The customer signed; waiting for the Orivo signature (used again since US-116). */
    CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN(ProjectStage.CONFIRM),
    /**
     * Deprecated, unreachable (US-67, SD-epic-3 §23.1): the Orivo signature now moves straight to {@link #BUILD}.
     * Kept so stored notification/activity references and the API enum stay stable; no rows after migration 061.
     */
    CONFIRM_CONTRACT_SIGNED(ProjectStage.CONFIRM),

    /** Both parties signed the contract (or CR appendix); the product is being built. */
    BUILD(ProjectStage.BUILD),
    /** The product is being handed over; final step. */
    HANDOVER(ProjectStage.HANDOVER);

    private final ProjectStage stage;

    ProjectStep(ProjectStage stage) {
        this.stage = stage;
    }

    /**
     * Returns the stage this step belongs to.
     *
     * @return owning stage
     */
    public ProjectStage getStage() {
        return stage;
    }

    /**
     * Returns the steps this step may legally move to.
     *
     * @return allowed next steps (empty for terminal steps)
     */
    public Set<ProjectStep> nextSteps() {
        return switch (this) {
            case REQUIREMENT_ANALYSIS -> EnumSet.of(CONFIRM_PRICE_ESTIMATING);
            case CONFIRM_PRICE_ESTIMATING -> EnumSet.of(CONFIRM_PRICE_WAITING_CONFIRMATION);
            case CONFIRM_PRICE_WAITING_CONFIRMATION -> EnumSet.of(
                    CONFIRM_PRICE_WAITING_CONFIRMATION, CONFIRM_PRICE_CONFIRMED, CONFIRM_PRICE_RE_ESTIMATE);
            case CONFIRM_PRICE_RE_ESTIMATE -> EnumSet.of(CONFIRM_PRICE_WAITING_CONFIRMATION);
            case CONFIRM_PRICE_CONFIRMED -> EnumSet.of(CONFIRM_CONTRACT_GENERATING);
            // the table serves contracts, appendices and documents signed in the old order; services add the conditions
            case CONFIRM_CONTRACT_GENERATING -> EnumSet.of(
                    CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN, CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);
            case CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN -> EnumSet.of(
                    CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION, CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN);
            case CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION -> EnumSet.of(
                    CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION, CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN,
                    CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN, BUILD);
            case CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN -> EnumSet.of(BUILD);
            case CONFIRM_CONTRACT_SIGNED -> EnumSet.noneOf(ProjectStep.class);
            case BUILD -> EnumSet.of(HANDOVER);
            case HANDOVER -> EnumSet.noneOf(ProjectStep.class);
        };
    }

    /**
     * Tells whether this step may move to the given step.
     *
     * @param next the candidate next step
     * @return true if the transition is in the table
     */
    public boolean canTransitionTo(ProjectStep next) {
        return next != null && nextSteps().contains(next);
    }

    /**
     * Tells whether the price is locked at this step (confirmed, any contract step, BUILD or HANDOVER).
     *
     * @return true from {@link #CONFIRM_PRICE_CONFIRMED} onwards
     */
    public boolean isPriceLocked() {
        return isAtOrAfterPriceConfirmed();
    }

    /**
     * Tells whether the contract data of a project (price, development days, entity, name, type, description,
     * current website, style description, expected users, NDA, features, feature specs, non-functional list)
     * is frozen at this step (US-40, SD-epic-3 §3): {@link #CONFIRM_PRICE_CONFIRMED} and every
     * {@code CONFIRM_CONTRACT_*} step, plus {@link #BUILD} and {@link #HANDOVER} (US-67).
     *
     * @return true from {@link #CONFIRM_PRICE_CONFIRMED} onwards
     */
    public boolean locksContractData() {
        return isAtOrAfterPriceConfirmed();
    }

    /**
     * Tells whether the contract has been signed by both parties (step {@link #BUILD} or {@link #HANDOVER},
     * or the deprecated {@link #CONFIRM_CONTRACT_SIGNED}).
     *
     * @return true once signing is complete
     */
    public boolean isSigned() {
        return this == CONFIRM_CONTRACT_SIGNED || this == BUILD || this == HANDOVER;
    }

    private boolean isAtOrAfterPriceConfirmed() {
        return this == CONFIRM_PRICE_CONFIRMED || name().startsWith("CONFIRM_CONTRACT_")
                || this == BUILD || this == HANDOVER;
    }
}
