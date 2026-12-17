package com.orivo.OS.service;

import com.orivo.OS.entity.enums.BudgetCurrency;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link CurrencyTotals} (US-32).
 *
 * @author Claude Code
 */
class CurrencyTotalsTest {

    private record Item(BudgetCurrency currency, BigDecimal amount) {
    }

    private static Item item(BudgetCurrency currency, String amount) {
        return new Item(currency, amount == null ? null : new BigDecimal(amount));
    }

    @Test
    void groupByCurrency_mixed_nullCountsAsVnd_inEnumOrder() {
        Item usd = item(BudgetCurrency.USD, "1");
        Item nullCurrency = item(null, "2");
        Item eur = item(BudgetCurrency.EUR, "3");
        Item vnd = item(BudgetCurrency.VND, "4");

        Map<BudgetCurrency, List<Item>> groups =
                CurrencyTotals.groupByCurrency(List.of(usd, nullCurrency, eur, vnd), Item::currency);

        assertThat(groups.keySet()).containsExactly(BudgetCurrency.VND, BudgetCurrency.USD, BudgetCurrency.EUR);
        assertThat(groups.get(BudgetCurrency.VND)).containsExactly(nullCurrency, vnd);
        assertThat(groups.get(BudgetCurrency.USD)).containsExactly(usd);
        assertThat(groups.get(BudgetCurrency.EUR)).containsExactly(eur);
    }

    @Test
    void groupByCurrency_empty_givesEmptyMap() {
        assertThat(CurrencyTotals.groupByCurrency(List.<Item>of(), Item::currency)).isEmpty();
    }

    @Test
    void sum_skipsNullAmounts() {
        List<Item> items = List.of(item(null, "10.50"), item(null, null), item(null, "0.25"));

        assertThat(CurrencyTotals.sum(items, Item::amount)).isEqualByComparingTo("10.75");
    }

    @Test
    void sum_appliesFilter() {
        List<Item> items = List.of(item(BudgetCurrency.USD, "5"), item(BudgetCurrency.VND, "7"));

        assertThat(CurrencyTotals.sum(items, i -> i.currency() == BudgetCurrency.USD, Item::amount))
                .isEqualByComparingTo("5");
    }

    @Test
    void sum_emptyOrOnlyNullOrNothingMatching_isZero() {
        assertThat(CurrencyTotals.sum(List.<Item>of(), Item::amount)).isEqualByComparingTo("0");
        assertThat(CurrencyTotals.sum(List.of(item(null, null)), Item::amount)).isEqualByComparingTo("0");
        assertThat(CurrencyTotals.sum(List.of(item(null, "1")), i -> false, Item::amount))
                .isEqualByComparingTo("0");
    }

    @Test
    void mapGroups_keepsKeysAndCurrencyOrder() {
        Map<BudgetCurrency, List<Item>> groups = CurrencyTotals.groupByCurrency(
                List.of(item(BudgetCurrency.USD, "1"), item(null, "2"), item(null, "3")), Item::currency);

        Map<BudgetCurrency, Integer> sizes = CurrencyTotals.mapGroups(groups, List::size);

        assertThat(sizes).containsExactly(
                Map.entry(BudgetCurrency.VND, 2), Map.entry(BudgetCurrency.USD, 1));
    }

    @Test
    void mapGroups_empty_givesEmptyMap() {
        assertThat(CurrencyTotals.mapGroups(Map.<BudgetCurrency, List<Item>>of(), List::size)).isEmpty();
    }
}
