package com.orivo.OS.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orivo.OS.dto.request.NotificationPreferenceRequest;
import com.orivo.OS.dto.request.PrivacyPolicyConsentRequest;
import com.orivo.OS.dto.request.UpdateProfileRequest;
import com.orivo.OS.dto.response.NotificationPreferenceResponse;
import com.orivo.OS.dto.response.UserProfileResponse;
import com.orivo.OS.exception.GlobalExceptionHandler;
import com.orivo.OS.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Bean Validation tests (US-9) for the user profile and consent request bodies, run through
 * {@link UserController} with the real {@link GlobalExceptionHandler} in a standalone MockMvc (no Spring
 * context, no DB).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class UserRequestValidationTest {

    private static final String PHONE_MESSAGE =
            "must be 8 to 20 digits, spaces, dots or hyphens, optionally starting with +";

    @Mock
    private UserService userService;

    @InjectMocks
    private UserController userController;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(userController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    // ---------------------------------------------------------------- PUT /me: fullName

    @Test
    void updateProfile_fullNameNullOrOmitted_isAccepted() throws Exception {
        when(userService.updateProfile(any())).thenReturn(new UserProfileResponse());
        Map<String, Object> req = new HashMap<>();
        req.put("fullName", null);

        mockMvc.perform(putJson(req)).andExpect(status().isOk());
        mockMvc.perform(putJson(new HashMap<>())).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", "\t", "\n \t"})
    void updateProfile_blankFullName_returns400(String fullName) throws Exception {
        JsonNode body = expect400(Map.of("fullName", fullName));

        assertThat(body.at("/data/fieldErrors/fullName").asText()).isEqualTo("must not be blank");
        assertThat(body.at("/data/fieldErrors")).hasSize(1);
        verifyNoInteractions(userService);
    }

    @Test
    void updateProfile_fullName255Accepted_256Rejected() throws Exception {
        when(userService.updateProfile(any())).thenReturn(new UserProfileResponse());
        mockMvc.perform(putJson(Map.of("fullName", "n".repeat(255)))).andExpect(status().isOk());

        JsonNode body = expect400(Map.of("fullName", "n".repeat(256)));
        assertThat(body.at("/data/fieldErrors/fullName").asText()).isEqualTo("must be at most 255 characters");
    }

    // ---------------------------------------------------------------- PUT /me: companyName, displayTitle

    @ParameterizedTest
    @ValueSource(strings = {"companyName", "displayTitle"})
    void updateProfile_optionalText255Accepted_256Rejected(String field) throws Exception {
        when(userService.updateProfile(any())).thenReturn(new UserProfileResponse());
        mockMvc.perform(putJson(Map.of(field, "x".repeat(255)))).andExpect(status().isOk());

        JsonNode body = expect400(Map.of(field, "x".repeat(256)));
        assertThat(body.at("/data/fieldErrors/" + field).asText()).isEqualTo("must be at most 255 characters");
        assertThat(body.at("/data/fieldErrors")).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"companyName", "displayTitle"})
    void updateProfile_optionalTextNullOrBlank_isAccepted(String field) throws Exception {
        when(userService.updateProfile(any())).thenReturn(new UserProfileResponse());
        Map<String, Object> nullValue = new HashMap<>();
        nullValue.put(field, null);

        mockMvc.perform(putJson(nullValue)).andExpect(status().isOk());
        mockMvc.perform(putJson(Map.of(field, ""))).andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- PUT /me: phone

    @ParameterizedTest
    @ValueSource(strings = {"", "0912345678", "+84 912 345 678", "091.234.5678", "091-234-5678", "12345678"})
    void updateProfile_validOrEmptyPhone_isAccepted(String phone) throws Exception {
        when(userService.updateProfile(any())).thenReturn(new UserProfileResponse());

        mockMvc.perform(putJson(Map.of("phone", phone))).andExpect(status().isOk());
    }

    @Test
    void updateProfile_phoneNull_isAccepted() throws Exception {
        when(userService.updateProfile(any())).thenReturn(new UserProfileResponse());
        Map<String, Object> req = new HashMap<>();
        req.put("phone", null);

        mockMvc.perform(putJson(req)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1234567", "abcdefghij", "12345678a", "++84912345678", "123 456 78 <script>"})
    void updateProfile_malformedPhone_returns400WithFixedMessage(String phone) throws Exception {
        JsonNode body = expect400(Map.of("phone", phone));

        assertThat(body.at("/data/fieldErrors/phone").asText()).isEqualTo(PHONE_MESSAGE);
        verifyNoInteractions(userService);
    }

    @Test
    void updateProfile_phoneOver20Chars_returns400() throws Exception {
        JsonNode errors = expect400(Map.of("phone", "1".repeat(21))).at("/data/fieldErrors");

        assertThat(errors.fieldNames()).toIterable().containsExactly("phone");
        assertThat(errors.at("/phone").isTextual()).isTrue();
    }

    @Test
    void updateProfile_phone20CharsAccepted() throws Exception {
        when(userService.updateProfile(any())).thenReturn(new UserProfileResponse());

        mockMvc.perform(putJson(Map.of("phone", "1".repeat(20)))).andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- PUT /me: combined / valid / no echo

    @Test
    void updateProfile_multipleViolations_listsEachFieldAndDoesNotEchoValues() throws Exception {
        Map<String, Object> req = new HashMap<>();
        req.put("fullName", "   ");
        req.put("phone", "SECRET-PHONE");
        req.put("companyName", "c".repeat(300));
        req.put("displayTitle", "d".repeat(300));

        MvcResult result = mockMvc.perform(putJson(req)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andReturn();
        String raw = result.getResponse().getContentAsString();

        assertThat(json(result).at("/data/fieldErrors").fieldNames()).toIterable()
                .containsExactlyInAnyOrder("fullName", "phone", "companyName", "displayTitle");
        assertThat(raw).doesNotContain("SECRET-PHONE", "cccccccccc", "dddddddddd")
                .doesNotContain("Exception", "at com.orivo", "rejectedValue");
    }

    @Test
    void updateProfile_validBody_reachesServiceUnchanged() throws Exception {
        when(userService.updateProfile(any())).thenReturn(new UserProfileResponse());
        Map<String, Object> req = new HashMap<>();
        req.put("fullName", "New Name");
        req.put("phone", "+84 912 345 678");
        req.put("companyName", "ACME");
        req.put("displayTitle", "CTO");

        mockMvc.perform(putJson(req))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Profile updated successfully"));

        ArgumentCaptor<UpdateProfileRequest> captor = ArgumentCaptor.forClass(UpdateProfileRequest.class);
        verify(userService).updateProfile(captor.capture());
        assertThat(captor.getValue().getFullName()).isEqualTo("New Name");
        assertThat(captor.getValue().getPhone()).isEqualTo("+84 912 345 678");
        assertThat(captor.getValue().getCompanyName()).isEqualTo("ACME");
        assertThat(captor.getValue().getDisplayTitle()).isEqualTo("CTO");
    }

    // ---------------------------------------------------------------- PATCH /me/privacy-policy-consent

    @Test
    void consent_missingAccepted_returns400() throws Exception {
        JsonNode body = expectConsent400("{}");

        assertThat(body.at("/data/fieldErrors/accepted").asText()).isEqualTo("is required");
        verifyNoInteractions(userService);
    }

    @Test
    void consent_nullAccepted_returns400() throws Exception {
        JsonNode body = expectConsent400("{\"accepted\":null}");

        assertThat(body.at("/data/fieldErrors/accepted").asText()).isEqualTo("is required");
        verifyNoInteractions(userService);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void consent_trueOrFalse_reachesServiceUnchanged(boolean accepted) throws Exception {
        when(userService.updatePrivacyPolicyConsent(any())).thenReturn(new UserProfileResponse());

        mockMvc.perform(patch("/api/users/me/privacy-policy-consent")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"accepted\":" + accepted + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Privacy policy consent updated successfully"));

        ArgumentCaptor<PrivacyPolicyConsentRequest> captor = ArgumentCaptor.forClass(PrivacyPolicyConsentRequest.class);
        verify(userService).updatePrivacyPolicyConsent(captor.capture());
        assertThat(captor.getValue().getAccepted()).isEqualTo(accepted);
    }

    // ---------------------------------------------------------------- unchanged endpoints

    @Test
    void notificationPreferences_booleansOnly_noValidationRule() throws Exception {
        when(userService.updateNotificationPreferences(any())).thenReturn(new NotificationPreferenceResponse());

        mockMvc.perform(put("/api/users/me/notification-preferences")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stageChanges\":true,\"productUpdates\":true}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/users/me/notification-preferences")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- PUT notification-preferences: emailLanguage (US-50)

    // ---------------------------------------------------------------- PUT notification-preferences: teamMessagesEmail (US-57)

    @Test
    void notificationPreferences_teamMessagesEmailAbsentOrNull_reachesServiceAsNull() throws Exception {
        when(userService.updateNotificationPreferences(any())).thenReturn(new NotificationPreferenceResponse());

        mockMvc.perform(put("/api/users/me/notification-preferences")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"teamMessages\":true}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/users/me/notification-preferences")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"teamMessagesEmail\":null}"))
                .andExpect(status().isOk());

        ArgumentCaptor<NotificationPreferenceRequest> captor =
                ArgumentCaptor.forClass(NotificationPreferenceRequest.class);
        verify(userService, org.mockito.Mockito.times(2)).updateNotificationPreferences(captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(r -> assertThat(r.getTeamMessagesEmail()).isNull());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void notificationPreferences_teamMessagesEmailValue_reachesService(boolean value) throws Exception {
        when(userService.updateNotificationPreferences(any())).thenReturn(new NotificationPreferenceResponse());

        mockMvc.perform(put("/api/users/me/notification-preferences")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"teamMessagesEmail\":" + value + "}"))
                .andExpect(status().isOk());

        ArgumentCaptor<NotificationPreferenceRequest> captor =
                ArgumentCaptor.forClass(NotificationPreferenceRequest.class);
        verify(userService).updateNotificationPreferences(captor.capture());
        assertThat(captor.getValue().getTeamMessagesEmail()).isEqualTo(value);
    }

    @Test
    void notificationPreferences_teamMessagesEmailInResponse() throws Exception {
        NotificationPreferenceResponse response = NotificationPreferenceResponse.builder()
                .teamMessagesEmail(true).build();
        when(userService.updateNotificationPreferences(any())).thenReturn(response);

        mockMvc.perform(put("/api/users/me/notification-preferences")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.data.teamMessagesEmail").value(true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"vi", "en"})
    void notificationPreferences_supportedLanguage_reachesService(String code) throws Exception {
        when(userService.updateNotificationPreferences(any())).thenReturn(new NotificationPreferenceResponse());

        mockMvc.perform(put("/api/users/me/notification-preferences")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"emailLanguage\":\"" + code + "\"}"))
                .andExpect(status().isOk());

        ArgumentCaptor<NotificationPreferenceRequest> captor =
                ArgumentCaptor.forClass(NotificationPreferenceRequest.class);
        verify(userService).updateNotificationPreferences(captor.capture());
        assertThat(captor.getValue().getEmailLanguage()).isEqualTo(code);
    }

    @Test
    void notificationPreferences_nullLanguage_isAccepted() throws Exception {
        when(userService.updateNotificationPreferences(any())).thenReturn(new NotificationPreferenceResponse());

        mockMvc.perform(put("/api/users/me/notification-preferences")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"emailLanguage\":null}"))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "fr", "VI", "En", "vi-VN", "vi "})
    void notificationPreferences_unsupportedLanguage_returns400(String code) throws Exception {
        MvcResult result = mockMvc.perform(put("/api/users/me/notification-preferences")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("emailLanguage", code))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andReturn();

        assertThat(json(result).at("/data/fieldErrors/emailLanguage").asText()).isEqualTo("must be one of: vi, en");
        verifyNoInteractions(userService);
    }

    @Test
    void avatarUpload_multipartUnchanged_reachesService() throws Exception {
        when(userService.uploadAvatar(any())).thenReturn(new UserProfileResponse());
        MockMultipartFile file = new MockMultipartFile("file", "a.png", "image/png", new byte[]{1, 2, 3});

        mockMvc.perform(multipart("/api/users/me/avatar").file(file))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Avatar uploaded successfully"));
        verify(userService).uploadAvatar(any());
    }

    // ---------------------------------------------------------------- helpers

    private MockHttpServletRequestBuilder putJson(Object body) throws Exception {
        return put("/api/users/me").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
    }

    private JsonNode expect400(Object body) throws Exception {
        MvcResult result = mockMvc.perform(putJson(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andReturn();
        return json(result);
    }

    private JsonNode expectConsent400(String content) throws Exception {
        MvcResult result = mockMvc.perform(patch("/api/users/me/privacy-policy-consent")
                        .contentType(MediaType.APPLICATION_JSON).content(content))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andReturn();
        return json(result);
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
