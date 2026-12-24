package com.orivo.OS.service;

import com.orivo.OS.config.MailDeliveryGate;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests of {@link SignCodeMailer} (US-119).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class SignCodeMailerTest {

    private static final IssuedSignCode ISSUED = new IssuedSignCode(UUID.randomUUID(), "012345",
            "owner@example.com", EmailLanguage.EN, UUID.randomUUID(), "Shop", null, null,
            LocalDateTime.of(2026, 1, 1, 0, 10), LocalDateTime.of(2026, 1, 1, 0, 1));

    @Mock
    private MailDeliveryGate gate;
    @Mock
    private ObjectProvider<EmailMessageSender> senderProvider;
    @Mock
    private SignCodeEmailRenderer renderer;
    @Mock
    private EmailMessageSender sender;
    @InjectMocks
    private SignCodeMailer mailer;

    @AfterEach
    void clearTransactionFlag() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    void requireAvailable_followsTheMailGate() {
        when(gate.isEnabled()).thenReturn(true, false);

        mailer.requireAvailable();

        assertThatThrownBy(mailer::requireAvailable).isInstanceOfSatisfying(AppException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.MAIL_NOT_AVAILABLE));
    }

    @Test
    void send_sendsTheRenderedEmailToTheAccountAddress() {
        RenderedEmail email = new RenderedEmail("s", "t", "h");
        when(senderProvider.getObject()).thenReturn(sender);
        when(renderer.render(ISSUED)).thenReturn(email);

        assertThat(mailer.send(ISSUED)).isTrue();

        verify(sender).send("owner@example.com", email);
    }

    @Test
    void send_smtpFailure_false() {
        when(senderProvider.getObject()).thenReturn(sender);
        when(renderer.render(ISSUED)).thenReturn(new RenderedEmail("s", "t", "h"));
        doThrow(new MailSendException("refused")).when(sender).send(any(), any());

        assertThat(mailer.send(ISSUED)).isFalse();
    }

    @Test
    void send_insideATransaction_refused() {
        TransactionSynchronizationManager.setActualTransactionActive(true);

        assertThatThrownBy(() -> mailer.send(ISSUED)).isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(senderProvider, renderer);
    }
}
