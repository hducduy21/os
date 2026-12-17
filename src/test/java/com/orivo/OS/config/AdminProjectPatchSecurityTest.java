package com.orivo.OS.config;

import com.orivo.OS.controller.AdminController;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.GlobalExceptionHandler;
import com.orivo.OS.service.AdminService;
import com.orivo.OS.service.ContractService;
import com.orivo.OS.service.InvoiceService;
import com.orivo.OS.service.ProjectService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Access control of {@code PATCH /api/admin/projects/{id}} for the spec lists (US-34): real
 * {@link SecurityConfig} and {@link AdminController}, mocked services, no DB.
 *
 * @author Claude Code
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = AdminProjectPatchSecurityTest.TestConfig.class)
@TestPropertySource(properties = "app.cors.allowed-origins=http://localhost:5173")
class AdminProjectPatchSecurityTest {

    private static final String URL = "/api/admin/projects/" + UUID.randomUUID();
    private static final String BODY = "{\"featureSpecs\":[{\"name\":\"A\"}],\"nonFunctional\":[]}";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ProjectService projectService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        reset(projectService);
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    /** The project owner is a CUSTOMER: the specs are read-only for them. */
    @Test
    @WithMockUser(roles = "CUSTOMER")
    void patchSpecsAsOwnerCustomer_returns403AndUpdatesNothing() throws Exception {
        mockMvc.perform(patch(URL).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(ErrorCode.FORBIDDEN_ACCESS.getMessage()));

        verifyNoInteractions(projectService);
    }

    @Test
    void patchSpecsUnauthenticated_returns401() throws Exception {
        mockMvc.perform(patch(URL).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(projectService);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void patchSpecsAsAdmin_passesListsToService() throws Exception {
        mockMvc.perform(patch(URL).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());

        verify(projectService).updateProject(any(), argThat(r -> r.getFeatureSpecs().size() == 1
                && "A".equals(r.getFeatureSpecs().get(0).getName())
                && r.getNonFunctional().isEmpty()));
    }

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, AdminController.class, GlobalExceptionHandler.class})
    static class TestConfig {
        @Bean
        ProjectService projectService() {
            return mock(ProjectService.class);
        }

        @Bean
        AdminService adminService() {
            return mock(AdminService.class);
        }

        @Bean
        InvoiceService invoiceService() {
            return mock(InvoiceService.class);
        }

        @Bean
        ContractService contractService() {
            return mock(ContractService.class);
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
