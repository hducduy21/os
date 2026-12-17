package com.orivo.OS.service;

/**
 * Invoice terms shared by the project deposit (US-19) and the Change Request deposit (US-30, SD-epic-4 §8).
 *
 * @author Claude Code
 */
public final class InvoiceTerms {

    /** Days until a deposit invoice is due; matches the contract template (decision 2026-12-13: 15 days). */
    public static final int DEPOSIT_DUE_DAYS = 15;

    private InvoiceTerms() {
    }
}
