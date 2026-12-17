package com.orivo.OS.service;

/**
 * Invoice terms shared by the project deposit (US-19), the Change Request deposit (US-30, SD-epic-4 §8) and the
 * Change Request balance (US-65, SD-epic-4 §15).
 *
 * @author Claude Code
 */
public final class InvoiceTerms {

    /** Days until a deposit invoice is due; matches the contract template (decision 2026-12-13: 15 days). */
    public static final int DEPOSIT_DUE_DAYS = 15;

    /** Days until a Change Request balance invoice is due after completion (US-65, SD-epic-4 §15.8 Q7). */
    public static final int BALANCE_DUE_DAYS = 15;

    private InvoiceTerms() {
    }
}
