package com.orivo.OS.service;

import com.orivo.OS.dto.request.GoogleAuthRequest;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.repository.NotificationPreferenceRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.impl.GoogleAuthServiceImpl;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * A bad country or language on Google sign-in is rejected before the one-time code is exchanged (US-126).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class GoogleAuthServiceImplCountryValidationTest {

    @Mock
    private ClientRegistrationRepository clientRegistrationRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private NotificationPreferenceRepository notificationPreferenceRepository;

    @InjectMocks
    private GoogleAuthServiceImpl service;

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {"global, NULL, country", "US, NULL, country", "GLOBAL, EN, language"})
    void googleAuth_badValue_rejectedBeforeTheExchange(String country, String language, String field) {
        GoogleAuthRequest request = new GoogleAuthRequest();
        request.setCode("code");
        request.setCountry(country);
        request.setLanguage(language);

        assertThatThrownBy(() -> service.googleAuth(request))
                .isInstanceOfSatisfying(FieldValidationException.class,
                        e -> assertThat(e.getFieldErrors()).containsOnlyKeys(field));
        verifyNoInteractions(clientRegistrationRepository, userRepository, notificationPreferenceRepository);
    }
}
