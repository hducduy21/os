package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.InvoiceMarkedPaidEvent;
import com.orivo.OS.service.PayosLinkCanceller;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link PayosLinkCancelListener} (US-68).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class PayosLinkCancelListenerTest {

    @Mock
    private PayosLinkCanceller canceller;
    @InjectMocks
    private PayosLinkCancelListener listener;

    private final InvoiceMarkedPaidEvent event = new InvoiceMarkedPaidEvent(UUID.randomUUID(), 123L);

    @Test
    void cancelsTheLinkOfTheEvent() {
        when(canceller.cancel(123L, "Paid outside the app")).thenReturn(true);

        listener.onInvoiceMarkedPaid(event);

        verify(canceller).cancel(123L, "Paid outside the app");
    }

    @Test
    void refusedCancellationIsNotAnError() {
        when(canceller.cancel(123L, "Paid outside the app")).thenReturn(false);

        assertThatCode(() -> listener.onInvoiceMarkedPaid(event)).doesNotThrowAnyException();
    }

    @Test
    void failingCancellerIsNeverRethrown() {
        when(canceller.cancel(123L, "Paid outside the app")).thenThrow(new IllegalStateException("down"));

        assertThatCode(() -> listener.onInvoiceMarkedPaid(event)).doesNotThrowAnyException();
    }

    @Test
    void runsOnlyAfterCommit() throws Exception {
        TransactionalEventListener annotation = PayosLinkCancelListener.class
                .getMethod("onInvoiceMarkedPaid", InvoiceMarkedPaidEvent.class)
                .getAnnotation(TransactionalEventListener.class);

        assertThat(annotation.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
        assertThat(annotation.fallbackExecution()).isFalse();
    }
}
