package com.orivo.OS.config;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Bean condition of the SMTP sender and the outbox worker (SD-epic-5 §7, §8): {@code app.mail.enabled=true}
 * <b>and</b> a non-blank {@code app.mail.host}. Same rule as {@link MailDeliveryGate#isEnabled()}.
 *
 * @author Claude Code
 */
public class MailEnabledCondition implements Condition {

    /** Property of the master switch. */
    public static final String ENABLED_PROPERTY = "app.mail.enabled";
    /** Property of the SMTP host. */
    public static final String HOST_PROPERTY = "app.mail.host";

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        Boolean enabled = context.getEnvironment().getProperty(ENABLED_PROPERTY, Boolean.class, Boolean.FALSE);
        String host = context.getEnvironment().getProperty(HOST_PROPERTY, "");
        return isOpen(Boolean.TRUE.equals(enabled), host);
    }

    /**
     * The shared rule: mail is used only when switched on and a host is configured.
     *
     * @param enabled the master switch
     * @param host    the SMTP host; may be null
     * @return true when mail may be queued and sent
     * @author Claude Code
     */
    public static boolean isOpen(boolean enabled, String host) {
        return enabled && host != null && !host.isBlank();
    }
}
