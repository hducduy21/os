package com.orivo.OS.service;

import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link UserStatusPolicy}: every status, admins not exempt.
 *
 * @author Claude Code
 */
class UserStatusPolicyTest {

    private final UserStatusPolicy policy = new UserStatusPolicy();

    private User user(Role role, UserStatus status) {
        return User.builder().id(UUID.randomUUID()).email("u@example.com").password("x")
                .fullName("U").role(role).status(status).build();
    }

    private void assertRejected(User user, ErrorCode expected) {
        assertThatThrownBy(() -> policy.check(user))
                .isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(expected));
        assertThat(expected.getStatus().value()).isEqualTo(403);
    }

    @Test
    void active_passesForEveryRole() {
        for (Role role : Role.values()) {
            assertThatCode(() -> policy.check(user(role, UserStatus.ACTIVE))).doesNotThrowAnyException();
        }
    }

    @Test
    void banned_throwsAccountBanned() {
        assertRejected(user(Role.CUSTOMER, UserStatus.BANNED), ErrorCode.ACCOUNT_BANNED);
    }

    @Test
    void inactive_throwsAccountDisabled() {
        assertRejected(user(Role.CUSTOMER, UserStatus.INACTIVE), ErrorCode.ACCOUNT_DISABLED);
    }

    @Test
    void nullStatus_throwsAccountDisabled() {
        assertRejected(user(Role.CUSTOMER, null), ErrorCode.ACCOUNT_DISABLED);
    }

    @Test
    void admin_isNotExempt() {
        assertRejected(user(Role.ADMIN, UserStatus.BANNED), ErrorCode.ACCOUNT_BANNED);
        assertRejected(user(Role.ADMIN, UserStatus.INACTIVE), ErrorCode.ACCOUNT_DISABLED);
        assertRejected(user(Role.ADMIN, null), ErrorCode.ACCOUNT_DISABLED);
    }
}
