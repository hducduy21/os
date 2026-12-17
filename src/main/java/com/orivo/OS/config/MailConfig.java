package com.orivo.OS.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * Email configuration (US-51-BE-1, SD-epic-5 §7, §8). Always provides the {@link MailDeliveryGate}; the SMTP
 * {@link JavaMailSender} exists only when mail is enabled and a host is set ({@link MailEnabledCondition}), so
 * the application starts without any SMTP setting. The password is read literally through
 * {@link RawPropertyLookup#resolveLiteral} (BUG-051 rule) and never logged. Connect/read/write timeouts come
 * from {@code app.mail.timeout} (10 s).
 *
 * @author Claude Code
 */
@Slf4j
@Configuration
@EnableConfigurationProperties({MailProperties.class, PortalProperties.class})
public class MailConfig {

    /** Property of the SMTP password (env {@code SMTP_PASSWORD}). */
    static final String PASSWORD_PROPERTY = "app.mail.password";

    /**
     * Creates the gate; fails startup when mail is enabled without a valid sender address.
     *
     * @param properties the bound {@code app.mail.*} properties
     * @return the gate
     * @author Claude Code
     */
    @Bean
    public MailDeliveryGate mailDeliveryGate(MailProperties properties) {
        return new MailDeliveryGate(properties);
    }

    /**
     * Creates the SMTP sender used by the outbox worker; only when mail is enabled and a host is set.
     *
     * @param properties  the bound {@code app.mail.*} properties
     * @param environment the environment, for the literal password lookup
     * @return the configured sender
     * @author Claude Code
     */
    @Bean
    @Conditional(MailEnabledCondition.class)
    public JavaMailSender javaMailSender(MailProperties properties, ConfigurableEnvironment environment) {
        log.info("javaMailSender - start");
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(properties.getHost().trim());
        sender.setPort(properties.getPort());
        sender.setDefaultEncoding(StandardCharsets.UTF_8.name());
        if (properties.getUsername() != null && !properties.getUsername().isBlank()) {
            sender.setUsername(properties.getUsername());
            RawPropertyLookup.resolveLiteral(environment, PASSWORD_PROPERTY)
                    .filter(password -> !password.isEmpty())
                    .ifPresent(sender::setPassword);
        }
        sender.setJavaMailProperties(smtpProperties(properties));
        log.info("javaMailSender - end: port={} auth={} starttls={} ssl={}", properties.getPort(),
                properties.isAuth(), properties.isStarttls(), properties.isSsl());
        return sender;
    }

    /**
     * Builds the Jakarta Mail session properties (auth, TLS, timeouts).
     *
     * @param properties the bound {@code app.mail.*} properties
     * @return the session properties
     * @author Claude Code
     */
    static Properties smtpProperties(MailProperties properties) {
        String timeoutMillis = String.valueOf(properties.getTimeout().toMillis());
        Properties props = new Properties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.auth", String.valueOf(properties.isAuth()));
        props.put("mail.smtp.starttls.enable", String.valueOf(properties.isStarttls()));
        props.put("mail.smtp.ssl.enable", String.valueOf(properties.isSsl()));
        props.put("mail.smtp.connectiontimeout", timeoutMillis);
        props.put("mail.smtp.timeout", timeoutMillis);
        props.put("mail.smtp.writetimeout", timeoutMillis);
        return props;
    }
}
