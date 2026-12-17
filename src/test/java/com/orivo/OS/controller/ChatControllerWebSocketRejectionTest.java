package com.orivo.OS.controller;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.service.ChatService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.core.MethodParameter;
import org.springframework.messaging.converter.MessageConversionException;
import org.springframework.messaging.handler.annotation.support.AnnotationExceptionHandlerMethodResolver;
import org.springframework.messaging.handler.annotation.support.MethodArgumentTypeMismatchException;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.MessageBuilder;

import java.lang.reflect.Method;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Unit tests (BUG-047, US-6-BE-1B) for {@link ChatController#handleWebSocketRejection}: expected STOMP chat
 * rejections are logged at WARN without stack trace, token or message content, nothing is stored or broadcast
 * and no reply frame is produced; unexpected exceptions are not handled (Spring keeps its ERROR log).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ChatControllerWebSocketRejectionTest {

    private static final String DESTINATION = "/app/chat/" + UUID.randomUUID();
    private static final String SECRET_CONTENT = "very secret message body";
    private static final String TOKEN = "eyJhbGciOiJIUzI1NiJ9.payload.sig";

    @Mock
    private ChatService chatService;

    private ChatController controller;
    private Logger controllerLogger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void setUp() {
        controller = new ChatController(chatService);
        controllerLogger = (Logger) LoggerFactory.getLogger(ChatController.class);
        appender = new ListAppender<>();
        appender.start();
        controllerLogger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        controllerLogger.detachAppender(appender);
    }

    private SimpMessageHeaderAccessor accessor() {
        SimpMessageHeaderAccessor accessor = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        accessor.setDestination(DESTINATION);
        accessor.setNativeHeader("Authorization", "Bearer " + TOKEN);
        return accessor;
    }

    private ILoggingEvent singleWarn() {
        assertThat(appender.list).hasSize(1);
        ILoggingEvent event = appender.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.WARN);
        assertThat(event.getThrowableProxy()).isNull();
        assertThat(event.getFormattedMessage()).contains("destination=" + DESTINATION)
                .doesNotContain(TOKEN).doesNotContain(SECRET_CONTENT);
        return event;
    }

    @Test
    void blankContent_warnWithCodeAndField_noStoreNoBroadcast() {
        controller.handleWebSocketRejection(new FieldValidationException("content", "must not be blank"), accessor());

        assertThat(singleWarn().getFormattedMessage()).contains("VALIDATION_ERROR").contains("fields=[content]")
                .doesNotContain("must not be blank");
        verifyNoInteractions(chatService);
    }

    @Test
    void tooLongContent_warnWithCodeAndField() {
        controller.handleWebSocketRejection(new FieldValidationException("content", "max 5000"), accessor());

        assertThat(singleWarn().getFormattedMessage()).contains("VALIDATION_ERROR").contains("fields=[content]");
        verifyNoInteractions(chatService);
    }

    @Test
    void nonMember_warnWithErrorCode() {
        controller.handleWebSocketRejection(new AppException(ErrorCode.FORBIDDEN_ACCESS), accessor());

        assertThat(singleWarn().getFormattedMessage()).contains("FORBIDDEN_ACCESS").doesNotContain("fields=");
        verifyNoInteractions(chatService);
    }

    @Test
    void unknownChannel_warnWithErrorCode() {
        controller.handleWebSocketRejection(new AppException(ErrorCode.CHANNEL_NOT_FOUND), accessor());

        assertThat(singleWarn().getFormattedMessage()).contains("CHANNEL_NOT_FOUND");
    }

    @Test
    void unreadablePayload_warnWithExceptionTypeOnly() {
        MessageConversionException ex = new MessageConversionException("Could not read JSON: " + SECRET_CONTENT);

        controller.handleWebSocketRejection(ex, accessor());

        assertThat(singleWarn().getFormattedMessage()).contains("unreadable frame MessageConversionException");
        verifyNoInteractions(chatService);
    }

    @Test
    void nonUuidChannel_warnWithExceptionTypeOnly() throws Exception {
        Method m = ChatController.class.getMethod("handleWebSocketMessage", UUID.class,
                com.orivo.OS.dto.request.SendMessageRequest.class, SimpMessageHeaderAccessor.class);
        MethodArgumentTypeMismatchException ex = new MethodArgumentTypeMismatchException(
                MessageBuilder.withPayload(new byte[0]).build(), new MethodParameter(m, 0), "not-a-uuid");

        controller.handleWebSocketRejection(ex, accessor());

        assertThat(singleWarn().getFormattedMessage())
                .contains("unreadable frame MethodArgumentTypeMismatchException");
        verifyNoInteractions(chatService);
    }

    @Test
    void handler_returnsVoid_noReplyFrame() throws Exception {
        Method handler = ChatController.class.getMethod("handleWebSocketRejection", Exception.class,
                SimpMessageHeaderAccessor.class);

        assertThat(handler.getReturnType()).isEqualTo(void.class);
        assertThat(handler.isAnnotationPresent(org.springframework.messaging.handler.annotation.SendTo.class))
                .isFalse();
        assertThat(handler.isAnnotationPresent(org.springframework.messaging.simp.annotation.SendToUser.class))
                .isFalse();
    }

    @Test
    void exceptionResolver_handlesExpectedRejections() {
        AnnotationExceptionHandlerMethodResolver resolver =
                new AnnotationExceptionHandlerMethodResolver(ChatController.class);

        assertThat(resolver.resolveMethod(new AppException(ErrorCode.FORBIDDEN_ACCESS)))
                .extracting(Method::getName).isEqualTo("handleWebSocketRejection");
        assertThat(resolver.resolveMethod(new FieldValidationException("content", "x")))
                .extracting(Method::getName).isEqualTo("handleWebSocketRejection");
        assertThat(resolver.resolveMethod(new MessageConversionException("x")))
                .extracting(Method::getName).isEqualTo("handleWebSocketRejection");
    }

    @Test
    void exceptionResolver_unexpectedExceptions_notHandled_keepSpringError() {
        AnnotationExceptionHandlerMethodResolver resolver =
                new AnnotationExceptionHandlerMethodResolver(ChatController.class);

        assertThat(resolver.resolveMethod(new IllegalStateException("db down"))).isNull();
        assertThat(resolver.resolveMethod(new NullPointerException())).isNull();
        assertThat(resolver.resolveMethod(new RuntimeException("boom"))).isNull();
    }
}
