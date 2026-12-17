package com.orivo.OS.service;

import com.orivo.OS.config.MailProperties;
import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link EmailMessageSender}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class EmailMessageSenderTest {

    @Mock
    private JavaMailSender mailSender;

    private final MailProperties properties = new MailProperties();
    private final MimeMessage message = new MimeMessage(Session.getInstance(new Properties()));
    private EmailMessageSender sender;

    @BeforeEach
    void setUp() {
        properties.setFrom(" noreply@example.com ");
        sender = new EmailMessageSender(mailSender, properties);
        when(mailSender.createMimeMessage()).thenReturn(message);
    }

    @Test
    void send_buildsMultipartAlternativeWithTextThenHtml() throws Exception {
        properties.setReplyTo("support@example.com");

        sender.send(email("c@example.com"));

        verify(mailSender).send(message);
        message.saveChanges();
        assertThat(message.getFrom()[0]).hasToString("noreply@example.com");
        assertThat(message.getReplyTo()[0]).hasToString("support@example.com");
        assertThat(message.getRecipients(Message.RecipientType.TO)).hasSize(1);
        assertThat(message.getSubject()).isEqualTo("Đã nhận thanh toán");
        MimeMultipart parts = (MimeMultipart) message.getContent();
        assertThat(parts.getContentType()).startsWith("multipart/alternative");
        assertThat(parts.getCount()).isEqualTo(2);
        assertThat(parts.getBodyPart(0).getContentType()).startsWith("text/plain").containsIgnoringCase("utf-8");
        assertThat(parts.getBodyPart(0).getContent()).isEqualTo("Xin chào");
        assertThat(parts.getBodyPart(1).getContentType()).startsWith("text/html");
        assertThat(parts.getBodyPart(1).getContent()).isEqualTo("<p>Xin chào</p>");
    }

    @Test
    void send_blankReplyTo_notSet() throws Exception {
        properties.setReplyTo(" ");

        sender.send(email("c@example.com"));

        assertThat(message.getHeader("Reply-To")).isNull();
    }

    @Test
    void send_invalidRecipient_failsBeforeSmtp() {
        assertThatThrownBy(() -> sender.send(email("not an address")))
                .isInstanceOf(MailPreparationException.class)
                .hasMessage("Could not build the email message");

        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    @Test
    void send_smtpFailure_propagates() {
        doThrow(new MailSendException("down")).when(mailSender).send(message);

        assertThatThrownBy(() -> sender.send(email("c@example.com"))).isInstanceOf(MailSendException.class);
    }

    private static ClaimedEmail email(String to) {
        return new ClaimedEmail(UUID.randomUUID(), UUID.randomUUID(), "PAYMENT_RECEIVED", null, null, to,
                "Đã nhận thanh toán", "Xin chào", "<p>Xin chào</p>", 1);
    }
}
