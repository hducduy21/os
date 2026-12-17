package com.orivo.OS.entity.enums;

import java.util.EnumSet;
import java.util.Set;

/**
 * Detailed step of a project within its {@link ProjectStage} (SD-epic-3-contract-signing §3).
 * Each step belongs to one stage and declares the steps it may move to; the transition table
 * is the single source of truth used by {@code ProjectStateMachine}.
 * Steps for BUILD / HANDOVER are not defined yet (step is null there, except
 * {@link #CONFIRM_CONTRACT_SIGNED} which is kept after the Orivo signature moves the project to BUILD).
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
    /** Contract generated; waiting for the customer's signature. */
    CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN(ProjectStage.CONFIRM),
    /**
     * Customer signed; the admin verifies the customer outside the system, records it with "Verify identity"
     * ({@code identity_verified_at}) and then signs as Orivo (US-22/US-23, SD-epic-3 §22.6). Next:
     * {@link #CONFIRM_CONTRACT_SIGNED}.
     */
    CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION(ProjectStage.CONFIRM),
    /**
     * Deprecated, unreachable (2026-12-15, SD-epic-3 §22.1): no transition leads here any more since Orivo signs
     * directly from {@link #CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION}. Kept so the enum, stored values and the
     * API contract stay stable; no rows are expected.
     */
    CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN(ProjectStage.CONFIRM),
    /** Both parties signed; the project moves to stage BUILD keeping this step. */
    CONFIRM_CONTRACT_SIGNED(ProjectStage.CONFIRM);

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
            case CONFIRM_CONTRACT_GENERATING -> EnumSet.of(CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
            case CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN -> EnumSet.of(CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);
            case CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION -> EnumSet.of(CONFIRM_CONTRACT_SIGNED);
            case CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN -> EnumSet.of(CONFIRM_CONTRACT_SIGNED);
            case CONFIRM_CONTRACT_SIGNED -> EnumSet.noneOf(ProjectStep.class);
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
     * Tells whether the price is locked at this step (confirmed or any contract step).
     *
     * @return true from {@link #CONFIRM_PRICE_CONFIRMED} onwards
     */
    public boolean isPriceLocked() {
        return this == CONFIRM_PRICE_CONFIRMED || name().startsWith("CONFIRM_CONTRACT_");
    }

    /**
     * Tells whether the contract data of a project (price, development days, entity, name, type, description,
     * current website, style description, expected users, NDA, features, feature specs, non-functional list)
     * is frozen at this step (US-40, SD-epic-3 §3): {@link #CONFIRM_PRICE_CONFIRMED} and every
     * {@code CONFIRM_CONTRACT_*} step.
     *
     * @return true from {@link #CONFIRM_PRICE_CONFIRMED} onwards
     */
    public boolean locksContractData() {
        return this == CONFIRM_PRICE_CONFIRMED || name().startsWith("CONFIRM_CONTRACT_");
    }
}
