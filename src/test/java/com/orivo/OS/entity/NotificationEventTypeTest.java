package com.orivo.OS.entity;

import com.orivo.OS.entity.enums.NotificationType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the event type accessors of {@link Notification} (US-45).
 *
 * @author Claude Code
 */
class NotificationEventTypeTest {

    @ParameterizedTest
    @EnumSource(NotificationType.class)
    void setType_storesNameAndReadsItBack(NotificationType type) {
        Notification notification = new Notification();

        notification.setType(type);

        assertThat(notification.getEventType()).isEqualTo(type.name());
        assertThat(notification.type()).isEqualTo(type);
    }

    @Test
    void type_noEventType_returnsNull() {
        assertThat(new Notification().type()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"FUTURE_TYPE", "", "payment_received"})
    void type_unrecognisedName_returnsNull(String stored) {
        Notification notification = new Notification();
        notification.setEventType(stored);

        assertThat(notification.type()).isNull();
    }

    @Test
    void setType_null_clearsEventType() {
        Notification notification = new Notification();
        notification.setType(NotificationType.CONTRACT_READY);

        notification.setType(null);

        assertThat(notification.getEventType()).isNull();
    }
}
