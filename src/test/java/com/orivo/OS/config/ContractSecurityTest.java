package com.orivo.OS.config;

import com.orivo.OS.dto.response.SignCodeResponse;
import com.orivo.OS.exception.RateLimitedException;
import com.orivo.OS.exception.SignCodeInvalidException;
import com.orivo.OS.service.ClientInfo;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.time.Instant;
import com.orivo.OS.controller.AdminController;
import com.orivo.OS.controller.ContractController;
import com.orivo.OS.dto.response.ProjectDetailResponse;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.GlobalExceptionHandler;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.ChatChannelMemberRepository;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.repository.NotificationRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.service.ContractService;
import com.orivo.OS.service.ContractSigningTx;
import com.orivo.OS.service.ProjectService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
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

import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Access control and HTTP mapping of {@code /api/projects/{id}/contract} (US-38): real {@link SecurityConfig},
 * {@link ResourceAccess} and {@link ContractController}, mocked services and repositories, no DB.
 *
 * @author Claude Code
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = ContractSecurityTest.TestConfig.class)
@TestPropertySource(properties = "app.cors.allowed-origins=http://localhost:5173")
class ContractSecurityTest {

    private static final UUID ID = UUID.randomUUID();
    private static final String URL = "/api/projects/" + ID + "/contract";
    private static final String REGENERATE = URL + "/regenerate";
    private static final String BODY = "{\"name\":\"A\",\"idType\":\"CCCD\",\"idNumber\":\"012345678901\","
            + "\"phone\":\"0901234567\",\"email\":\"a@example.com\",\"address\":\"Ha Noi\"}";

    private final User owner = user(Role.CUSTOMER);
    private final User other = user(Role.CUSTOMER);
    private final User admin = user(Role.ADMIN);

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private ContractService contractService;
    @Autowired
    private ProjectService projectService;
    @Autowired
    private ProjectRepository projectRepository;
    @Autowired
    private ContractSigningTx contractSigningTx;
    @Autowired
    private com.orivo.OS.service.ContractDocumentService documentService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        reset(contractService, projectService, projectRepository, contractSigningTx, documentService);
        when(projectRepository.findById(ID))
                .thenReturn(Optional.of(Project.builder().id(ID).customer(owner).build()));
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void documents_ownerAndAdminAllowed_otherCustomer403_anonymous401() throws Exception {
        String url = "/api/projects/" + ID + "/contract-documents";
        mockMvc.perform(get(url).with(as(other))).andExpect(status().isForbidden());
        mockMvc.perform(get(url)).andExpect(status().isUnauthorized());
        verifyNoInteractions(documentService);
        when(documentService.list(ID)).thenReturn(java.util.List.of());

        for (User caller : new User[]{owner, admin}) {
            mockMvc.perform(get(url).with(as(caller)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data").isEmpty());
        }
    }

    @Test
    void documents_unknownProject_admin404_customer403() throws Exception {
        UUID unknown = UUID.randomUUID();
        String url = "/api/projects/" + unknown + "/contract-documents";
        when(documentService.list(unknown)).thenThrow(new AppException(ErrorCode.PROJECT_NOT_FOUND));

        mockMvc.perform(get(url).with(as(owner))).andExpect(status().isForbidden());
        mockMvc.perform(get(url).with(as(admin)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PROJECT_NOT_FOUND"));
    }

    @Test
    void view_ownerAndAdmin_getInlinePdf() throws Exception {
        byte[] pdf = {1, 2, 3};
        when(contractService.getContractPdf(ID))
                .thenReturn(new ContractService.ContractFile(pdf, "FP-2026-0001.pdf"));

        for (User caller : new User[]{owner, admin}) {
            mockMvc.perform(get(URL).with(as(caller)))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                    .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                            "inline; filename=\"FP-2026-0001.pdf\""))
                    .andExpect(content().bytes(pdf));
        }
    }

    @Test
    void view_downloadTrue_ownerAndAdmin_getAttachmentNoStore() throws Exception {
        byte[] pdf = {1, 2, 3};
        when(contractService.getContractPdf(ID))
                .thenReturn(new ContractService.ContractFile(pdf, "FP-2026-0001.pdf"));

        for (User caller : new User[]{owner, admin}) {
            mockMvc.perform(get(URL).param("download", "true").with(as(caller)))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                    .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"FP-2026-0001.pdf\""))
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                    .andExpect(content().bytes(pdf));
        }
    }

