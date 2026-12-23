package com.orivo.OS.service;

import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;

/**
 * Rules of the cooperation model (contract type) of a project (US-137, SD-epic-17 §2). Pure, no dependencies.
 *
 * @author Claude Code
 */
public final class ContractModelRules {

    private ContractModelRules() {
    }

    /**
     * Rejects a type that cannot be chosen yet.
     *
     * @param requested the request value; null = not sent and accepted
     * @throws AppException {@code INVALID_CONTRACT_TYPE} for a type that is not available
     */
    public static void requireAvailable(ProjectContractType requested) {
        if (requested != null && !requested.isAvailable()) {
            throw new AppException(ErrorCode.INVALID_CONTRACT_TYPE);
        }
    }

    /**
     * Requires a project with a total price, before a fixed-price action (price, balance invoice).
     *
     * @param project the project
     * @throws AppException {@code WRONG_CONTRACT_MODEL} for a continuous project
     */
    public static void requireFixedPrice(Project project) {
        if (project.isContinuous()) {
            throw new AppException(ErrorCode.WRONG_CONTRACT_MODEL);
        }
    }

    /**
     * Requires a project billed per story point, before a continuous action (point rate, period invoice).
     *
     * @param project the project
     * @throws AppException {@code WRONG_CONTRACT_MODEL} for any other project
     */
    public static void requireContinuous(Project project) {
        if (!project.isContinuous()) {
            throw new AppException(ErrorCode.WRONG_CONTRACT_MODEL);
        }
    }

    /**
     * Allows a different type only while the requirements are analysed: later a price or rate may have been sent, and
     * the contract number depends on the type. Sending the stored type back always passes (null = Fixed Price).
     *
     * @param project   the locked project
     * @param requested the request value; null = keep
     * @throws AppException {@code CONTRACT_TYPE_NOT_CHANGEABLE} when the type would change at a later step
     */
    public static void requireChangeable(Project project, ProjectContractType requested) {
        if (requested == null || requested == ProjectContractType.orDefault(project.getContractType())) {
            return;
        }
        if (project.getStep() != ProjectStep.REQUIREMENT_ANALYSIS) {
            throw new AppException(ErrorCode.CONTRACT_TYPE_NOT_CHANGEABLE);
        }
    }
}
