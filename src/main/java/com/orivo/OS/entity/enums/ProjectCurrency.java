package com.orivo.OS.entity.enums;

/**
 * Currencies a project may be created with (US-32): VND (default) or USD. Stored as {@link BudgetCurrency}
 * in {@code projects.budget_currency}, which keeps the legacy values EUR/SGD/AUD so old rows still load.
 *
 * @author Claude Code
 */
public enum ProjectCurrency {
    VND, USD;

    /**
     * Returns the stored representation of this currency.
     *
     * @return the matching {@link BudgetCurrency}
     */
    public BudgetCurrency toBudgetCurrency() {
        return BudgetCurrency.valueOf(name());
    }
}
