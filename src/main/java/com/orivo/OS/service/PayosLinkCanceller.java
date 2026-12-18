package com.orivo.OS.service;

/**
 * Cancels a PayOS payment link (US-68, SD-epic-6 §7.2). Best effort: implementations never throw.
 *
 * @author Claude Code
 */
public interface PayosLinkCanceller {

    /**
     * Cancels the PayOS payment link of the given order code.
     *
     * @param orderCode the PayOS order code
     * @param reason    the cancellation reason sent to PayOS
     * @return true when PayOS accepted the cancellation, false when the call failed (logged as WARN)
     */
    boolean cancel(Long orderCode, String reason);
}
