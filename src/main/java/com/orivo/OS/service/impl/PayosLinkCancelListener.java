package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.InvoiceMarkedPaidEvent;
import com.orivo.OS.dto.event.PayosLinkClosedEvent;
import com.orivo.OS.service.PayosLinkCanceller;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.UUID;

/**
 * Cancels PayOS payment links that must no longer be paid, after the change commits: the invoice was marked as paid by
 * an admin (US-68, SD-epic-6 §7.2), was cancelled with its project, or got a new link (US-125). Best effort: a failure is logged as WARN and never rethrown; the invoice link fields are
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
        cancelLink(event.invoiceId(), event.payosOrderCode(), CANCEL_REASON);
        log.info("onInvoiceMarkedPaid - end: invoice={}", event.invoiceId());
    }

    /**
     * Cancels the PayOS link of a cancelled invoice, or a link replaced by a new one (US-125); never throws.
     *
     * @param event the closed link
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPayosLinkClosed(PayosLinkClosedEvent event) {
        log.info("onPayosLinkClosed - start: invoice={}", event.invoiceId());
        cancelLink(event.invoiceId(), event.payosOrderCode(), event.reason());
        log.info("onPayosLinkClosed - end: invoice={}", event.invoiceId());
    }

    private void cancelLink(UUID invoiceId, Long orderCode, String reason) {
        try {
            if (!payosLinkCanceller.cancel(orderCode, reason)) {
                log.warn("cancelLink - PayOS link not cancelled for invoice={} orderCode={}", invoiceId, orderCode);
            }
        } catch (RuntimeException e) {
            log.warn("cancelLink - PayOS link cancel failed for invoice={} orderCode={}: {}", invoiceId, orderCode,
                    e.toString());
        }
    }
}
