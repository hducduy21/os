package com.orivo.OS.service;

import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;

import java.net.ConnectException;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link MailErrors} and the log safety of {@link ClaimedEmail}.
 *
 * @author Claude Code
 */
class MailErrorsTest {

    /** Stands in for the SMTP exceptions of the mail implementation. */
    public static class SmtpLikeException extends RuntimeException {
        SmtpLikeException() {
            super("550 user@example.com rejected");
        }

        public int getReturnCode() {
            return 550;
        }
    }

    @Test
    void describe_classChainAndSmtpCode_neverMessages() {
        String text = MailErrors.describe(new MailSendException("secret c@example.com", new SmtpLikeException()));

        assertThat(text).isEqualTo("MailSendException < SmtpLikeException smtp=550");
    }

    @Test
    void describe_perMessageFailuresWithoutCause() {
        MailSendException error = new MailSendException(Map.of("m", new ConnectException("host:25")));

        assertThat(MailErrors.describe(error)).isEqualTo("MailSendException < ConnectException");
    }

    @Test
    void describe_nullAndCyclicCause() {
        assertThat(MailErrors.describe(null)).isEqualTo("Unknown");
        RuntimeException first = new RuntimeException();
        first.initCause(new IllegalStateException(first));

        assertThat(MailErrors.describe(first)).isEqualTo("RuntimeException < IllegalStateException");
    }

    @Test
    void claimedEmailToString_hasNoAddressOrContent() {
        ClaimedEmail email = new ClaimedEmail(UUID.randomUUID(), UUID.randomUUID(), "PAYMENT_RECEIVED", null, null,
                "c@example.com", "subj-secret", "text-secret", "html-secret", 1);

        assertThat(email.toString()).contains("PAYMENT_RECEIVED").doesNotContain("c@example.com", "secret");
    }
}
