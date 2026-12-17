package com.orivo.OS.entity.converter;

import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.UserStatusPolicy;
import jakarta.persistence.Convert;
import jakarta.persistence.Enumerated;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Field;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link UserStatusConverter} (BUG-042): known values round-trip, null stays null,
 * unknown or wrongly-cased values are read as INACTIVE, which {@link UserStatusPolicy} rejects with
 * 403 {@code ACCOUNT_DISABLED}.
 *
 * @author Claude Code
 */
class UserStatusConverterTest {

    private final UserStatusConverter converter = new UserStatusConverter();
    private final UserStatusPolicy policy = new UserStatusPolicy();

    @ParameterizedTest
    @EnumSource(UserStatus.class)
    void knownStatus_roundTrips(UserStatus status) {
        String column = converter.convertToDatabaseColumn(status);

        assertThat(column).isEqualTo(status.name());
        assertThat(converter.convertToEntityAttribute(column)).isSameAs(status);
    }

    @Test
    void null_staysNullBothWays() {
        assertThat(converter.convertToDatabaseColumn(null)).isNull();
        assertThat(converter.convertToEntityAttribute(null)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"FOO", "", " ", "ACTIVE ", " ACTIVE", "DELETED"})
    void unknownValue_mapsToInactive(String value) {
        assertThat(converter.convertToEntityAttribute(value)).isEqualTo(UserStatus.INACTIVE);
        assertThat(UserStatusConverter.UNKNOWN_FALLBACK).isEqualTo(UserStatus.INACTIVE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"active", "Active", "banned", "Banned", "inactive"})
    void matchingIsCaseSensitive_wrongCaseMapsToInactive(String value) {
        assertThat(converter.convertToEntityAttribute(value)).isEqualTo(UserStatus.INACTIVE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"FOO", "active", "banned"})
    void unknownValue_userGetsAccountDisabled(String stored) {
        User user = User.builder().id(UUID.randomUUID()).email("u@example.com").password("x")
                .fullName("U").role(Role.CUSTOMER).status(converter.convertToEntityAttribute(stored)).build();

        assertThatThrownBy(() -> policy.check(user))
                .isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(ErrorCode.ACCOUNT_DISABLED));
        assertThat(ErrorCode.ACCOUNT_DISABLED.getStatus().value()).isEqualTo(403);
    }

    @Test
    void userStatusField_usesConverterNotEnumerated() throws NoSuchFieldException {
        Field field = User.class.getDeclaredField("status");

        Convert convert = field.getAnnotation(Convert.class);
        assertThat(convert).isNotNull();
        assertThat(convert.converter()).isEqualTo(UserStatusConverter.class);
        assertThat(field.getAnnotation(Enumerated.class)).isNull();
    }
}
