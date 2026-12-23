package com.orivo.OS.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orivo.OS.dto.response.AuthResponse;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.exception.GlobalExceptionHandler;
import com.orivo.OS.service.AuthService;
import com.orivo.OS.service.GoogleAuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Bean Validation tests (US-9) for the auth request bodies, run through {@link AuthController} with the real
 * {@link GlobalExceptionHandler} in a standalone MockMvc (no Spring context, no DB).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class AuthRequestValidationTest {

    @Mock
    private AuthService authService;

    @Mock
    private GoogleAuthService googleAuthService;

    @InjectMocks
    private AuthController authController;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(authController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    // ---------------------------------------------------------------- register: password

    @Test
    void register_password7Chars_returns400WithPasswordFieldError() throws Exception {
        JsonNode body = registerExpect400(register("1234567"));

        assertThat(body.at("/data/fieldErrors/password").asText()).isEqualTo("must be between 8 and 72 characters");
        assertThat(body.at("/data/fieldErrors")).hasSize(1);
        verifyNoInteractions(authService);
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 72})
    void register_passwordAtBoundary_isAccepted(int length) throws Exception {
        when(authService.register(any())).thenReturn(AuthResponse.builder().token("t").build());

        mockMvc.perform(postJson("/api/auth/register", register("a".repeat(length))))
                .andExpect(status().isCreated());
        verify(authService).register(any());
    }

    @Test
    void register_password73Chars_returns400() throws Exception {
        JsonNode body = registerExpect400(register("a".repeat(73)));

        assertThat(body.at("/data/fieldErrors/password").asText()).isEqualTo("must be between 8 and 72 characters");
        verifyNoInteractions(authService);
    }

    @Test
    void register_passwordMissingOrBlank_returnsRequiredMessageOnly() throws Exception {
        Map<String, Object> missing = register("x");
        missing.remove("password");
        assertThat(registerExpect400(missing).at("/data/fieldErrors/password").asText()).isEqualTo("is required");

        // blank 3 chars violates both NotBlank and Size(min): required wins
        assertThat(registerExpect400(register("   ")).at("/data/fieldErrors/password").asText())
                .isEqualTo("is required");
    }

    @Test
    void register_multiByteAbove72Bytes_within72Chars_passesValidationAndServiceMapsTo400() throws Exception {
        // 40 chars x 3 bytes = 120 bytes: valid for Bean Validation (length-based), BCrypt rejects it in the service
        String password = "€".repeat(40);
        when(authService.register(any())).thenThrow(new FieldValidationException("password", "must be at most 72 bytes"));

        mockMvc.perform(postJson("/api/auth/register", register(password)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.data.fieldErrors.password").value("must be at most 72 bytes"));
    }

    // ---------------------------------------------------------------- register: other fields

    @Test
    void register_validInput_returns200() throws Exception {
        when(authService.register(any())).thenReturn(AuthResponse.builder().token("t").build());

        mockMvc.perform(postJson("/api/auth/register", register("password1")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void register_requiredFieldsMissing_listsEmailPasswordFullName() throws Exception {
        MvcResult result = mockMvc.perform(postJson("/api/auth/register", new HashMap<>()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andReturn();
        JsonNode errors = json(result).at("/data/fieldErrors");

        assertThat(errors.fieldNames()).toIterable().containsExactlyInAnyOrder("email", "password", "fullName");
        assertThat(errors.at("/email").asText()).isEqualTo("is required");
        assertThat(errors.at("/password").asText()).isEqualTo("is required");
        assertThat(errors.at("/fullName").asText()).isEqualTo("is required");
    }

    @Test
    void register_blankFullName_returns400() throws Exception {
        Map<String, Object> req = register("password1");
        req.put("fullName", "   ");

        assertThat(registerExpect400(req).at("/data/fieldErrors/fullName").asText()).isEqualTo("is required");
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-an-email", "a@", "@b.com", "a b@c.com", "a@b", "user@localhost"})
    void register_invalidEmail_returns400(String email) throws Exception {
        Map<String, Object> req = register("password1");
        req.put("email", email);

        assertThat(registerExpect400(req).at("/data/fieldErrors/email").asText())
                .isEqualTo("must be a valid email address");
    }

    @Test
    void register_shortestEmailWithDomainDot_isAccepted() throws Exception {
        when(authService.register(any())).thenReturn(AuthResponse.builder().token("t").build());
        Map<String, Object> req = register("password1");
        req.put("email", "a@b.co");

        mockMvc.perform(postJson("/api/auth/register", req)).andExpect(status().isCreated());
    }

    @Test
    void login_emailWithoutDomainDot_isNotRejectedByValidation() throws Exception {
        when(authService.login(any(), any())).thenReturn(AuthResponse.builder().token("t").build());

        mockMvc.perform(postJson("/api/auth/login", login("a@b", "password1"))).andExpect(status().isOk());
    }

    @Test
    void register_email255Accepted_256Rejected() throws Exception {
        when(authService.register(any())).thenReturn(AuthResponse.builder().token("t").build());
        Map<String, Object> req = register("password1");
        req.put("email", emailOfLength(255));
        mockMvc.perform(postJson("/api/auth/register", req)).andExpect(status().isCreated());

        req.put("email", emailOfLength(256));
        assertThat(registerExpect400(req).at("/data/fieldErrors/email").asText())
                .isEqualTo("must be at most 255 characters");
    }

    /** A syntactically valid address (local part 64, labels 63) of exactly the given length. */
    private static String emailOfLength(int length) {
        String prefix = "l".repeat(64) + "@" + "a".repeat(63) + "." + "b".repeat(63) + ".";
        int rest = length - prefix.length() - ".com".length();
        return prefix + "c".repeat(rest) + ".com";
    }

    @Test
    void register_textFields255Accepted_256Rejected() throws Exception {
        when(authService.register(any())).thenReturn(AuthResponse.builder().token("t").build());
        Map<String, Object> ok = register("password1");
        ok.put("fullName", "n".repeat(255));
        ok.put("companyName", "c".repeat(255));
        mockMvc.perform(postJson("/api/auth/register", ok)).andExpect(status().isCreated());

        Map<String, Object> bad = register("password1");
        bad.put("fullName", "n".repeat(256));
        bad.put("companyName", "c".repeat(256));
        JsonNode errors = registerExpect400(bad).at("/data/fieldErrors");

        assertThat(errors.fieldNames()).toIterable().containsExactlyInAnyOrder("fullName", "companyName");
        assertThat(errors.at("/fullName").asText()).isEqualTo("must be at most 255 characters");
        assertThat(errors.at("/companyName").asText()).isEqualTo("must be at most 255 characters");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0912345678", "+84 912 345 678", "091.234.5678", "091-234-5678", "12345678", "+8412345678901234567"})
    void register_validOrEmptyPhone_isAccepted(String phone) throws Exception {
        when(authService.register(any())).thenReturn(AuthResponse.builder().token("t").build());
        Map<String, Object> req = register("password1");
        req.put("phone", phone);

        mockMvc.perform(postJson("/api/auth/register", req)).andExpect(status().isCreated());
    }

    @Test
    void register_phoneOmittedOrNull_isAccepted() throws Exception {
        when(authService.register(any())).thenReturn(AuthResponse.builder().token("t").build());
        Map<String, Object> req = register("password1");
        req.put("phone", null);

        mockMvc.perform(postJson("/api/auth/register", req)).andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1234567", "abcdefghij", "12345678a", "++84912345678", "123 456 78 <script>"})
    void register_malformedPhone_returns400WithFixedMessage(String phone) throws Exception {
        Map<String, Object> req = register("password1");
        req.put("phone", phone);

        String message = registerExpect400(req).at("/data/fieldErrors/phone").asText();
        assertThat(message).isEqualTo(
                "must be 8 to 20 digits, spaces, dots or hyphens, optionally starting with +");
    }

    @Test
    void register_phoneOver20Chars_returns400OneMessage() throws Exception {
        Map<String, Object> req = register("password1");
        req.put("phone", "1".repeat(21));

        JsonNode errors = registerExpect400(req).at("/data/fieldErrors");

        assertThat(errors.at("/phone").isTextual()).isTrue();
        assertThat(errors).hasSize(1);
    }

    @Test
    void register_errorBody_neverEchoesRejectedValuesOrStackTrace() throws Exception {
        Map<String, Object> req = register("short7!");
        req.put("email", "secret-bad-email");
        req.put("fullName", "n".repeat(300));
        req.put("phone", "SECRET-PHONE");
        req.put("companyName", "c".repeat(300));

        MvcResult result = mockMvc.perform(postJson("/api/auth/register", req))
                .andExpect(status().isBadRequest()).andReturn();
        String raw = result.getResponse().getContentAsString();
        JsonNode errors = json(result).at("/data/fieldErrors");

        assertThat(errors.fieldNames()).toIterable()
                .containsExactlyInAnyOrder("email", "password", "fullName", "phone", "companyName");
        assertThat(raw).doesNotContain("secret-bad-email", "short7!", "SECRET-PHONE", "nnnnnnnnnn", "cccccccccc")
                .doesNotContain("Exception", "at com.orivo", "rejectedValue");
    }

    // ---------------------------------------------------------------- login

    @ParameterizedTest
    @ValueSource(ints = {1, 6, 7, 72})
    void login_shortOrMaxPassword_reachesAuthService(int length) throws Exception {
        when(authService.login(any(), any())).thenReturn(AuthResponse.builder().token("t").build());

        mockMvc.perform(postJson("/api/auth/login", login("user@example.com", "p".repeat(length))))
                .andExpect(status().isOk());
        verify(authService).login(any(), any());
    }

    @Test
    void login_password73Chars_returns400WithFixedMessage() throws Exception {
        mockMvc.perform(postJson("/api/auth/login", login("user@example.com", "p".repeat(73))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.data.fieldErrors.password").value("must be at most 72 characters"));
        verify(authService, never()).login(any(), any());
    }

    @Test
    void login_serviceRejectsOversizedPasswordWith401() throws Exception {
        // multi-byte password within 72 characters but over 72 bytes: reaches the service, which answers 401
        when(authService.login(any(), any())).thenThrow(new AppException(ErrorCode.INVALID_CREDENTIALS));

        mockMvc.perform(postJson("/api/auth/login", login("user@example.com", "€".repeat(40))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void login_missingEmailAndPassword_returns400BothRequired() throws Exception {
        MvcResult result = mockMvc.perform(postJson("/api/auth/login", new HashMap<>()))
                .andExpect(status().isBadRequest()).andReturn();
        JsonNode errors = json(result).at("/data/fieldErrors");

        assertThat(errors.fieldNames()).toIterable().containsExactlyInAnyOrder("email", "password");
        assertThat(errors.at("/email").asText()).isEqualTo("is required");
        assertThat(errors.at("/password").asText()).isEqualTo("is required");
    }

    @Test
    void login_email256Chars_returns400() throws Exception {
        mockMvc.perform(postJson("/api/auth/login", login("e".repeat(256), "password")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.fieldErrors.email").value("must be at most 255 characters"));
    }

    // ---------------------------------------------------------------- refresh / logout / google

    @ParameterizedTest
    @ValueSource(strings = {"/api/auth/refresh", "/api/auth/logout"})
    void refreshAndLogout_missingOrBlankToken_returns400(String url) throws Exception {
        mockMvc.perform(postJson(url, new HashMap<>()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.data.fieldErrors.refreshToken").value("is required"));
        mockMvc.perform(postJson(url, Map.of("refreshToken", "  ")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.fieldErrors.refreshToken").value("is required"));
        verifyNoInteractions(authService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/auth/refresh", "/api/auth/logout"})
    void refreshAndLogout_token4096Accepted_4097Rejected(String url) throws Exception {
        mockMvc.perform(postJson(url, Map.of("refreshToken", "t".repeat(4096))))
                .andExpect(status().isOk());
        mockMvc.perform(postJson(url, Map.of("refreshToken", "t".repeat(4097))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.fieldErrors.refreshToken").value("must be at most 4096 characters"));
    }

    @Test
    void google_missingCodeAndRedirectUri_returns400() throws Exception {
        MvcResult result = mockMvc.perform(postJson("/api/auth/google", new HashMap<>()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR")).andReturn();

        assertThat(json(result).at("/data/fieldErrors").fieldNames()).toIterable()
                .containsExactlyInAnyOrder("code", "redirectUri");
        verifyNoInteractions(googleAuthService);
    }

    @Test
    void google_valuesAt2048Accepted_2049Rejected() throws Exception {
        when(googleAuthService.googleAuth(any())).thenReturn(AuthResponse.builder().token("t").build());
        mockMvc.perform(postJson("/api/auth/google", Map.of("code", "c".repeat(2048), "redirectUri", "u".repeat(2048))))
                .andExpect(status().isOk());

        mockMvc.perform(postJson("/api/auth/google", Map.of("code", "c".repeat(2049), "redirectUri", "u".repeat(2049))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.fieldErrors.code").value("must be at most 2048 characters"))
                .andExpect(jsonPath("$.data.fieldErrors.redirectUri").value("must be at most 2048 characters"));
    }

    // ---------------------------------------------------------------- register: consent (BUG-081/082)

    @ParameterizedTest
    @ValueSource(strings = {"null", "\"true\"", "1", "\"yes\"", "{}"})
    void register_nonBooleanOrNullConsent_returns400PrivacyPolicyNotAccepted(String consent) throws Exception {
        when(authService.register(any())).thenAnswer(inv -> {
            com.orivo.OS.dto.request.RegisterRequest request = inv.getArgument(0);
            if (!request.isPrivacyPolicyAccepted()) {
                throw new AppException(ErrorCode.PRIVACY_POLICY_NOT_ACCEPTED);
            }
            return AuthResponse.builder().token("t").build();
        });
        String body = objectMapper.writeValueAsString(register("password123"))
                .replace("\"privacyPolicyAccepted\":true", "\"privacyPolicyAccepted\":" + consent);

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRIVACY_POLICY_NOT_ACCEPTED"));
        verify(authService).register(any());
    }

    @Test
    void register_booleanTrueConsent_returns201() throws Exception {
        when(authService.register(any())).thenReturn(AuthResponse.builder().token("t").build());

        mockMvc.perform(postJson("/api/auth/register", register("password123")))
                .andExpect(status().isCreated());
        verify(authService).register(org.mockito.ArgumentMatchers.argThat(
                com.orivo.OS.dto.request.RegisterRequest::isPrivacyPolicyAccepted));
    }

    // ---------------------------------------------------------------- helpers

    private Map<String, Object> register(String password) {
        Map<String, Object> req = new HashMap<>();
        req.put("email", "user@example.com");
        req.put("password", password);
        req.put("fullName", "Test User");
        req.put("phone", "0912345678");
        req.put("companyName", "Test Corp");
        req.put("privacyPolicyAccepted", true);
        return req;
    }

    private Map<String, Object> login(String email, String password) {
        Map<String, Object> req = new HashMap<>();
        req.put("email", email);
        req.put("password", password);
        return req;
    }

    private JsonNode registerExpect400(Map<String, Object> req) throws Exception {
        MvcResult result = mockMvc.perform(postJson("/api/auth/register", req))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andReturn();
        return json(result);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder postJson(String url, Object body)
            throws Exception {
        return post(url).contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    // ---------------------------------------------------------------- country and language (US-126)

    @Test
    void register_unknownCountryAndLanguage_returns400FieldErrors() throws Exception {
        Map<String, Object> body = register("password1");
        body.put("country", "US");
        body.put("language", "fr");

        JsonNode response = registerExpect400(body);

        assertThat(response.at("/data/fieldErrors/country").asText()).isEqualTo("must be one of: VIETNAM, GLOBAL");
        assertThat(response.at("/data/fieldErrors/language").asText()).isEqualTo("must be one of: vi, en");
        verifyNoInteractions(authService);
    }

    @Test
    void google_unknownCountry_returns400FieldError() throws Exception {
        mockMvc.perform(postJson("/api/auth/google",
                        Map.of("code", "c", "redirectUri", "http://localhost/callback", "country", "global")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.data.fieldErrors.country").value("must be one of: VIETNAM, GLOBAL"));
        verifyNoInteractions(googleAuthService);
    }
}
