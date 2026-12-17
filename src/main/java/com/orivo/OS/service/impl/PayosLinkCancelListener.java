package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.InvoiceMarkedPaidEvent;
import com.orivo.OS.service.PayosLinkCanceller;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Cancels the still-open PayOS payment link of an invoice an admin marked as paid, after that confirmation commits
 * (US-68, SD-epic-6 §7.2). Best effort: a failure is logged as WARN and never rethrown; the invoice link fields are
 * kept so a late webhook can still be matched.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PayosLinkCancelListener {

    /** Reason sent to PayOS when an invoice was paid outside the app. */
    static final String CANCEL_REASON = "Paid outside the app";

    private final PayosLinkCanceller payosLinkCanceller;

    /**
     * Cancels the PayOS link of the event's order code; never throws.
     *
     * @param event the mark-as-paid event
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onInvoiceMarkedPaid(InvoiceMarkedPaidEvent event) {
        log.info("onInvoiceMarkedPaid - start: invoice={}", event.invoiceId());
        try {
            boolean cancelled = payosLinkCanceller.cancel(event.payosOrderCode(), CANCEL_REASON);
            if (!cancelled) {
                log.warn("onInvoiceMarkedPaid - PayOS link not cancelled for invoice={} orderCode={}",
                        event.invoiceId(), event.payosOrderCode());
            }
        } catch (RuntimeException e) {
            log.warn("onInvoiceMarkedPaid - PayOS link cancel failed for invoice={} orderCode={}: {}",
                    event.invoiceId(), event.payosOrderCode(), e.toString());
        }
        log.info("onInvoiceMarkedPaid - end: invoice={}", event.invoiceId());
    }
}
