package com.orivo.OS.service;

import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.enums.InvoiceKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ProjectBalance} (US-122).
 *
 * @author Claude Code
 */
class ProjectBalanceTest {

    @Test
    void of_subtractsTheDepositInvoices() {
        ProjectBalance balance = ProjectBalance.of(new BigDecimal("3000"),
                List.of(invoice(InvoiceKind.DEPOSIT, "900")));

        assertThat(balance.amount()).isEqualTo(new BigDecimal("2100.00"));
        assertThat(balance.issued()).isFalse();
        assertThat(balance.isDue()).isTrue();
    }

    @Test
    void of_noDepositInvoice_isTheFullPrice() {
        assertThat(ProjectBalance.of(new BigDecimal("3000"), List.of()).amount()).isEqualByComparingTo("3000");
    }

    @Test
    void of_depositWithoutAmount_isIgnored() {
        assertThat(ProjectBalance.of(new BigDecimal("3000"), List.of(invoice(InvoiceKind.DEPOSIT, null))).amount())
                .isEqualByComparingTo("3000");
    }

    @Test
    void of_finalBalanceInvoice_marksIssuedWithoutReducingTheAmount() {
        ProjectBalance balance = ProjectBalance.of(new BigDecimal("3000"), List.of(
                invoice(InvoiceKind.DEPOSIT, "900"), invoice(InvoiceKind.FINAL_BALANCE, "2100")));

        assertThat(balance.issued()).isTrue();
        assertThat(balance.amount()).isEqualByComparingTo("2100");
    }

    @Test
    void of_changeRequestInvoices_areIgnored() {
        Invoice crDeposit = invoice(InvoiceKind.DEPOSIT, "500");
        crDeposit.setChangeRequest(new ChangeRequest());
        Invoice crBalance = invoice(InvoiceKind.FINAL_BALANCE, "500");
        crBalance.setChangeRequest(new ChangeRequest());

        ProjectBalance balance = ProjectBalance.of(new BigDecimal("3000"), List.of(crDeposit, crBalance));

        assertThat(balance.amount()).isEqualByComparingTo("3000");
        assertThat(balance.issued()).isFalse();
    }

    @Test
    void of_noPrice_hasNoAmountAndNothingDue() {
        ProjectBalance balance = ProjectBalance.of(null, List.of(invoice(InvoiceKind.DEPOSIT, "900")));

        assertThat(balance.amount()).isNull();
        assertThat(balance.isDue()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"899.99, false", "900, false", "900.01, true"})
    void isDue_onlyWhenPositive(BigDecimal price, boolean due) {
        assertThat(ProjectBalance.of(price, List.of(invoice(InvoiceKind.DEPOSIT, "900"))).isDue()).isEqualTo(due);
    }

    private static Invoice invoice(InvoiceKind kind, String amount) {
        return Invoice.builder().kind(kind).amount(amount == null ? null : new BigDecimal(amount)).build();
    }
}
