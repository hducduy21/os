package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.service.NotificationDispatcher;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Unit tests of {@link NotificationDispatchListener}.
 *
 * @author Claude Code
 */
class NotificationDispatchListenerTest {

    private final NotificationDispatcher dispatcher = mock(NotificationDispatcher.class);
    private final NotificationDispatchListener listener = new NotificationDispatchListener(dispatcher);
    private final NotificationEvent event =
            new NotificationEvent(UUID.randomUUID(), null, null, null, null, "x", null, null);

    @Test
    void onEvent_dispatches() {
        listener.onNotificationEvent(event);

        verify(dispatcher).dispatch(event);
    }

    @Test
    void onEvent_dispatchFailureNeverReachesTheProducer() {
        doThrow(new IllegalStateException("db down")).when(dispatcher).dispatch(event);

        assertThatCode(() -> listener.onNotificationEvent(event)).doesNotThrowAnyException();
    }

    @Test
    void onEvent_runsAfterCommitOnly_soRollbackDeliversNothing() throws Exception {
        TransactionalEventListener annotation = NotificationDispatchListener.class
                .getMethod("onNotificationEvent", NotificationEvent.class)
                .getAnnotation(TransactionalEventListener.class);

        assertThat(annotation.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
        assertThat(annotation.fallbackExecution()).isTrue();
    }
}
