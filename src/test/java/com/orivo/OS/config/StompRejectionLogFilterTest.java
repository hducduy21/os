package com.orivo.OS.config;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import ch.qos.logback.core.spi.FilterReply;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests (BUG-047, US-6-BE-1B) for {@link StompRejectionLogFilter}: Spring's STOMP ERROR for a SEND frame
 * rejected with an expected code is re-logged at WARN; every other event is left untouched. Uses a private
 * logback {@link LoggerContext} (no Spring context).
 *
 * @author Claude Code
 */
class StompRejectionLogFilterTest {

    private static final String SESSION = "Failed to send message to MessageChannel in session abc123:";

    private LoggerContext context;
    private Logger stompLogger;
    private Logger otherLogger;
    private ListAppender<ILoggingEvent> appender;
    private StompRejectionLogFilter filter;

    @BeforeEach
    void setUp() {
        context = new LoggerContext();
        stompLogger = context.getLogger(StompRejectionLogFilter.STOMP_HANDLER_LOGGER);
        otherLogger = context.getLogger("com.orivo.OS.Other");
        appender = new ListAppender<>();
        appender.setContext(context);
        appender.start();
        context.getLogger(Logger.ROOT_LOGGER_NAME).addAppender(appender);
        context.getLogger(Logger.ROOT_LOGGER_NAME).setLevel(Level.DEBUG);
        filter = new StompRejectionLogFilter();
    }

    @AfterEach
    void tearDown() {
        context.stop();
    }

    @ParameterizedTest
    @ValueSource(strings = {"TOKEN_EXPIRED", "ACCOUNT_BANNED", "ACCOUNT_DISABLED", "UNAUTHORIZED"})
    void isExpectedRejection_expectedCode_true(String code) {
        assertThat(StompRejectionLogFilter.isExpectedRejection(stompLogger, Level.ERROR, SESSION + code, null))
                .isTrue();
    }

    @Test
    void isExpectedRejection_codeWithSurroundingWhitespace_true() {
        assertThat(StompRejectionLogFilter.isExpectedRejection(stompLogger, Level.ERROR, SESSION + " TOKEN_EXPIRED ",
                null)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"FORBIDDEN_ACCESS", "token_expired", "TOKEN_EXPIRED_X", "", "Some parse failure"})
    void isExpectedRejection_otherCode_false(String code) {
        assertThat(StompRejectionLogFilter.isExpectedRejection(stompLogger, Level.ERROR, SESSION + code, null))
                .isFalse();
    }

    @Test
    void isExpectedRejection_noColonAfterPrefix_false() {
        assertThat(StompRejectionLogFilter.isExpectedRejection(stompLogger, Level.ERROR,
                "Failed to send message to MessageChannel in session abc TOKEN_EXPIRED", null)).isFalse();
    }

    @Test
    void isExpectedRejection_otherPrefix_false() {
        assertThat(StompRejectionLogFilter.isExpectedRejection(stompLogger, Level.ERROR,
                "Unexpected failure in session abc:TOKEN_EXPIRED", null)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"WARN", "INFO", "DEBUG", "TRACE"})
    void isExpectedRejection_nonErrorLevel_false(String level) {
        assertThat(StompRejectionLogFilter.isExpectedRejection(stompLogger, Level.toLevel(level),
                SESSION + "TOKEN_EXPIRED", null)).isFalse();
    }

    @Test
    void isExpectedRejection_otherLogger_false() {
        assertThat(StompRejectionLogFilter.isExpectedRejection(otherLogger, Level.ERROR, SESSION + "TOKEN_EXPIRED",
                null)).isFalse();
    }

    @Test
    void isExpectedRejection_withThrowable_false() {
        assertThat(StompRejectionLogFilter.isExpectedRejection(stompLogger, Level.ERROR, SESSION + "TOKEN_EXPIRED",
                new IllegalStateException("boom"))).isFalse();
    }

