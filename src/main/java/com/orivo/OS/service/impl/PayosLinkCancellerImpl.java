package com.orivo.OS.service.impl;

import com.orivo.OS.service.PayosLinkCanceller;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import vn.payos.PayOS;

/**
 * {@link PayosLinkCanceller} backed by the PayOS v2 SDK ({@code paymentRequests().cancel(Long, String)}).
 * Every failure is logged as WARN with the order code and swallowed.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PayosLinkCancellerImpl implements PayosLinkCanceller {

    private final PayOS payOsClient;

    /**
     * Cancels the PayOS payment link of the given order code; never throws.
     *
     * @param orderCode the PayOS order code
     * @param reason    the cancellation reason sent to PayOS
     * @return true when PayOS accepted the cancellation
     */
    @Override
    public boolean cancel(Long orderCode, String reason) {
        log.info("cancel - start: orderCode={}", orderCode);
        if (orderCode == null) {
            log.info("cancel - end: no order code");
            return false;
        }
        try {
            payOsClient.paymentRequests().cancel(orderCode, reason);
        } catch (RuntimeException e) {
            log.warn("cancel - end: PayOS link cancel failed for orderCode={}: {}", orderCode, e.toString());
            return false;
        }
        log.info("cancel - end: orderCode={}", orderCode);
        return true;
    }
}
