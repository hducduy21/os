package com.orivo.OS.service;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Rate per story point of continuous projects (US-137, SD-epic-17 §2).
 *
 * @author Claude Code
 */
public interface PointRateService {

    /**
     * Sets or revises the rate; the project then waits for the customer's confirmation. Allowed at the same steps as a
     * price. Sending the same rate again while waiting notifies nobody.
     *
     * @param projectId the project ID
     * @param adminId   the acting admin
     * @param rate      the raw rate in the project currency
     * @throws com.orivo.OS.exception.AppException {@code WRONG_CONTRACT_MODEL} on a Fixed Price project, the price codes
     *         of {@link PointRates#validate}, {@code PRICE_ALREADY_CONFIRMED}, {@code INVALID_STEP}, or a status error
     */
    void propose(UUID projectId, UUID adminId, BigDecimal rate);
}
