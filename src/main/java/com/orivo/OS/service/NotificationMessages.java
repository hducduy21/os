package com.orivo.OS.service;

import com.orivo.OS.entity.enums.EmailLanguage;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.stereotype.Component;

/**
 * Text bundles of notifications ({@code i18n/notifications_vi.properties}, {@code _en}; UTF-8, no fallback to the
 * system locale; SD-epic-5 §7). Messages are returned raw (no {@code MessageFormat}): placeholders are named
 * ({@code {projectName}}) and replaced by {@link NotificationContentRenderer}. Kept private to this component so the
 * application's own {@code MessageSource} bean is not shadowed.
 *
 * @author Claude Code
 */
@Component
public class NotificationMessages {

    /** Classpath base name of the bundles. */
    public static final String BASENAME = "i18n/notifications";

    private final ResourceBundleMessageSource source;

    /**
     * Creates the bundle reader.
     */
    public NotificationMessages() {
        source = new ResourceBundleMessageSource();
        source.setBasename(BASENAME);
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        source.setUseCodeAsDefaultMessage(false);
    }

    /**
     * Returns the message of a key, or {@code defaultText} when the bundle has no such key.
     *
     * @param code        the key
     * @param language    the language; null counts as {@link EmailLanguage#DEFAULT}
     * @param defaultText returned when the key is missing; may be null
     * @return the message or the default
     */
    public String text(String code, EmailLanguage language, String defaultText) {
        EmailLanguage effective = language == null ? EmailLanguage.DEFAULT : language;
        return source.getMessage(code, null, defaultText, effective.locale());
    }
}
