package com.orivo.OS.service;

import com.orivo.OS.config.MailEnabledCondition;
import com.orivo.OS.config.MailProperties;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Conditional;
import org.springframework.mail.MailException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * Sends one email over SMTP (SD-epic-5 §4.2): {@code multipart/alternative} with the plain-text part
 * first and the HTML part second, UTF-8 subject, {@code From} = {@code app.mail.from}, optional {@code Reply-To}.
 * Exists only when mail is enabled ({@link MailEnabledCondition}).
 *
 * @author Claude Code
 */
@Component
@Conditional(MailEnabledCondition.class)
@RequiredArgsConstructor
public class EmailMessageSender {

    private static final String UTF_8 = StandardCharsets.UTF_8.name();

    private final JavaMailSender mailSender;
    private final MailProperties properties;

    /**
     * Builds and sends the message.
     *
     * @param email the claimed row
     * @throws MailException when the message cannot be built or the SMTP server rejects it / is unreachable
     * @author Claude Code
     */
    public void send(ClaimedEmail email) {
        send(email.toEmail(), new RenderedEmail(email.subject(), email.bodyText(), email.bodyHtml()));
    }

    /**
     * Builds and sends a message that is not in the outbox (signing codes, US-119).
     *
     * @param toEmail the recipient address
     * @param email   subject and bodies
     * @throws MailException when the message cannot be built or the SMTP server rejects it / is unreachable
     */
    public void send(String toEmail, RenderedEmail email) {
        MimeMessage message = mailSender.createMimeMessage();
        try {
            message.setFrom(new InternetAddress(properties.getFrom().trim(), true));
            if (properties.getReplyTo() != null && !properties.getReplyTo().isBlank()) {
                message.setReplyTo(new InternetAddress[]{new InternetAddress(properties.getReplyTo().trim(), true)});
            }
            message.setRecipient(MimeMessage.RecipientType.TO, new InternetAddress(toEmail, true));
            message.setSubject(email.subject(), UTF_8);
            message.setSentDate(new Date());
            MimeBodyPart text = new MimeBodyPart();
            text.setText(email.bodyText(), UTF_8, "plain");
            MimeBodyPart html = new MimeBodyPart();
            html.setText(email.bodyHtml(), UTF_8, "html");
            MimeMultipart alternative = new MimeMultipart("alternative");
            alternative.addBodyPart(text);
            alternative.addBodyPart(html);
            message.setContent(alternative);
        } catch (MessagingException e) {
            // no message text: it may contain the address
            throw new MailPreparationException("Could not build the email message", e);
        }
        mailSender.send(message);
    }
}
