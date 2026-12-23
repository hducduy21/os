package com.orivo.OS.config;

import com.orivo.OS.controller.AdminPeriodInvoiceController;
import com.orivo.OS.dto.response.InvoiceResponse;
import com.orivo.OS.dto.response.PeriodOverlapData;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.exception.GlobalExceptionHandler;
import com.orivo.OS.exception.PeriodOverlapException;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.ChatChannelMemberRepository;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.repository.NotificationRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.service.InvoiceService;
import com.orivo.OS.service.PeriodInvoiceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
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

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Access control and HTTP mapping of the period invoice endpoints (US-140): real {@link SecurityConfig} and
 * {@link AdminPeriodInvoiceController}, mocked services, no DB.
 *
 * @author Claude Code
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = PeriodInvoiceSecurityTest.TestConfig.class)
@TestPropertySource(properties = "app.cors.allowed-origins=http://localhost:5173")
class PeriodInvoiceSecurityTest {

    private static final UUID ID = UUID.randomUUID();
    private static final String CREATE = "/api/admin/projects/" + ID + "/period-invoices";
    private static final String VOID = "/api/admin/invoices/" + ID + "/void";
    private static final String BODY = "{\"reason\":\"Wrong points\"}";

    private final User customer = user(Role.CUSTOMER);
    private final User admin = user(Role.ADMIN);

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private PeriodInvoiceService periodInvoiceService;
    @Autowired
    private InvoiceService invoiceService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        reset(periodInvoiceService, invoiceService);
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void endpoints_customer403_anonymous401(boolean create) throws Exception {
        String url = create ? CREATE : VOID;

        mockMvc.perform(post(url).with(as(customer)).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(periodInvoiceService, invoiceService);
    }

    @Test
    void create_admin_returnsTheInvoice() throws Exception {
        UUID invoiceId = UUID.randomUUID();
        when(periodInvoiceService.create(org.mockito.ArgumentMatchers.eq(ID),
                org.mockito.ArgumentMatchers.eq(admin.getId()), any())).thenReturn(invoiceId);
        when(invoiceService.getInvoiceById(invoiceId))
                .thenReturn(InvoiceResponse.builder().id(invoiceId).build());

        mockMvc.perform(post(CREATE).with(as(admin)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(invoiceId.toString()));
    }

    @Test
    void create_overlap_is409WithTheOverlappingInvoices() throws Exception {
        when(periodInvoiceService.create(any(), any(), any())).thenThrow(new PeriodOverlapException(
                new PeriodOverlapData(List.of(new PeriodOverlapData.OverlappingInvoice("INV-2026-0009",
                        LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 15))))));

        mockMvc.perform(post(CREATE).with(as(admin)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PERIOD_OVERLAP"))
                .andExpect(jsonPath("$.data.invoices[0].invoiceNumber").value("INV-2026-0009"));
    }

    @Test
    void void_admin_passesTheReason() throws Exception {
        when(invoiceService.getInvoiceById(ID)).thenReturn(InvoiceResponse.builder().id(ID).build());

        mockMvc.perform(post(VOID).with(as(admin)).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());

        verify(periodInvoiceService).voidInvoice(ID, admin.getId(), "Wrong points");
    }

    @Test
    void void_blankReason_is400() throws Exception {
        mockMvc.perform(post(VOID).with(as(admin)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\" \"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(periodInvoiceService);
    }

    private static RequestPostProcessor as(User user) {
        return authentication(new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
    }

    private static User user(Role role) {
        User user = User.builder().email(UUID.randomUUID() + "@example.com").role(role).build();
        user.setId(UUID.randomUUID());
        return user;
    }

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, AdminPeriodInvoiceController.class, GlobalExceptionHandler.class,
            ResourceAccess.class})
    static class TestConfig {
        @Bean
        PeriodInvoiceService periodInvoiceService() {
            return mock(PeriodInvoiceService.class);
        }

        @Bean
        InvoiceService invoiceService() {
            return mock(InvoiceService.class);
        }

        @Bean
        ProjectRepository projectRepository() {
            return mock(ProjectRepository.class);
        }

        @Bean
        InvoiceRepository invoiceRepository() {
            return mock(InvoiceRepository.class);
        }

        @Bean
        ChatChannelMemberRepository chatChannelMemberRepository() {
            return mock(ChatChannelMemberRepository.class);
        }

        @Bean
        ChangeRequestRepository changeRequestRepository() {
            return mock(ChangeRequestRepository.class);
        }

        @Bean
        NotificationRepository notificationRepository() {
            return mock(NotificationRepository.class);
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
