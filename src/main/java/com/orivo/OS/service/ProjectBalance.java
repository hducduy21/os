package com.orivo.OS.service;

import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.enums.InvoiceKind;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Final balance of a project (US-122, SD-epic-13 §3.3): price minus the project's own deposit invoice(s).
 *
 * @param amount the balance (scale 2, may be 0 or negative); null when the project has no price
 * @param issued whether the project's FINAL_BALANCE invoice exists
 * @author Claude Code
 */
public record ProjectBalance(BigDecimal amount, boolean issued) {

    /**
     * Computes the balance. Change Request invoices in the list are ignored.
     *
     * @param price    the project price; may be null
     * @param invoices the project's invoices
     * @return the balance
     */
    public static ProjectBalance of(BigDecimal price, List<Invoice> invoices) {
        BigDecimal deposit = BigDecimal.ZERO;
        boolean issued = false;
        for (Invoice invoice : invoices) {
            if (NotificationEvents.isChangeRequestInvoice(invoice)) {
                continue;
            }
            if (invoice.getKind() == InvoiceKind.FINAL_BALANCE) {
                issued = true;
            } else if (invoice.getKind() == InvoiceKind.DEPOSIT && invoice.getAmount() != null) {
                deposit = deposit.add(invoice.getAmount());
            }
        }
        BigDecimal amount = price == null ? null : price.subtract(deposit).setScale(2, RoundingMode.HALF_UP);
        return new ProjectBalance(amount, issued);
    }

    /**
     * Whether there is something to bill, issued or not.
     *
     * @return true when the amount is known and greater than 0
     */
    public boolean isDue() {
        return amount != null && amount.signum() > 0;
    }
}
