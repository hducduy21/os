package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.service.DeliveryOutcome;
import com.orivo.OS.service.NotificationDelivery;
import com.orivo.OS.service.NotificationRecipient;
import com.orivo.OS.service.NotificationSubject;
import com.orivo.OS.service.NotificationSubjectLoader;
import com.orivo.OS.service.RecipientDeliveryTx;
import com.orivo.OS.service.RecipientResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link NotificationDispatcherImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class NotificationDispatcherImplTest {

    @Mock
    private NotificationSubjectLoader subjectLoader;
    @Mock
    private RecipientResolver recipientResolver;
    @Mock
    private RecipientDeliveryTx deliveryTx;
    @InjectMocks
    private NotificationDispatcherImpl dispatcher;

    private final UUID actor = UUID.randomUUID();
    private final NotificationRecipient first = recipient();
    private final NotificationRecipient second = recipient();
    private final NotificationRecipient third = recipient();

    @Test
    void dispatch_deliversEveryTypeToItsRecipientsPassingTheActor() {
        NotificationEvent event = event(NotificationType.PAYMENT_RECEIVED, NotificationType.ADMIN_PAYMENT_RECEIVED);
        when(subjectLoader.load(event)).thenReturn(NotificationSubject.EMPTY);
        when(recipientResolver.resolve(NotificationType.PAYMENT_RECEIVED, NotificationSubject.EMPTY, actor))
                .thenReturn(List.of(first));
        when(recipientResolver.resolve(NotificationType.ADMIN_PAYMENT_RECEIVED, NotificationSubject.EMPTY, actor))
                .thenReturn(List.of(second, third));
        when(deliveryTx.deliver(any())).thenReturn(DeliveryOutcome.CREATED);

        dispatcher.dispatch(event);

        ArgumentCaptor<NotificationDelivery> captor = ArgumentCaptor.forClass(NotificationDelivery.class);
        verify(deliveryTx, times(3)).deliver(captor.capture());
        assertThat(captor.getAllValues()).extracting(NotificationDelivery::recipient)
                .containsExactly(first, second, third);
        assertThat(captor.getAllValues()).extracting(NotificationDelivery::type).containsExactly(
                NotificationType.PAYMENT_RECEIVED, NotificationType.ADMIN_PAYMENT_RECEIVED,
                NotificationType.ADMIN_PAYMENT_RECEIVED);
    }

    @Test
    void dispatch_failureOrUniqueViolationOfOneRecipientDoesNotStopTheOthers() {
        NotificationEvent event = event(NotificationType.ADMIN_CUSTOMER_SIGNED);
        when(subjectLoader.load(event)).thenReturn(NotificationSubject.EMPTY);
        when(recipientResolver.resolve(NotificationType.ADMIN_CUSTOMER_SIGNED, NotificationSubject.EMPTY, actor))
                .thenReturn(List.of(first, second, third));
        when(deliveryTx.deliver(any()))
                .thenThrow(new IllegalStateException("boom"))
                .thenThrow(new DataIntegrityViolationException("dup"))
                .thenReturn(DeliveryOutcome.CREATED);

        assertThatCode(() -> dispatcher.dispatch(event)).doesNotThrowAnyException();

        verify(deliveryTx, times(3)).deliver(any());
    }

    @Test
    void dispatch_nobodyToNotify_deliversNothing() {
        NotificationEvent event = event(NotificationType.ADMIN_CUSTOMER_SIGNED);
        when(subjectLoader.load(event)).thenReturn(NotificationSubject.EMPTY);
        when(recipientResolver.resolve(NotificationType.ADMIN_CUSTOMER_SIGNED, NotificationSubject.EMPTY, actor))
                .thenReturn(List.of());

        dispatcher.dispatch(event);

        verifyNoInteractions(deliveryTx);
    }

    private NotificationEvent event(NotificationType... types) {
        return new NotificationEvent(UUID.randomUUID(), List.of(types), UUID.randomUUID(), null, actor, "x", null,
                null);
    }

    private static NotificationRecipient recipient() {
        return new NotificationRecipient(UUID.randomUUID(), "n", UserStatus.ACTIVE);
    }

    @Test
    void dispatch_leadCreatedWithoutProject_deliversOneNotificationPerAdmin() {
        NotificationEvent event = new NotificationEvent(UUID.randomUUID(),
                List.of(NotificationType.ADMIN_LEAD_CREATED), null, null, null, "lead", null, null);
        when(subjectLoader.load(event)).thenReturn(NotificationSubject.EMPTY);
        when(recipientResolver.resolve(NotificationType.ADMIN_LEAD_CREATED, NotificationSubject.EMPTY, null))
                .thenReturn(List.of(first, second));
        when(deliveryTx.deliver(any())).thenReturn(DeliveryOutcome.CREATED);

        dispatcher.dispatch(event);

        verify(deliveryTx, times(2)).deliver(any());
    }
}
