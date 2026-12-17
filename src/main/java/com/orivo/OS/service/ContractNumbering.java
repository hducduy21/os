package com.orivo.OS.service;

import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;

/**
 * Contract number rules (SD-epic-3 §9.1): {@code {prefix}-{year}-{seq}} with the sequence padded to at
 * least 4 digits ({@code FP-2026-0001}; 10000 and above print all digits). Only Fixed Price contracts
 * exist today; a null project contract type counts as Fixed Price.
 *
 * @author Claude Code
 */
public final class ContractNumbering {

    /** Number prefix of Fixed Price contracts. */
    public static final String FIXED_PRICE_PREFIX = "FP";

    private ContractNumbering() {
    }

    /**
     * Resolves the contract type used for numbering.
     *
     * @param projectContractType the project's contract type, may be null
     * @return {@link ProjectContractType#FIXED_PRICE} for null or FIXED_PRICE
     * @throws AppException {@code INVALID_CONTRACT_TYPE} for any other type
     */
    public static ProjectContractType resolveType(ProjectContractType projectContractType) {
        if (projectContractType == null || projectContractType == ProjectContractType.FIXED_PRICE) {
            return ProjectContractType.FIXED_PRICE;
        }
        throw new AppException(ErrorCode.INVALID_CONTRACT_TYPE);
    }

    /**
     * Returns the number prefix of a contract type.
     *
     * @param contractType the resolved contract type
     * @return {@code FP} for Fixed Price
     * @throws AppException {@code INVALID_CONTRACT_TYPE} for unsupported types
     */
    public static String prefixOf(ProjectContractType contractType) {
        if (contractType == ProjectContractType.FIXED_PRICE) {
            return FIXED_PRICE_PREFIX;
        }
        throw new AppException(ErrorCode.INVALID_CONTRACT_TYPE);
    }

    /**
     * Formats a contract number.
     *
     * @param contractType the resolved contract type
     * @param year         the number year
     * @param seq          the sequence within (type, year), from 1
     * @return e.g. {@code FP-2026-0001}
     */
    public static String format(ProjectContractType contractType, int year, int seq) {
        return prefixOf(contractType) + "-" + year + "-" + String.format("%04d", seq);
    }
}
