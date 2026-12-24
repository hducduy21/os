package com.orivo.OS.service.impl;

import com.orivo.OS.dto.request.SwiftSettingsRequest;
import com.orivo.OS.dto.response.AdminSwiftSettingsResponse;
import com.orivo.OS.dto.response.SwiftDetails;
import com.orivo.OS.dto.response.SwiftSettingsResponse;
import com.orivo.OS.entity.SwiftSettings;
import com.orivo.OS.entity.User;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.SwiftSettingsRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.AppTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link SwiftSettingsServiceImpl} (US-130).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class SwiftSettingsServiceImplTest {

    private static final UUID ADMIN_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final LocalDateTime SAVED_AT = LocalDateTime.of(2026, 12, 24, 3, 0);

    @Mock
    private SwiftSettingsRepository swiftSettingsRepository;
    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private SwiftSettingsServiceImpl service;

    @Test
    void getForUser_notConfigured_returnsNoDetails() {
        when(swiftSettingsRepository.findById(SwiftSettings.SINGLETON_ID)).thenReturn(Optional.empty());

        assertThat(service.getForUser()).isEqualTo(new SwiftSettingsResponse(false, null));
    }

    @Test
    void getForUser_configured_returnsDetails() {
        SwiftSettings settings = stored();
        when(swiftSettingsRepository.findById(SwiftSettings.SINGLETON_ID)).thenReturn(Optional.of(settings));

        assertThat(service.getForUser()).isEqualTo(new SwiftSettingsResponse(true, SwiftDetails.of(settings)));
    }

    @Test
    void getForAdmin_notConfigured_returnsEmptyResponse() {
        when(swiftSettingsRepository.findById(SwiftSettings.SINGLETON_ID)).thenReturn(Optional.empty());

        assertThat(service.getForAdmin()).isEqualTo(new AdminSwiftSettingsResponse(false, null, null, null));
    }

    @Test
    void getForAdmin_configured_returnsWhoAndWhen() {
        SwiftSettings settings = stored();
        when(swiftSettingsRepository.findById(SwiftSettings.SINGLETON_ID)).thenReturn(Optional.of(settings));

        AdminSwiftSettingsResponse response = service.getForAdmin();

        assertThat(response.configured()).isTrue();
        assertThat(response.details()).isEqualTo(SwiftDetails.of(settings));
        assertThat(response.updatedAt()).isEqualTo(AppTime.toInstant(SAVED_AT));
        assertThat(response.updatedByName()).isEqualTo("Old Admin");
    }

    @Test
    void save_firstTime_createsTheSingleRow() {
        User admin = admin("New Admin");
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(admin));
        when(swiftSettingsRepository.findById(SwiftSettings.SINGLETON_ID)).thenReturn(Optional.empty());
        when(swiftSettingsRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        LocalDateTime before = AppTime.nowUtc();

        AdminSwiftSettingsResponse response = service.save(request("Intermediary", "Note"), ADMIN_ID);

        assertThat(response.configured()).isTrue();
        assertThat(response.details()).isEqualTo(new SwiftDetails("Orivo", "1 Street", "123", "Bank", "2 Street",
                "ABCDVNVX", "Intermediary", "Note"));
        assertThat(response.updatedByName()).isEqualTo("New Admin");
        assertThat(response.updatedAt()).isAfterOrEqualTo(AppTime.toInstant(before));
    }

    @Test
    void save_existingRow_replacesEveryValueAndClearsAbsentOptionalOnes() {
        SwiftSettings settings = stored();
        User admin = admin("New Admin");
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(admin));
        when(swiftSettingsRepository.findById(SwiftSettings.SINGLETON_ID)).thenReturn(Optional.of(settings));
        when(swiftSettingsRepository.save(settings)).thenReturn(settings);

        service.save(request(null, "  "), ADMIN_ID);

        assertThat(settings.getId()).isEqualTo(SwiftSettings.SINGLETON_ID);
        assertThat(settings.getBeneficiaryName()).isEqualTo("Orivo");
        assertThat(settings.getIntermediaryBank()).isNull();
        assertThat(settings.getNote()).isNull();
        assertThat(settings.getUpdatedBy()).isSameAs(admin);
        assertThat(settings.getUpdatedAt()).isAfter(SAVED_AT.minusYears(10)).isNotEqualTo(SAVED_AT);
    }

    @Test
    void save_unknownAdmin_throwsAndWritesNothing() {
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.save(request(null, null), ADMIN_ID))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.USER_NOT_FOUND);

        verifyNoInteractions(swiftSettingsRepository);
    }

    private static SwiftSettingsRequest request(String intermediaryBank, String note) {
        return new SwiftSettingsRequest(" Orivo ", "1 Street", "123", "Bank", "2 Street", " abcdvnvx ",
                intermediaryBank, note);
    }

    private static User admin(String name) {
        return User.builder().id(ADMIN_ID).fullName(name).build();
    }

    private static SwiftSettings stored() {
        return SwiftSettings.builder()
                .beneficiaryName("Old name")
                .beneficiaryAddress("Old address")
                .accountNumber("999")
                .bankName("Old bank")
                .bankAddress("Old bank address")
                .swiftCode("OLDBVNVXXXX")
                .intermediaryBank("Old intermediary")
                .note("Old note")
                .updatedBy(admin("Old Admin"))
                .updatedAt(SAVED_AT)
                .build();
    }
}
