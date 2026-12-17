package com.orivo.OS.service;

import org.springframework.mail.MailSendException;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Log- and DB-safe description of a mail failure (SD-epic-5 §5.3 {@code last_error}): the simple class names of the
 * cause chain and the SMTP reply code when one is present. Exception messages are never used (they may contain
 * addresses, server replies with content or credentials). Pure static, no Spring.
 *
 * @author Claude Code
 */
public final class MailErrors {

    private static final int MAX_DEPTH = 8;

    private MailErrors() {
    }

    /**
     * Describes a failure, e.g. {@code MailSendException < SMTPSendFailedException smtp=550}.
     *
     * @param error the failure; null gives {@code Unknown}
     * @return the description, at most 500 code points
     */
    public static String describe(Throwable error) {
        if (error == null) {
            return "Unknown";
        }
        List<String> names = new ArrayList<>();
        Integer smtpCode = null;
        Map<Throwable, Boolean> seen = new IdentityHashMap<>();
        Throwable current = error;
        while (current != null && names.size() < MAX_DEPTH && seen.put(current, Boolean.TRUE) == null) {
            names.add(current.getClass().getSimpleName());
            if (smtpCode == null) {
                smtpCode = returnCodeOf(current);
            }
            current = next(current);
        }
        String text = String.join(" < ", names) + (smtpCode == null ? "" : " smtp=" + smtpCode);
        return NotificationFormat.truncate(text, 500);
    }

    /**
     * Next throwable of the chain; a {@link MailSendException} without a cause keeps the per-message failures in
     * {@link MailSendException#getMessageExceptions()} instead.
     */
    private static Throwable next(Throwable error) {
        if (error.getCause() == null && error instanceof MailSendException send
                && send.getMessageExceptions().length > 0) {
            return send.getMessageExceptions()[0];
        }
        return error.getCause();
    }

    /**
     * Reads {@code getReturnCode()} of SMTP exceptions without depending on the mail implementation classes.
     */
    private static Integer returnCodeOf(Throwable error) {
        try {
            Method method = error.getClass().getMethod("getReturnCode");
            Object value = method.invoke(error);
            if (value instanceof Integer code && code > 0) {
                return code;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            // not an SMTP exception
        }
        return null;
    }
}
