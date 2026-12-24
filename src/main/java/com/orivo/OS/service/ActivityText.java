package com.orivo.OS.service;

import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.ProjectStage;

import java.math.BigDecimal;

/**
 * Formats the values inside activity feed texts (BUG-157). These texts are always stored in English, whatever the
 * customer's country, so their values are written in English too. Older rows keep the text they were stored with.
 *
 * @author Claude Code
 */
public final class ActivityText {

    private ActivityText() {
    }

    /**
     * Formats an amount with its currency code, e.g. {@code USD 2,000.00} or {@code VND 50,000,000}.
     *
     * @param amount   the amount; null gives an empty string
     * @param currency the project currency; null counts as VND
     * @return the English amount
     */
    public static String money(BigDecimal amount, BudgetCurrency currency) {
        return MoneyFormatter.formatWithCode(amount, currency, EmailLanguage.EN);
    }

    /**
     * Returns the English name of a stage, the same words as {@code notification.label.stage.*}.
     *
     * @param stage the stage, not null
     * @return the stage name, e.g. {@code Handover}
     */
    public static String stage(ProjectStage stage) {
        return switch (stage) {
            case REQUIREMENTS -> "Requirements";
            case CONFIRM -> "Confirmation";
            case BUILD -> "Build";
            case HANDOVER -> "Handover";
        };
    }
}
