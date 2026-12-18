package com.orivo.OS.service;

import com.orivo.OS.entity.NotificationPreference;
import com.orivo.OS.entity.enums.EmailLanguage;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of the chat email toggle in {@link EffectiveNotificationPreferences} (US-57-BE-1, SD-epic-5 §14.1).
 *
 * @author Claude Code
 */
class EffectiveNotificationPreferencesTest {

    @Test
    void defaults_teamMessagesEmailIsOn() {
        assertThat(EffectiveNotificationPreferences.DEFAULTS.teamMessagesEmail()).isTrue();
        assertThat(EffectiveNotificationPreferences.DEFAULTS.language()).isEqualTo(EmailLanguage.DEFAULT);
    }

    @Test
    void from_copiesTheStoredToggle() {
        NotificationPreference off = NotificationPreference.builder().teamMessagesEmail(false).build();
        NotificationPreference on = NotificationPreference.builder().teamMessagesEmail(true).build();

        assertThat(EffectiveNotificationPreferences.from(off).teamMessagesEmail()).isFalse();
        assertThat(EffectiveNotificationPreferences.from(on).teamMessagesEmail()).isTrue();
    }

    @Test
    void from_toggleIsIndependentOfTheOtherSwitches() {
        NotificationPreference row = NotificationPreference.builder().teamMessagesEmail(false)
                .stageChanges(false).paymentReceiptsEmail(false).teamMessages(false).build();

        EffectiveNotificationPreferences effective = EffectiveNotificationPreferences.from(row);

        assertThat(effective.teamMessagesEmail()).isFalse();
        assertThat(effective.stageChangesEmail()).isTrue();
        assertThat(effective.paymentReceiptsInApp()).isTrue();
    }

    @Test
    void compatibilityConstructor_keepsChatEmailOn() {
        EffectiveNotificationPreferences prefs =
                new EffectiveNotificationPreferences(true, true, true, true, EmailLanguage.EN);

        assertThat(prefs.teamMessagesEmail()).isTrue();
    }
}
