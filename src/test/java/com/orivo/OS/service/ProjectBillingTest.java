package com.orivo.OS.service;

import com.orivo.OS.dto.response.ProjectBillingResponse;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.InvoiceStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ProjectBilling} (US-140).
 *
 * @author Claude Code
 */
class ProjectBillingTest {

    private static Invoice invoice(InvoiceKind kind, InvoiceStatus status, Integer points, String amount) {
        return Invoice.builder().kind(kind).status(status).storyPoints(points).amount(new BigDecimal(amount)).build();
    }

    @Test
    void of_noInvoices_isAllZero() {
        ProjectBillingResponse billing = ProjectBilling.of(List.of());

        assertThat(billing.invoiceCount()).isZero();
        assertThat(billing.pointsBilled()).isZero();
        assertThat(billing.billedAmount()).isEqualByComparingTo("0");
        assertThat(billing.paidAmount()).isEqualByComparingTo("0");
        assertThat(billing.outstandingAmount()).isEqualByComparingTo("0");
    }

    @Test
    void of_sumsPeriodInvoicesExceptCancelled() {
        ProjectBillingResponse billing = ProjectBilling.of(List.of(
                invoice(InvoiceKind.PERIOD, InvoiceStatus.PAID, 3, "6.00"),
                invoice(InvoiceKind.PERIOD, InvoiceStatus.PENDING, 5, "10.00"),
                invoice(InvoiceKind.PERIOD, InvoiceStatus.AWAITING_CONFIRMATION, null, "4.00"),
                invoice(InvoiceKind.PERIOD, InvoiceStatus.CANCELLED, 100, "200.00"),
                invoice(InvoiceKind.DEPOSIT, InvoiceStatus.PAID, null, "99.00")));

        assertThat(billing.invoiceCount()).isEqualTo(3);
        assertThat(billing.pointsBilled()).isEqualTo(8);
        assertThat(billing.billedAmount()).isEqualByComparingTo("20");
        assertThat(billing.paidAmount()).isEqualByComparingTo("6");
        assertThat(billing.outstandingAmount()).isEqualByComparingTo("14");
    }
}
