package com.orivo.OS.exception;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link DataConflicts} (BUG-063): constraint-name lookup and the email-duplicate mapping.
 *
 * @author Claude Code
 */
class DataConflictsTest {

    @ParameterizedTest
    @ValueSource(strings = {"users_email_key", "ux_users_email_lower", "USERS_EMAIL_KEY", "UX_Users_Email_Lower"})
    void userEmailConstraint_mapsToEmailAlreadyExists(String constraint) {
        DataIntegrityViolationException ex = violation(constraint);

        assertThat(DataConflicts.isUserEmailDuplicate(ex)).isTrue();
        assertThat(DataConflicts.errorCodeFor(ex)).isEqualTo(ErrorCode.EMAIL_ALREADY_EXISTS);
    }

    @ParameterizedTest
    @ValueSource(strings = {"uk_users_email", "users_pkey", "fk_projects_user", "users_email_key_x"})
    void otherConstraint_mapsToDataConflict(String constraint) {
        DataIntegrityViolationException ex = violation(constraint);

        assertThat(DataConflicts.isUserEmailDuplicate(ex)).isFalse();
        assertThat(DataConflicts.errorCodeFor(ex)).isEqualTo(ErrorCode.DATA_CONFLICT);
    }

    @Test
    void noConstraintName_mapsToDataConflict() {
        DataIntegrityViolationException plain = new DataIntegrityViolationException("x");
        DataIntegrityViolationException nullName = violation(null);

        assertThat(DataConflicts.constraintNameOf(plain)).isEqualTo("unknown");
        assertThat(DataConflicts.constraintNameOf(nullName)).isEqualTo("unknown");
        assertThat(DataConflicts.errorCodeFor(plain)).isEqualTo(ErrorCode.DATA_CONFLICT);
        assertThat(DataConflicts.errorCodeFor(nullName)).isEqualTo(ErrorCode.DATA_CONFLICT);
    }

    @Test
    void constraintNameOf_findsNestedConstraint() {
        DataIntegrityViolationException ex = new DataIntegrityViolationException("x", new RuntimeException(
                new RuntimeException(new ConstraintViolationException("m", new SQLException(), "users_email_key"))));

        assertThat(DataConflicts.constraintNameOf(ex)).isEqualTo("users_email_key");
        assertThat(DataConflicts.errorCodeFor(ex)).isEqualTo(ErrorCode.EMAIL_ALREADY_EXISTS);
    }

    private static DataIntegrityViolationException violation(String constraint) {
        return new DataIntegrityViolationException("could not execute statement",
                new ConstraintViolationException("dup", new SQLException("x"), constraint));
    }
}
