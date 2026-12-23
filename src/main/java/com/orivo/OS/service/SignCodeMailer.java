package com.orivo.OS.service;

import com.orivo.OS.config.MailDeliveryGate;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Emails a signing code immediately (US-119, SD-epic-3 §24.4). Not through the outbox: that table would keep the code in
 * plain text, and its worker and retry delays are too slow for a 10-minute code. Notification toggles do not apply.
 * Sending may take tens of seconds, so it must never run inside a transaction.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SignCodeMailer {

    private final MailDeliveryGate mailDeliveryGate;
    private final ObjectProvider<EmailMessageSender> senderProvider;
    private final SignCodeEmailRenderer renderer;

    /**
     * Checks that emails can be sent at all.
     *
     * @throws AppException {@code MAIL_NOT_AVAILABLE} (409)
     */
    public void requireAvailable() {
        if (!mailDeliveryGate.isEnabled()) {
            log.warn("requireAvailable - mail is disabled");
            throw new AppException(ErrorCode.MAIL_NOT_AVAILABLE);
        }
    }

    /**
     * Sends the code to the account email.
     *
     * @param issued the stored code
     * @return whether the SMTP server accepted the message
     */
    public boolean send(IssuedSignCode issued) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("a signing code must not be sent inside a transaction");
        }
        log.info("send - start: otp={}", issued.otpId());
        try {
            senderProvider.getObject().send(issued.email(), renderer.render(issued));
        } catch (RuntimeException e) {
            // class names and reply code only: messages may contain the address
            log.error("send - failed: otp={} error={}", issued.otpId(), MailErrors.describe(e));
            return false;
        }
        log.info("send - end: otp={}", issued.otpId());
        return true;
    }
}
