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
import com.orivo.OS.service.SwiftSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Implementation of {@link SwiftSettingsService}. Bank details are a fraud target: the log has the admin id only, never
 * a value (SD-epic-15 §9).
 *
 * @author Claude Code
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SwiftSettingsServiceImpl implements SwiftSettingsService {

    private final SwiftSettingsRepository swiftSettingsRepository;
    private final UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public SwiftSettingsResponse getForUser() {
        log.info("getForUser - start");
        SwiftSettingsResponse response = swiftSettingsRepository.findById(SwiftSettings.SINGLETON_ID)
                .map(settings -> new SwiftSettingsResponse(true, SwiftDetails.of(settings)))
                .orElseGet(() -> new SwiftSettingsResponse(false, null));
        log.info("getForUser - end: configured={}", response.configured());
        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public AdminSwiftSettingsResponse getForAdmin() {
        log.info("getForAdmin - start");
        AdminSwiftSettingsResponse response = swiftSettingsRepository.findById(SwiftSettings.SINGLETON_ID)
                .map(SwiftSettingsServiceImpl::toAdminResponse)
                .orElseGet(() -> new AdminSwiftSettingsResponse(false, null, null, null));
        log.info("getForAdmin - end: configured={}", response.configured());
        return response;
    }

    @Override
    @Transactional
    public AdminSwiftSettingsResponse save(SwiftSettingsRequest request, UUID adminId) {
        log.info("save - start: admin={}", adminId);
        User admin = userRepository.findById(adminId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        SwiftSettings settings = swiftSettingsRepository.findById(SwiftSettings.SINGLETON_ID)
                .orElseGet(SwiftSettings::new);
        settings.setBeneficiaryName(request.beneficiaryName());
        settings.setBeneficiaryAddress(request.beneficiaryAddress());
        settings.setAccountNumber(request.accountNumber());
        settings.setBankName(request.bankName());
        settings.setBankAddress(request.bankAddress());
        settings.setSwiftCode(request.swiftCode());
        settings.setIntermediaryBank(request.intermediaryBank());
        settings.setNote(request.note());
        settings.setUpdatedBy(admin);
        settings.setUpdatedAt(AppTime.nowUtc());
        SwiftSettings saved = swiftSettingsRepository.save(settings);
        log.info("save - end: SWIFT settings updated, admin={}", adminId);
        return toAdminResponse(saved);
    }

    private static AdminSwiftSettingsResponse toAdminResponse(SwiftSettings settings) {
        return new AdminSwiftSettingsResponse(true, SwiftDetails.of(settings),
                AppTime.toInstant(settings.getUpdatedAt()), settings.getUpdatedBy().getFullName());
    }
}
