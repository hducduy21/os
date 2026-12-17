package com.orivo.OS.exception;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Locale;
import java.util.Set;

/**
 * Inspects {@link DataIntegrityViolationException}s: finds the violated constraint name and maps known
 * unique constraints to a specific {@link ErrorCode} (BUG-063: email uniqueness -> {@code EMAIL_ALREADY_EXISTS}).
 *
 * @author Claude Code
 */
public final class DataConflicts {

    /**
     * Unique constraints/indexes on {@code users.email}: the auto-named column constraint of migration 001
     * and the proposed case-insensitive index (gated migration, see BUG-063).
     */
    static final Set<String> USER_EMAIL_CONSTRAINTS = Set.of("users_email_key", "ux_users_email_lower");

    private DataConflicts() {
    }

    /**
     * Finds the violated constraint name in the cause chain (Hibernate {@link ConstraintViolationException}).
     *
     * @param ex the data-integrity exception
     * @return the constraint name, or {@code "unknown"} if none is available
     */
    public static String constraintNameOf(DataIntegrityViolationException ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException cve && cve.getConstraintName() != null) {
                return cve.getConstraintName();
            }
            if (cause.getCause() == cause) {
                break;
            }
        }
        return "unknown";
    }

    /**
     * Whether the violation is a duplicate on a {@code users.email} unique constraint/index.
     *
     * @param ex the data-integrity exception
     * @return true if the violated constraint is a user-email one
     */
    public static boolean isUserEmailDuplicate(DataIntegrityViolationException ex) {
        return USER_EMAIL_CONSTRAINTS.contains(constraintNameOf(ex).toLowerCase(Locale.ROOT));
    }

    /**
     * Error code for a violation that no service handled: {@code EMAIL_ALREADY_EXISTS} for user-email
     * duplicates, otherwise {@code DATA_CONFLICT}.
     *
     * @param ex the data-integrity exception
     * @return the error code to return
     */
    public static ErrorCode errorCodeFor(DataIntegrityViolationException ex) {
        return isUserEmailDuplicate(ex) ? ErrorCode.EMAIL_ALREADY_EXISTS : ErrorCode.DATA_CONFLICT;
    }
}
