package com.orivo.OS.service;

import com.orivo.OS.entity.NotificationPreference;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.NotificationCategory;
import com.orivo.OS.repository.NotificationPreferenceRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link NotificationPreferencePolicy} and {@link EffectiveNotificationPreferences}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class NotificationPreferencePolicyTest {

    private final UUID userId = UUID.randomUUID();
    @Mock
    private NotificationPreferenceRepository repository;
    @InjectMocks
    private NotificationPreferencePolicy policy;

    @Test
    void noRow_everyChannelOnInVietnamese() {
        when(repository.findByUserId(userId)).thenReturn(Optional.empty());

        EffectiveNotificationPreferences prefs = policy.of(userId);

        for (NotificationCategory category : NotificationCategory.values()) {
            assertThat(prefs.allowsInApp(category)).isTrue();
            assertThat(prefs.allowsEmail(category)).isTrue();
        }
        assertThat(prefs.language()).isEqualTo(EmailLanguage.VI);
    }

    @ParameterizedTest
    @CsvSource({"true,false,false,false", "false,true,false,false", "false,false,true,false",
            "false,false,false,true"})
    void storedRow_eachToggleIsIndependent(boolean stageInApp, boolean stageEmail, boolean paymentInApp,
                                           boolean paymentEmail) {
        when(repository.findByUserId(userId)).thenReturn(Optional.of(NotificationPreference.builder()
                .stageChanges(stageInApp).stageChangesEmail(stageEmail)
                .paymentReceipts(paymentInApp).paymentReceiptsEmail(paymentEmail)
                .emailLanguage(EmailLanguage.EN).build()));

        EffectiveNotificationPreferences prefs = policy.of(userId);

        assertThat(prefs.allowsInApp(NotificationCategory.STAGE_CHANGES)).isEqualTo(stageInApp);
        assertThat(prefs.allowsEmail(NotificationCategory.STAGE_CHANGES)).isEqualTo(stageEmail);
        assertThat(prefs.allowsInApp(NotificationCategory.PAYMENT_RECEIPTS)).isEqualTo(paymentInApp);
        assertThat(prefs.allowsEmail(NotificationCategory.PAYMENT_RECEIPTS)).isEqualTo(paymentEmail);
        assertThat(prefs.language()).isEqualTo(EmailLanguage.EN);
    }

    @Test
    void nullLanguage_isDefault() {
        assertThat(new EffectiveNotificationPreferences(true, true, true, true, null).language())
                .isEqualTo(EmailLanguage.DEFAULT);
    }
}
