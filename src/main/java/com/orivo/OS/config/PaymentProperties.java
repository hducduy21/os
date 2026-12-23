package com.orivo.OS.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;

/**
 * Binding for {@code app.payment.*} (US-131, SD-epic-15 §2). Startup fails when a value is missing, not a number or out
 * of range.
 *
 * @param usdVndRate VND per 1 USD, the only source of the rate; at most 4 decimals, as stored with a payment
 * @param defaultPointRateUsd suggested USD rate per story point of a continuous project (US-137); admins may send another
 * @param payos      amount limits of one PayOS payment
 * @author Claude Code
 */
@Validated
@ConfigurationProperties(prefix = "app.payment")
public record PaymentProperties(
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 8, fraction = 4) BigDecimal usdVndRate,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 6, fraction = 2) BigDecimal defaultPointRateUsd,
        @NotNull @Valid Payos payos) {

    /**
     * Allowed amount of one PayOS payment in whole VND, both ends included. PayOS documents no limits for payment links.
     *
     * @param minAmount smallest amount, at least 1
     * @param maxAmount largest amount
     */
    public record Payos(@NotNull @Min(1) Long minAmount, @NotNull @Min(1) Long maxAmount) {

        /**
         * Startup check of the two limits together.
         *
         * @return whether the minimum does not exceed the maximum
         */
        @AssertTrue(message = "min-amount must not exceed max-amount")
        public boolean isRangeValid() {
            return minAmount == null || maxAmount == null || minAmount <= maxAmount;
        }

        /**
         * Tells whether PayOS may be asked for this amount.
         *
         * @param amount the VND amount, not null
         * @return true when it is within the limits
         */
        public boolean allows(BigDecimal amount) {
            return amount.compareTo(BigDecimal.valueOf(minAmount)) >= 0
                    && amount.compareTo(BigDecimal.valueOf(maxAmount)) <= 0;
        }
    }
}
