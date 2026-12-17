package com.orivo.OS.config;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.turbo.TurboFilter;
import ch.qos.logback.core.spi.FilterReply;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.ILoggerFactory;
import org.slf4j.LoggerFactory;
import org.slf4j.Marker;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * BUG-047: Spring's {@code StompSubProtocolHandler} logs every SEND frame rejected by
 * {@link StompChannelInterceptor} at ERROR ({@code "Failed to send message to MessageChannel in session <id>:<code>"}),
 * although an expired token or a banned / disabled account is an expected client condition. The message is
 * hard-coded in Spring, so this logback {@link TurboFilter} drops that ERROR event when its text ends with one of
 * the expected rejection codes and logs the same text at WARN on the same logger. Any other ERROR of that logger
 * (unexpected exceptions, parse failures) is left untouched. The ERROR frame sent to the client is not affected.
 *
 * <p>The logged text only holds the session id and the code (no token, no PII), as before.
 *
 * @author Claude Code
 */
@Component
@Slf4j
public class StompRejectionLogFilter extends TurboFilter {

    /** Logger name used by Spring's STOMP sub-protocol handler (commons-logging bridged to SLF4J). */
    static final String STOMP_HANDLER_LOGGER = "org.springframework.web.socket.messaging.StompSubProtocolHandler";

    /** Prefix of the hard-coded Spring message for a frame rejected by an inbound channel interceptor. */
    static final String SEND_FAILURE_PREFIX = "Failed to send message to MessageChannel in session ";

    /** Rejection codes thrown by {@link AccessTokenAuthenticator#revalidate} (US-6) on SEND. */
    static final Set<String> EXPECTED_CODES = Set.of(
            AccessTokenAuthenticator.TOKEN_EXPIRED,
            AccessTokenAuthenticator.UNAUTHORIZED,
            "ACCOUNT_BANNED",
            "ACCOUNT_DISABLED");

    /**
     * Registers this filter on the logback context once the bean is created (the Spring Boot logging system
     * is already initialised at that point). No-op when logback is not the SLF4J backend.
     */
    @PostConstruct
    void register() {
        ILoggerFactory factory = LoggerFactory.getILoggerFactory();
        if (!(factory instanceof LoggerContext context)) {
            log.debug("register - logback not active, STOMP rejection log filter not installed");
            return;
        }
        boolean present = context.getTurboFilterList().stream().anyMatch(StompRejectionLogFilter.class::isInstance);
        if (!present) {
            setContext(context);
            start();
            context.addTurboFilter(this);
        }
    }

    @Override
    public FilterReply decide(Marker marker, Logger logger, Level level, String format, Object[] params, Throwable t) {
        if (!isExpectedRejection(logger, level, format, t)) {
            return FilterReply.NEUTRAL;
        }
        // Re-emitted at WARN on the same logger: this filter returns NEUTRAL for the WARN event (no recursion).
        logger.warn(format);
        return FilterReply.DENY;
    }

    /**
     * Whether the event is Spring's ERROR for a SEND frame rejected with an expected code.
     *
     * @param logger the logger the event is logged on (may be null)
     * @param level  the event level
     * @param format the message text (Spring passes the already concatenated message)
     * @param t      the attached throwable (Spring's non-debug path attaches none)
     * @return true when the event should be downgraded to WARN
     */
    static boolean isExpectedRejection(Logger logger, Level level, String format, Throwable t) {
        if (level != Level.ERROR || t != null || format == null || logger == null
                || !STOMP_HANDLER_LOGGER.equals(logger.getName())
                || !format.startsWith(SEND_FAILURE_PREFIX)) {
            return false;
        }
        int colon = format.lastIndexOf(':');
        return colon >= 0 && EXPECTED_CODES.contains(format.substring(colon + 1).trim());
    }
}