    @Test
    void view_downloadFalse_staysInline() throws Exception {
        when(contractService.getContractPdf(ID))
                .thenReturn(new ContractService.ContractFile(new byte[]{1}, "FP-2026-0001.pdf"));

        mockMvc.perform(get(URL).param("download", "false").with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"FP-2026-0001.pdf\""));
    }

    @Test
    void view_downloadNotBoolean_returns400InvalidRequestParameter() throws Exception {
        mockMvc.perform(get(URL).param("download", "maybe").with(as(owner)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST_PARAMETER"));

        verifyNoInteractions(contractService);
    }

    @Test
    void view_downloadTrue_otherCustomer403_anonymous401_noContract404() throws Exception {
        mockMvc.perform(get(URL).param("download", "true").with(as(other))).andExpect(status().isForbidden());
        mockMvc.perform(get(URL).param("download", "true")).andExpect(status().isUnauthorized());
        verifyNoInteractions(contractService);

        when(contractService.getContractPdf(ID)).thenThrow(new AppException(ErrorCode.CONTRACT_NOT_FOUND));
        mockMvc.perform(get(URL).param("download", "true").with(as(owner)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CONTRACT_NOT_FOUND"));
    }

    @Test
    void view_otherCustomer_returns403() throws Exception {
        mockMvc.perform(get(URL).with(as(other)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(ErrorCode.FORBIDDEN_ACCESS.getMessage()));

        verifyNoInteractions(contractService);
    }

    @Test
    void view_anonymous_returns401() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());

        verifyNoInteractions(contractService);
    }

    @Test
    void view_noContract_returns404() throws Exception {
        when(contractService.getContractPdf(ID)).thenThrow(new AppException(ErrorCode.CONTRACT_NOT_FOUND));

        mockMvc.perform(get(URL).with(as(owner)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(ErrorCode.CONTRACT_NOT_FOUND.getMessage()));
    }

    @Test
    void regenerate_owner_returnsProjectDetail() throws Exception {
        when(projectService.getProjectById(ID)).thenReturn(ProjectDetailResponse.builder().id(ID).build());

        mockMvc.perform(regenerate(BODY).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(ID.toString()));

        verify(contractService).regenerate(eq(ID), eq(owner.getId()),
                argThat(info -> "012345678901".equals(info.getIdNumber())));
    }

    @Test
    void regenerate_adminAndOtherCustomer_return403() throws Exception {
        for (User caller : new User[]{admin, other}) {
            mockMvc.perform(regenerate(BODY).with(as(caller))).andExpect(status().isForbidden());
        }

        verifyNoInteractions(contractService, projectService);
    }

    @Test
    void regenerate_anonymous_returns401() throws Exception {
        mockMvc.perform(regenerate(BODY)).andExpect(status().isUnauthorized());

        verifyNoInteractions(contractService);
    }

    @Test
    void regenerate_invalidFields_returns400WithFieldErrors() throws Exception {
        mockMvc.perform(regenerate("{\"name\":\" \",\"idType\":\"CCCD\",\"idNumber\":\"1\"}").with(as(owner)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.fieldErrors.name").exists())
                .andExpect(jsonPath("$.data.fieldErrors.idNumber").exists())
                .andExpect(jsonPath("$.data.fieldErrors.phone").exists())
                .andExpect(jsonPath("$.data.fieldErrors.email").exists())
                .andExpect(jsonPath("$.data.fieldErrors.address").exists())
                .andExpect(jsonPath("$.data.fieldErrors.idType").doesNotExist());

        verifyNoInteractions(contractService);
    }

    @Test
    void regenerate_wrongStep_returns400() throws Exception {
        doThrow(new AppException(ErrorCode.INVALID_STEP))
                .when(contractService).regenerate(any(), any(), any());

        mockMvc.perform(regenerate(BODY).with(as(owner)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(ErrorCode.INVALID_STEP.getMessage()));

        verifyNoInteractions(projectService);
    }

    @Test
    void customerSign_owner_passesBodyAndReturnsProjectDetail() throws Exception {
        when(projectService.getProjectById(ID)).thenReturn(ProjectDetailResponse.builder().id(ID).build());

        mockMvc.perform(customerSign().with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(ID.toString()));

        verify(contractService).customerSign(eq(ID), eq(owner.getId()), argThat(request ->
                "abc".equals(request.getSignatureImage()) && Boolean.TRUE.equals(request.getAgreed())
                        && "Hue".equals(request.getSignPlace()) && "123456".equals(request.getOtpCode())), any());
    }

    @Test
    void customerSign_adminAndOtherCustomer_return403() throws Exception {
        for (User caller : new User[]{admin, other}) {
            mockMvc.perform(customerSign().with(as(caller))).andExpect(status().isForbidden());
        }

        verifyNoInteractions(contractService, projectService);
    }

    @Test
    void customerSign_anonymous_returns401() throws Exception {
        mockMvc.perform(customerSign()).andExpect(status().isUnauthorized());

        verifyNoInteractions(contractService, projectService);
    }

    @Test
    void customerSign_missingPlaceholder_returns422() throws Exception {
        doThrow(new AppException(ErrorCode.SIGN_PLACEHOLDER_NOT_FOUND))
                .when(contractService).customerSign(any(), any(), any(), any());

        mockMvc.perform(customerSign().with(as(owner)))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.message").value(ErrorCode.SIGN_PLACEHOLDER_NOT_FOUND.getMessage()));

        verifyNoInteractions(projectService);
    }

    @Test
    void customerSign_evidenceUsesRemoteAddressAndUserAgent_neverForwardedHeader() throws Exception {
        when(projectService.getProjectById(ID)).thenReturn(ProjectDetailResponse.builder().id(ID).build());

        mockMvc.perform(customerSign().header(HttpHeaders.USER_AGENT, "Browser/1.0")
                        .header("X-Forwarded-For", "9.9.9.9").with(remoteAddress("203.0.113.7")).with(as(owner)))
                .andExpect(status().isOk());

        verify(contractService).customerSign(eq(ID), eq(owner.getId()), any(),
                eq(ClientInfo.of("203.0.113.7", "Browser/1.0")));
    }

    @Test
    void customerSign_wrongCode_returns400WithAttemptsLeft() throws Exception {
        doThrow(new SignCodeInvalidException(4)).when(contractService).customerSign(any(), any(), any(), any());

        mockMvc.perform(customerSign().with(as(owner)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SIGN_CODE_INVALID"))
                .andExpect(jsonPath("$.data.attemptsLeft").value(4));
    }

    @Test
    void signCode_owner_returnsMaskedAddressAndTimesOnly() throws Exception {
        when(contractService.requestSignCode(ID, owner.getId(), "203.0.113.7")).thenReturn(new SignCodeResponse(
                "o***@example.com", Instant.parse("2026-12-23T10:10:00Z"), Instant.parse("2026-12-23T10:01:00Z")));

        mockMvc.perform(post(URL + "/sign-code").with(remoteAddress("203.0.113.7")).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.maskedEmail").value("o***@example.com"))
                .andExpect(jsonPath("$.data.expiresAt").value("2026-12-23T10:10:00Z"))
                .andExpect(jsonPath("$.data.resendAvailableAt").value("2026-12-23T10:01:00Z"))
                .andExpect(jsonPath("$.data.code").doesNotExist());
    }

    @Test
    void signCode_adminAndOtherCustomer403_anonymous401() throws Exception {
        for (User caller : new User[]{admin, other}) {
            mockMvc.perform(post(URL + "/sign-code").with(as(caller))).andExpect(status().isForbidden());
        }
        mockMvc.perform(post(URL + "/sign-code")).andExpect(status().isUnauthorized());

        verifyNoInteractions(contractService);
    }

    @Test
    void signCode_cooldown_returns429WithRetryAfter() throws Exception {
        when(contractService.requestSignCode(any(), any(), any()))
                .thenThrow(new RateLimitedException(ErrorCode.SIGN_CODE_COOLDOWN, 42));

        mockMvc.perform(post(URL + "/sign-code").with(as(owner)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "42"))
                .andExpect(jsonPath("$.code").value("SIGN_CODE_COOLDOWN"));
    }

    @ParameterizedTest
    @CsvSource({"MAIL_NOT_AVAILABLE, 409", "SIGN_CODE_SEND_FAILED, 503"})
    void signCode_mailErrors_mapped(ErrorCode code, int httpStatus) throws Exception {
        when(contractService.requestSignCode(any(), any(), any())).thenThrow(new AppException(code));

        mockMvc.perform(post(URL + "/sign-code").with(as(owner)))
                .andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.code").value(code.name()));
    }

    private static RequestPostProcessor remoteAddress(String address) {
        return request -> {
            request.setRemoteAddr(address);
            return request;
        };
    }

    private static final String VERIFY = "/api/admin/projects/" + ID + "/contract/identity-verification";

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder verification() {
        return post(VERIFY).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"method\":\"IN_PERSON\",\"note\":\"met\",\"documentRevision\":1}");
    }

    @Test
    void verifyIdentity_admin_verifiesThenReturnsProjectDetail() throws Exception {
        when(projectService.getProjectById(ID)).thenReturn(ProjectDetailResponse.builder().id(ID).build());

        mockMvc.perform(verification().with(as(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Identity verified"))
                .andExpect(jsonPath("$.data.id").value(ID.toString()));

        verify(contractService).verifyIdentity(eq(ID), eq(admin.getId()), any());
    }

    @Test
    void verifyIdentity_ownerAndOtherCustomer_return403() throws Exception {
        for (User caller : new User[]{owner, other}) {
            mockMvc.perform(verification().with(as(caller)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN_ACCESS"));
        }

        verifyNoInteractions(contractService, projectService);
    }

    @Test
    void verifyIdentity_anonymous_returns401() throws Exception {
        mockMvc.perform(verification())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        verifyNoInteractions(contractService, projectService);
    }

    @Test
    void verifyIdentity_wrongStep_returns400() throws Exception {
        doThrow(new AppException(ErrorCode.INVALID_STEP)).when(contractService).verifyIdentity(any(), any(), any());

        mockMvc.perform(verification().with(as(admin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_STEP"));

        verifyNoInteractions(projectService);
    }

    @Test
    void identityVerificationRequest_customerEndpointGone_ownerAdminReachNoHandler() throws Exception {
        // the production 404 RESOURCE_NOT_FOUND comes from the real resource handling; this slice has none, so
        // only assert that no controller ran and the call was not successful
        for (User caller : new User[]{owner, admin}) {
            int status = mockMvc.perform(post(URL + "/identity-verification-request").with(as(caller)))
                    .andReturn().getResponse().getStatus();
            org.assertj.core.api.Assertions.assertThat(status).isGreaterThanOrEqualTo(400);
        }
        mockMvc.perform(post(URL + "/identity-verification-request")).andExpect(status().isUnauthorized());

        verifyNoInteractions(contractService, contractSigningTx);
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder customerSign() {
        return post(URL + "/customer-sign").contentType(MediaType.APPLICATION_JSON)
                .content("{\"signatureImage\":\"abc\",\"agreed\":true,\"signPlace\":\"Hue\",\"otpCode\":\"123456\"}");
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder regenerate(
            String body) {
        return post(REGENERATE).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static RequestPostProcessor as(User user) {
        return authentication(new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
    }

    private static User user(Role role) {
        User user = User.builder().email(UUID.randomUUID() + "@example.com").role(role).build();
        user.setId(UUID.randomUUID());
        return user;
    }

    private static <T> T eq(T value) {
        return org.mockito.ArgumentMatchers.eq(value);
    }

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, ContractController.class, AdminController.class, com.orivo.OS.controller.ContractDocumentController.class, GlobalExceptionHandler.class, ResourceAccess.class})
    static class TestConfig {
        @Bean
        ContractService contractService() {
            return mock(ContractService.class);
        }

        @Bean
        com.orivo.OS.service.ContractDocumentService contractDocumentService() {
            return mock(com.orivo.OS.service.ContractDocumentService.class);
        }

        @Bean
        ContractSigningTx contractSigningTx() {
            return mock(ContractSigningTx.class);
        }

        @Bean
        com.orivo.OS.service.InvoiceService invoiceService() {
            return mock(com.orivo.OS.service.InvoiceService.class);
        }

        @Bean
        com.orivo.OS.service.AdminService adminService() {
            return mock(com.orivo.OS.service.AdminService.class);
        }

        @Bean
        ProjectService projectService() {
            return mock(ProjectService.class);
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
