package com.fis.OS.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fis.OS.dto.request.NotificationPreferenceRequest;
import com.fis.OS.dto.request.UpdateProfileRequest;
import com.fis.OS.dto.response.NotificationPreferenceResponse;
import com.fis.OS.dto.response.UserProfileResponse;
import com.fis.OS.entity.enums.Role;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.exception.GlobalExceptionHandler;
import com.fis.OS.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link UserController}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class UserControllerTest {

    @Mock
    private UserService userService;

    @InjectMocks
    private UserController userController;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(userController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    // -------------------------------------------------------------------------
    // GET /api/users/me
    // -------------------------------------------------------------------------

    @Test
    void getMyProfile_returns200WithProfile() throws Exception {
        UserProfileResponse profile = buildProfileResponse();
        when(userService.getMyProfile()).thenReturn(profile);

        mockMvc.perform(get("/api/users/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Profile retrieved successfully"))
                .andExpect(jsonPath("$.data.email").value("user@example.com"))
                .andExpect(jsonPath("$.data.fullName").value("Test User"));
    }

    @Test
    void getMyProfile_userNotFound_returns404() throws Exception {
        when(userService.getMyProfile()).thenThrow(new AppException(ErrorCode.USER_NOT_FOUND));

        mockMvc.perform(get("/api/users/me"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }

    // -------------------------------------------------------------------------
    // PUT /api/users/me
    // -------------------------------------------------------------------------

    @Test
    void updateProfile_returns200WithUpdatedProfile() throws Exception {
        UserProfileResponse profile = buildProfileResponse();
        when(userService.updateProfile(any())).thenReturn(profile);

        UpdateProfileRequest req = new UpdateProfileRequest();
        req.setFullName("Updated Name");

        mockMvc.perform(put("/api/users/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Profile updated successfully"));
    }

    // -------------------------------------------------------------------------
    // GET /api/users/me/notification-preferences
    // -------------------------------------------------------------------------

    @Test
    void getNotificationPreferences_returns200WithPreferences() throws Exception {
        NotificationPreferenceResponse prefs = buildPrefsResponse();
        when(userService.getNotificationPreferences()).thenReturn(prefs);

        mockMvc.perform(get("/api/users/me/notification-preferences"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Preferences retrieved successfully"))
                .andExpect(jsonPath("$.data.proposalReady").value(true))
                .andExpect(jsonPath("$.data.productUpdates").value(false));
    }

    @Test
    void getNotificationPreferences_userNotFound_returns404() throws Exception {
        when(userService.getNotificationPreferences()).thenThrow(new AppException(ErrorCode.USER_NOT_FOUND));

        mockMvc.perform(get("/api/users/me/notification-preferences"))
                .andExpect(status().isNotFound());
    }

    // -------------------------------------------------------------------------
    // PUT /api/users/me/notification-preferences
    // -------------------------------------------------------------------------

    @Test
    void updateNotificationPreferences_returns200WithUpdatedPreferences() throws Exception {
        NotificationPreferenceResponse prefs = buildPrefsResponse();
        when(userService.updateNotificationPreferences(any())).thenReturn(prefs);

        NotificationPreferenceRequest req = new NotificationPreferenceRequest();
        req.setProposalReady(true);
        req.setProductUpdates(false);

        mockMvc.perform(put("/api/users/me/notification-preferences")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Preferences updated successfully"));
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private UserProfileResponse buildProfileResponse() {
        return UserProfileResponse.builder()
                .id(UUID.randomUUID())
                .email("user@example.com")
                .fullName("Test User")
                .phone("0912345678")
                .companyName("Test Corp")
                .role(Role.CUSTOMER)
                .avatarHue(120)
                .build();
    }

    private NotificationPreferenceResponse buildPrefsResponse() {
        return NotificationPreferenceResponse.builder()
                .proposalReady(true)
                .proposalReadyEmail(true)
                .stageChanges(true)
                .stageChangesEmail(true)
                .paymentReceipts(true)
                .paymentReceiptsEmail(true)
                .teamMessages(true)
                .productUpdates(false)
                .productUpdatesEmail(false)
                .build();
    }
}