    @Test
    void isExpectedRejection_nullLoggerOrFormat_false() {
        assertThat(StompRejectionLogFilter.isExpectedRejection(null, Level.ERROR, SESSION + "TOKEN_EXPIRED", null))
                .isFalse();
        assertThat(StompRejectionLogFilter.isExpectedRejection(stompLogger, Level.ERROR, null, null)).isFalse();
    }

    @Test
    void decide_expectedRejection_denyAndRelogAtWarn() {
        FilterReply reply = filter.decide(null, stompLogger, Level.ERROR, SESSION + "ACCOUNT_BANNED", null, null);

        assertThat(reply).isEqualTo(FilterReply.DENY);
        assertThat(appender.list).singleElement().satisfies(e -> {
            assertThat(e.getLevel()).isEqualTo(Level.WARN);
            assertThat(e.getLoggerName()).isEqualTo(StompRejectionLogFilter.STOMP_HANDLER_LOGGER);
            assertThat(e.getFormattedMessage()).isEqualTo(SESSION + "ACCOUNT_BANNED");
            assertThat(e.getThrowableProxy()).isNull();
        });
    }

    @Test
    void decide_otherEvents_neutralAndNothingLogged() {
        assertThat(filter.decide(null, stompLogger, Level.ERROR, SESSION + "SOMETHING_ELSE", null, null))
                .isEqualTo(FilterReply.NEUTRAL);
        assertThat(filter.decide(null, stompLogger, Level.ERROR, SESSION + "TOKEN_EXPIRED", null,
                new RuntimeException("x"))).isEqualTo(FilterReply.NEUTRAL);
        assertThat(filter.decide(null, otherLogger, Level.ERROR, SESSION + "TOKEN_EXPIRED", null, null))
                .isEqualTo(FilterReply.NEUTRAL);
        assertThat(filter.decide(null, stompLogger, Level.WARN, SESSION + "TOKEN_EXPIRED", null, null))
                .isEqualTo(FilterReply.NEUTRAL);
        assertThat(appender.list).isEmpty();
    }

    @Test
    void installedFilter_downgradesExpectedOnly_keepsOtherErrors() {
        filter.setContext(context);
        filter.start();
        context.addTurboFilter(filter);

        stompLogger.error(SESSION + "TOKEN_EXPIRED");
        stompLogger.error(SESSION + "FORBIDDEN_ACCESS");
        stompLogger.error("Failed to parse TextMessage payload", new IllegalArgumentException("bad frame"));
        otherLogger.error(SESSION + "UNAUTHORIZED");

        assertThat(appender.list).hasSize(4);
        assertThat(appender.list.get(0).getLevel()).isEqualTo(Level.WARN);
        assertThat(appender.list.get(0).getFormattedMessage()).endsWith(":TOKEN_EXPIRED");
        assertThat(appender.list.get(1).getLevel()).isEqualTo(Level.ERROR);
        assertThat(appender.list.get(2).getLevel()).isEqualTo(Level.ERROR);
        assertThat(appender.list.get(2).getThrowableProxy()).isNotNull();
        assertThat(appender.list.get(3).getLevel()).isEqualTo(Level.ERROR);
        assertThat(appender.list.get(3).getLoggerName()).isEqualTo("com.orivo.OS.Other");
    }

    @Test
    void register_installsOnceOnLogbackContext() {
        LoggerContext global = (LoggerContext) LoggerFactory.getILoggerFactory();
        StompRejectionLogFilter first = new StompRejectionLogFilter();
        StompRejectionLogFilter second = new StompRejectionLogFilter();
        global.getTurboFilterList().removeIf(StompRejectionLogFilter.class::isInstance);
        try {
            first.register();
            second.register();

            assertThat(global.getTurboFilterList()).filteredOn(StompRejectionLogFilter.class::isInstance)
                    .singleElement().isSameAs(first);
            assertThat(first.isStarted()).isTrue();
            assertThat(second.isStarted()).isFalse();
        } finally {
            global.getTurboFilterList().removeIf(StompRejectionLogFilter.class::isInstance);
        }
    }
}
