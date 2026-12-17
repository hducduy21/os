package com.orivo.OS.service;

import com.orivo.OS.entity.enums.BudgetCurrency;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Sums amounts per currency (US-32, SD-epic-3 §8). Amounts of different currencies are never added
 * together; a null currency counts as VND ({@link ProjectMoney#orDefault}). Legacy currencies
 * (EUR/SGD/AUD) get their own key.
 *
 * @author Claude Code
 */
public final class CurrencyTotals {

    private CurrencyTotals() {
    }

    /**
     * Groups items by effective currency (null -> VND), in enum order (VND first). Only currencies that
     * occur are keys; an empty collection gives an empty map.
     *
     * @param items      the items; never null
     * @param currencyOf extracts the (nullable) currency of an item
     * @param <T>        item type
     * @return items grouped by effective currency, in enum order
     */
    public static <T> Map<BudgetCurrency, List<T>> groupByCurrency(
            Collection<T> items, Function<T, BudgetCurrency> currencyOf) {
        Map<BudgetCurrency, List<T>> groups = new EnumMap<>(BudgetCurrency.class);
        for (T item : items) {
            BudgetCurrency currency = ProjectMoney.orDefault(currencyOf.apply(item));
            groups.computeIfAbsent(currency, c -> new ArrayList<>()).add(item);
        }
        return groups;
    }

    /**
     * Sums the non-null amounts of the items that match {@code filter}.
     *
     * @param items    the items; never null
     * @param filter   which items to include
     * @param amountOf extracts the (nullable) amount of an item; nulls are skipped
     * @param <T>      item type
     * @return the sum, {@link BigDecimal#ZERO} when nothing matches
     */
    public static <T> BigDecimal sum(Collection<T> items, Predicate<T> filter, Function<T, BigDecimal> amountOf) {
        return items.stream()
                .filter(filter)
                .map(amountOf)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Sums the non-null amounts of all items.
     *
     * @param items    the items; never null
     * @param amountOf extracts the (nullable) amount of an item; nulls are skipped
     * @param <T>      item type
     * @return the sum, {@link BigDecimal#ZERO} for no items
     */
    public static <T> BigDecimal sum(Collection<T> items, Function<T, BigDecimal> amountOf) {
        return sum(items, item -> true, amountOf);
    }

    /**
     * Maps each currency group to a totals object, keeping the currency order.
     *
     * @param groups  items grouped by currency
     * @param totalOf builds the totals of one group
     * @param <T>     item type
     * @param <R>     totals type
     * @return totals per currency (same keys as {@code groups})
     */
    public static <T, R> Map<BudgetCurrency, R> mapGroups(
            Map<BudgetCurrency, List<T>> groups, Function<List<T>, R> totalOf) {
        Map<BudgetCurrency, R> result = new EnumMap<>(BudgetCurrency.class);
        groups.forEach((currency, group) -> result.put(currency, totalOf.apply(group)));
        return result;
    }
}
