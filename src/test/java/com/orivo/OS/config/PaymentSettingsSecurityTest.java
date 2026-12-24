package com.orivo.OS.config;

import com.orivo.OS.controller.AdminPaymentSettingsController;
import com.orivo.OS.controller.PaymentSettingsController;
import com.orivo.OS.dto.request.SwiftSettingsRequest;
import com.orivo.OS.dto.response.SwiftSettingsResponse;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.exception.GlobalExceptionHandler;
import com.orivo.OS.service.SwiftSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Access control and request validation of the SWIFT payment settings endpoints (US-130): real
 * {@link SecurityConfig} and controllers, mocked service, no DB.
 *
 * @author Claude Code
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = PaymentSettingsSecurityTest.TestConfig.class)
@TestPropertySource(properties = "app.cors.allowed-origins=http://localhost:5173")
class PaymentSettingsSecurityTest {

    private static final String URL = "/api/payment-settings/swift";
    private static final String ADMIN_URL = "/api/admin/payment-settings/swift";
    private static final String BODY = "{\"beneficiaryName\":\"Orivo\",\"beneficiaryAddress\":\"1 Street\","
            + "\"accountNumber\":\"123\",\"bankName\":\"Bank\",\"bankAddress\":\"2 Street\","
            + "\"swiftCode\":\"abcdvnvx\"}";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private SwiftSettingsService swiftSettingsService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        reset(swiftSettingsService);
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void anonymous_cannotReadOrWrite() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(ADMIN_URL)).andExpect(status().isUnauthorized());
        mockMvc.perform(put(ADMIN_URL).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(swiftSettingsService);
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void customer_cannotUseTheAdminEndpoints() throws Exception {
        mockMvc.perform(get(ADMIN_URL)).andExpect(status().isForbidden());
        mockMvc.perform(put(ADMIN_URL).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());

        verifyNoInteractions(swiftSettingsService);
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void customer_canReadTheDetails() throws Exception {
        when(swiftSettingsService.getForUser()).thenReturn(new SwiftSettingsResponse(false, null));

        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configured").value(false))
                .andExpect(jsonPath("$.data.updatedByName").doesNotExist());
    }

    @Test
    void admin_saveIsPassedOnWithTheirIdAndNormalizedValues() throws Exception {
        UUID adminId = UUID.randomUUID();

        mockMvc.perform(put(ADMIN_URL).with(asAdmin(adminId))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());

        verify(swiftSettingsService).save(eq(new SwiftSettingsRequest("Orivo", "1 Street", "123", "Bank",
                "2 Street", "ABCDVNVX", null, null)), eq(adminId));
    }

    @Test
    void admin_emptyBody_reportsEveryRequiredFieldAtOnce() throws Exception {
        mockMvc.perform(put(ADMIN_URL).with(asAdmin(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"swiftCode\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.fieldErrors.beneficiaryName").value("is required"))
                .andExpect(jsonPath("$.data.fieldErrors.beneficiaryAddress").value("is required"))
                .andExpect(jsonPath("$.data.fieldErrors.accountNumber").value("is required"))
                .andExpect(jsonPath("$.data.fieldErrors.bankName").value("is required"))
                .andExpect(jsonPath("$.data.fieldErrors.bankAddress").value("is required"))
                .andExpect(jsonPath("$.data.fieldErrors.swiftCode").value("is required"));

        verify(swiftSettingsService, never()).save(any(), any());
    }

    @Test
    void admin_tooLongValuesAndBadSwiftCode_areAllRejected() throws Exception {
        String body = BODY.replace("Orivo", "a".repeat(256))
                .replace("1 Street", "a".repeat(501))
                .replace("\"123\"", "\"" + "1".repeat(65) + "\"")
                .replace("abcdvnvx", "ABCDVNVXX")
                .replace("}", ",\"intermediaryBank\":\"" + "a".repeat(501) + "\",\"note\":\"" + "a".repeat(1001)
                        + "\"}");

        mockMvc.perform(put(ADMIN_URL).with(asAdmin(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.fieldErrors.beneficiaryName").exists())
                .andExpect(jsonPath("$.data.fieldErrors.beneficiaryAddress").exists())
                .andExpect(jsonPath("$.data.fieldErrors.accountNumber").exists())
                .andExpect(jsonPath("$.data.fieldErrors.swiftCode").value("must be 8 or 11 letters or digits"))
                .andExpect(jsonPath("$.data.fieldErrors.intermediaryBank").exists())
                .andExpect(jsonPath("$.data.fieldErrors.note").exists());

        verify(swiftSettingsService, never()).save(any(), any());
    }

    private static RequestPostProcessor asAdmin(UUID id) {
        User admin = User.builder().id(id).role(Role.ADMIN).build();
        return authentication(new UsernamePasswordAuthenticationToken(admin, null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, PaymentSettingsController.class, AdminPaymentSettingsController.class,
            GlobalExceptionHandler.class})
    static class TestConfig {
        @Bean
        SwiftSettingsService swiftSettingsService() {
            return mock(SwiftSettingsService.class);
        }

        @Bean
        UserDetailsService userDetailsService() {
            return mock(UserDetailsService.class);
        }

        @Bean
        JwtAuthenticationFilter jwtAuthenticationFilter() {
            return new JwtAuthenticationFilter(mock(AccessTokenAuthenticator.class), securityErrorWriter());
        }

        @Bean
        PasswordEncoder passwordEncoder() {
            return new BCryptPasswordEncoder();
        }

        @Bean
        SecurityErrorWriter securityErrorWriter() {
            return new SecurityErrorWriter(objectMapper());
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }
}
