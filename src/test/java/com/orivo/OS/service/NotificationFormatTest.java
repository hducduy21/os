package com.orivo.OS.service;

import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.EmailLanguage;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link NotificationFormat}.
 *
 * @author Claude Code
 */
class NotificationFormatTest {

    @Test
    void money_usesParamCurrencyThenProjectCurrencyThenVnd() {
        assertThat(NotificationFormat.money("2000", "USD", BudgetCurrency.VND, EmailLanguage.EN))
                .isEqualTo("2,000.00 USD");
        assertThat(NotificationFormat.money("2000", "USD", null, EmailLanguage.VI)).isEqualTo("2.000,00 USD");
        assertThat(NotificationFormat.money("2000", null, BudgetCurrency.EUR, EmailLanguage.EN))
                .isEqualTo("2,000.00 EUR");
        assertThat(NotificationFormat.money("2000", "XXX", null, EmailLanguage.VI)).isEqualTo("2.000 VND");
    }

    @Test
    void money_blankOrUnparsable() {
        assertThat(NotificationFormat.money(null, "USD", null, EmailLanguage.EN)).isEmpty();
        assertThat(NotificationFormat.money(" ", "USD", null, EmailLanguage.EN)).isEmpty();
        assertThat(NotificationFormat.money("abc", "USD", null, EmailLanguage.EN)).isEqualTo("abc");
    }

    @Test
    void date_perLanguage() {
        assertThat(NotificationFormat.date("2026-01-05", EmailLanguage.VI)).isEqualTo("05/01/2026");
        assertThat(NotificationFormat.date("2026-01-05", EmailLanguage.EN)).isEqualTo("5 Jan 2026");
        assertThat(NotificationFormat.date(null, EmailLanguage.EN)).isEmpty();
        assertThat(NotificationFormat.date("soon", EmailLanguage.EN)).isEqualTo("soon");
    }

    @Test
    void truncate_boundaryAndSurrogatePairs() {
        assertThat(NotificationFormat.truncate(null, 3)).isNull();
        assertThat(NotificationFormat.truncate("abc", 3)).isEqualTo("abc");
        assertThat(NotificationFormat.truncate("abcd", 3)).isEqualTo("ab…");
        assertThat(NotificationFormat.truncate("😀😀😀😀", 3)).isEqualTo("😀😀…");
    }
}
