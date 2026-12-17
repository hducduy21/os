package com.orivo.OS.entity.converter;

import com.orivo.OS.entity.enums.EmailLanguage;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import lombok.extern.slf4j.Slf4j;

/**
 * Maps {@code notification_preferences.email_language} (VARCHAR, {@code vi}/{@code en}) to
 * {@link EmailLanguage} without failing on values the enum does not know (same approach as
 * {@link UserStatusConverter}): an unknown or null stored value is read as {@link EmailLanguage#DEFAULT}
 * and logged as a warning, so loading a preference row never breaks a request or a notification.
 * Hibernate's dirty check compares converted values, so loading such a row does not rewrite it.
 *
 * @author Claude Code
 */
@Converter
@Slf4j
public class EmailLanguageConverter implements AttributeConverter<EmailLanguage, String> {

    /**
     * Writes the lower-case language code; null is written as the default code (column is NOT NULL).
     *
     * @param language the entity value, may be null
     * @return the language code
     * @author Claude Code
     */
    @Override
    public String convertToDatabaseColumn(EmailLanguage language) {
        return (language == null ? EmailLanguage.DEFAULT : language).code();
    }

    /**
     * Reads the column; null or an unknown value becomes {@link EmailLanguage#DEFAULT}.
     *
     * @param value the column value, may be null
     * @return the matching language, never null
     * @author Claude Code
     */
    @Override
    public EmailLanguage convertToEntityAttribute(String value) {
        return EmailLanguage.fromCode(value).orElseGet(() -> {
            log.warn("convertToEntityAttribute - unknown notification_preferences.email_language '{}', treated as {}",
                    value, EmailLanguage.DEFAULT.code());
            return EmailLanguage.DEFAULT;
        });
    }
}
