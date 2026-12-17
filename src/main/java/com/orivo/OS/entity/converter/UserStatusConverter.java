package com.orivo.OS.entity.converter;

import com.orivo.OS.entity.enums.UserStatus;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import lombok.extern.slf4j.Slf4j;

/**
 * Maps {@code users.status} (VARCHAR) to {@link UserStatus} without failing on values the enum does
 * not know (BUG-042). With plain {@code @Enumerated(STRING)} an unknown stored value (e.g.
 * {@code FOO}) made Hibernate throw while loading the user, so the request ended as 401
 * {@code UNAUTHORIZED}. An unknown value is read as {@link UserStatus#INACTIVE}, so
 * {@code UserStatusPolicy} rejects the account with 403 {@code ACCOUNT_DISABLED} (status != ACTIVE).
 * Known values are matched case-sensitively, exactly like {@code @Enumerated(STRING)}.
 * <p>
 * Hibernate's dirty check compares converted values, so loading such a row does not rewrite it;
 * only an explicit save of the user persists {@code INACTIVE}.
 *
 * @author Claude Code
 */
@Converter
@Slf4j
public class UserStatusConverter implements AttributeConverter<UserStatus, String> {

    /** Status used for a stored value that is not a {@link UserStatus} constant. */
    static final UserStatus UNKNOWN_FALLBACK = UserStatus.INACTIVE;

    /**
     * Writes the enum name.
     *
     * @param status the entity value, may be null
     * @return the enum name, or null
     * @author Claude Code
     */
    @Override
    public String convertToDatabaseColumn(UserStatus status) {
        return status == null ? null : status.name();
    }

    /**
     * Reads the column; an unknown value becomes {@link #UNKNOWN_FALLBACK} (logged as a warning).
     *
     * @param value the column value, may be null
     * @return the matching status, null for null, {@link #UNKNOWN_FALLBACK} for an unknown value
     * @author Claude Code
     */
    @Override
    public UserStatus convertToEntityAttribute(String value) {
        if (value == null) {
            return null;
        }
        try {
            return UserStatus.valueOf(value);
        } catch (IllegalArgumentException e) {
            log.warn("convertToEntityAttribute - unknown users.status '{}', treated as {}", value, UNKNOWN_FALLBACK);
            return UNKNOWN_FALLBACK;
        }
    }
}
