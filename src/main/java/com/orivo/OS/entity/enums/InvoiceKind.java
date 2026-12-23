package com.orivo.OS.entity.enums;

/**
 * What an invoice bills: the initial deposit, the remaining balance, or the story points of one period of a continuous
 * project (US-140).
 *
 * @author Claude Code
 */
public enum InvoiceKind {
    DEPOSIT,
    FINAL_BALANCE,
    PERIOD
}
