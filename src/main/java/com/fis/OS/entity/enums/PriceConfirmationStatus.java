package com.fis.OS.entity.enums;

/**
 * Customer confirmation state of the price estimated by the admin for a project.
 *
 * @author Claude Code
 */
public enum PriceConfirmationStatus {
    /** Admin has not finished the estimate yet (default). */
    ESTIMATING,
    /** Admin set (or revised) the estimate; waiting for the customer to confirm it. */
    WAITING_CONFIRMATION,
    /** Customer accepted the estimate; the deposit invoice has been issued. */
    CONFIRMED,
    /** Customer asked the admin to re-estimate the price. */
    RE_ESTIMATE
}
