package com.orivo.OS.service;

/**
 * Invoice terms shared by the project deposit (US-19), the project balance (US-122, SD-epic-13 §3.3), the Change
 * Request deposit (US-30, SD-epic-4 §8) and the Change Request balance (US-65, SD-epic-4 §15).
 *
 * @author Claude Code
 */
public final class InvoiceTerms {

    /** Days until a deposit invoice is due; matches the contract template (decision 2026-12-13: 15 days). */
    public static final int DEPOSIT_DUE_DAYS = 15;

    /** Days until a Change Request balance invoice is due after completion (US-65, SD-epic-4 §15.8 Q7). */
    public static final int BALANCE_DUE_DAYS = 15;

    /** Days until the project balance invoice is due; contract clause 4.1b (US-122, decision 2026-12-23). */
    public static final int PROJECT_BALANCE_DUE_DAYS = 3;

    private InvoiceTerms() {
    }
}
