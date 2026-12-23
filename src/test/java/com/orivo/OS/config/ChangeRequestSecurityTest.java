package com.orivo.OS.config;

import static org.mockito.ArgumentMatchers.anyString;
import com.orivo.OS.service.ClientInfo;
import com.orivo.OS.controller.AdminChangeRequestController;
import com.orivo.OS.controller.ChangeRequestController;
import com.orivo.OS.dto.response.ChangeRequestPriceChangedData;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.exception.PriceChangedException;
import com.orivo.OS.service.ChangeRequestAppendixService;
import com.orivo.OS.service.ChangeRequestLifecycleService;
import com.orivo.OS.service.ChangeRequestPriceService;
import com.orivo.OS.service.ChangeRequestSigningService;
import com.orivo.OS.service.ChangeRequestWorkflowService;
import com.orivo.OS.dto.response.ChangeRequestDetail;
import com.orivo.OS.entity.ChangeRequest;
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
import com.orivo.OS.service.ChangeRequestService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Access control and HTTP mapping of the Change Request endpoints (US-24): real {@link SecurityConfig},
 * {@link ResourceAccess} and {@link ChangeRequestController} and
 * {@link AdminChangeRequestController}, mocked service and repositories, no DB.
 *
 * @author Claude Code
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = ChangeRequestSecurityTest.TestConfig.class)
@TestPropertySource(properties = "app.cors.allowed-origins=http://localhost:5173")
class ChangeRequestSecurityTest {

    private static final UUID PROJECT_ID = UUID.randomUUID();
    private static final UUID CR_ID = UUID.randomUUID();
    private static final UUID ATTACHMENT_ID = UUID.randomUUID();
    private static final String LIST = "/api/projects/" + PROJECT_ID + "/change-requests";
    private static final String DETAIL = "/api/change-requests/" + CR_ID;
    private static final String ATTACHMENT = DETAIL + "/attachments/" + ATTACHMENT_ID;

    private static final String ADMIN_CR = "/api/admin/change-requests/" + CR_ID;
    private static final String APPENDIX = DETAIL + "/appendix";
    private static final String DECISION = "{\"status\":\"CONFIRMED\",\"price\":100,\"deposit\":0}";

    private final User owner = user(Role.CUSTOMER);
    private final User other = user(Role.CUSTOMER);
    private final User admin = user(Role.ADMIN);

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private ChangeRequestService service;
    @Autowired
    private ProjectRepository projectRepository;
    @Autowired
    private ChangeRequestRepository changeRequestRepository;

    @Autowired
    private ChangeRequestWorkflowService workflowService;
    @Autowired
    private ChangeRequestPriceService priceService;
    @Autowired
    private ChangeRequestAppendixService appendixService;
    @Autowired
    private ChangeRequestSigningService signingService;
    @Autowired
    private ChangeRequestLifecycleService lifecycleService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        reset(service, workflowService, priceService, appendixService, signingService, lifecycleService,
                projectRepository, changeRequestRepository);
        Project project = Project.builder().id(PROJECT_ID).customer(owner).build();
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(changeRequestRepository.existsByIdAndProjectCustomerId(CR_ID, owner.getId())).thenReturn(true);
        when(changeRequestRepository.findById(CR_ID))
                .thenReturn(Optional.of(ChangeRequest.builder().id(CR_ID).project(project).build()));
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void create_owner_returns201AndPassesMultipartFields() throws Exception {
        when(service.create(eq(PROJECT_ID), eq(owner.getId()), eq("T"), eq("D"), anyList()))
                .thenReturn(ChangeRequestDetail.builder().id(CR_ID).code("CR-01").build());

        mockMvc.perform(multipart(LIST).file(new MockMultipartFile("files", "a.png", "image/png", new byte[]{1}))
                        .param("title", "T").param("description", "D").with(as(owner)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.code").value("CR-01"));
    }

    @Test
    void create_withoutAnyPart_reachesTheServiceValidation() throws Exception {
        when(service.create(eq(PROJECT_ID), eq(owner.getId()), isNull(), isNull(), isNull()))
                .thenThrow(new AppException(ErrorCode.VALIDATION_ERROR));

        mockMvc.perform(multipart(LIST).with(as(owner)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void create_adminAndOtherCustomer403_anonymous401() throws Exception {
        for (User caller : new User[]{admin, other}) {
            mockMvc.perform(multipart(LIST).with(as(caller))).andExpect(status().isForbidden());
        }
        mockMvc.perform(multipart(LIST)).andExpect(status().isUnauthorized());

        verifyNoInteractions(service);
    }

    @Test
    void reads_ownerAndAdmin_allowed() throws Exception {
        when(service.listForProject(PROJECT_ID)).thenReturn(List.of());
        when(service.getDetail(CR_ID)).thenReturn(ChangeRequestDetail.builder().id(CR_ID).build());

        for (User caller : new User[]{owner, admin}) {
            mockMvc.perform(get(LIST).with(as(caller))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data").isArray());
            mockMvc.perform(get(DETAIL).with(as(caller))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(CR_ID.toString()));
        }
    }

    @Test
    void reads_otherCustomer403_anonymous401() throws Exception {
        for (String url : new String[]{LIST, DETAIL, ATTACHMENT}) {
            mockMvc.perform(get(url).with(as(other))).andExpect(status().isForbidden());
            mockMvc.perform(get(url)).andExpect(status().isUnauthorized());
        }

        verifyNoInteractions(service);
    }

    @Test
    void detail_unknownCr_admin404_customer403() throws Exception {
        UUID unknown = UUID.randomUUID();
        when(service.getDetail(unknown)).thenThrow(new AppException(ErrorCode.CHANGE_REQUEST_NOT_FOUND));

        mockMvc.perform(get("/api/change-requests/" + unknown).with(as(owner))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/change-requests/" + unknown).with(as(admin)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CHANGE_REQUEST_NOT_FOUND"));
    }

    @Test
    void attachment_streamsInlineNoStoreWithStoredTypeAndName() throws Exception {
        byte[] bytes = {1, 2, 3};
        when(service.getAttachment(CR_ID, ATTACHMENT_ID))
                .thenReturn(new ChangeRequestService.AttachmentFile(bytes, "application/pdf", "scope.pdf"));

        mockMvc.perform(get(ATTACHMENT).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(content().bytes(bytes))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.allOf(org.hamcrest.Matchers.startsWith("inline;"),
                                org.hamcrest.Matchers.containsString("scope.pdf"))));
        verify(service).getAttachment(CR_ID, ATTACHMENT_ID);
    }

    @Test
    void attachment_unusableContentType_fallsBackToOctetStream() throws Exception {
        when(service.getAttachment(CR_ID, ATTACHMENT_ID))
                .thenReturn(new ChangeRequestService.AttachmentFile(new byte[]{1}, "not a type", "a"));

        mockMvc.perform(get(ATTACHMENT).with(as(admin)))
                .andExpect(content().contentType(MediaType.APPLICATION_OCTET_STREAM));
    }

    @Test
    void withdraw_ownerAllowed_adminAndOther403_anonymous401() throws Exception {
        for (User caller : new User[]{admin, other}) {
            mockMvc.perform(post(DETAIL + "/withdraw").with(as(caller))).andExpect(status().isForbidden());
        }
        mockMvc.perform(post(DETAIL + "/withdraw")).andExpect(status().isUnauthorized());
        verifyNoInteractions(workflowService);

        mockMvc.perform(post(DETAIL + "/withdraw").with(as(owner))).andExpect(status().isOk());

        verify(workflowService).withdraw(CR_ID, owner.getId());
    }

    @Test
    void priceConfirmation_ownerAllowed_adminAndOther403_anonymous401() throws Exception {
        for (User caller : new User[]{admin, other}) {
            mockMvc.perform(json(post(DETAIL + "/price-confirmation"), DECISION).with(as(caller)))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(json(post(DETAIL + "/price-confirmation"), DECISION)).andExpect(status().isUnauthorized());
        verifyNoInteractions(priceService);

        mockMvc.perform(json(post(DETAIL + "/price-confirmation"), DECISION).with(as(owner)))
                .andExpect(status().isOk());

        verify(priceService).decide(eq(CR_ID), eq(owner.getId()),
                argThat(r -> r.getPrice().intValue() == 100 && r.getDeposit().signum() == 0));
    }

    @Test
    void priceConfirmation_missingFields400_unknownStatusReachesService() throws Exception {
        mockMvc.perform(json(post(DETAIL + "/price-confirmation"), "{}").with(as(owner)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(priceService);

        mockMvc.perform(json(post(DETAIL + "/price-confirmation"),
                        "{\"status\":\"\",\"price\":1,\"deposit\":0}").with(as(owner)))
                .andExpect(status().isOk());

        verify(priceService).decide(eq(CR_ID), eq(owner.getId()), argThat(r -> r.getStatus() == null));
    }

    @Test
    void priceConfirmation_stalePrice_returns409WithCurrentTerms() throws Exception {
        doThrow(new PriceChangedException(new ChangeRequestPriceChangedData(new BigDecimal("200.00"),
                new BigDecimal("50.00"), BudgetCurrency.USD)))
                .when(priceService).decide(eq(CR_ID), eq(owner.getId()), any());

        mockMvc.perform(json(post(DETAIL + "/price-confirmation"), DECISION).with(as(owner)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRICE_CHANGED"))
                .andExpect(jsonPath("$.data.price").value(200.0))
                .andExpect(jsonPath("$.data.deposit").value(50.0))
                .andExpect(jsonPath("$.data.currency").value("USD"));
    }

    @Test
    void adminActions_customer403_anonymous401_adminAllowed() throws Exception {
        String reason = "{\"reason\":\"no\"}";
        String price = "{\"price\":100}";
        for (User caller : new User[]{owner, other}) {
            mockMvc.perform(post(ADMIN_CR + "/start-analysis").with(as(caller))).andExpect(status().isForbidden());
            mockMvc.perform(json(post(ADMIN_CR + "/reject"), reason).with(as(caller)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(json(patch(ADMIN_CR + "/price"), price).with(as(caller)))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(post(ADMIN_CR + "/start-analysis")).andExpect(status().isUnauthorized());
        verifyNoInteractions(workflowService, priceService);

        mockMvc.perform(post(ADMIN_CR + "/start-analysis").with(as(admin))).andExpect(status().isOk());
        mockMvc.perform(json(post(ADMIN_CR + "/reject"), reason).with(as(admin))).andExpect(status().isOk());
        mockMvc.perform(json(patch(ADMIN_CR + "/price"), price).with(as(admin))).andExpect(status().isOk());

        verify(workflowService).startAnalysis(CR_ID, admin.getId());
        verify(workflowService).reject(CR_ID, admin.getId(), "no");
        verify(priceService).setPrice(eq(CR_ID), eq(admin.getId()),
                argThat(r -> r.getPrice().intValue() == 100 && r.getDeposit() == null));
    }

    @Test
    void reject_blankReason_400() throws Exception {
        mockMvc.perform(json(post(ADMIN_CR + "/reject"), "{\"reason\":\"  \"}").with(as(admin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        verifyNoInteractions(workflowService);
    }

    @Test
    void appendixView_ownerAndAdmin_streamInlineByDefaultAndAttachmentOnDownload() throws Exception {
        byte[] bytes = {4, 5, 6};
        when(appendixService.getPdf(CR_ID))
                .thenReturn(new ChangeRequestAppendixService.AppendixFile(bytes, "FP-1-CR-01-appendix.pdf"));

        for (User caller : new User[]{owner, admin}) {
            mockMvc.perform(get(APPENDIX).with(as(caller)))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                    .andExpect(content().bytes(bytes))
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                    .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                            "inline; filename=\"FP-1-CR-01-appendix.pdf\""));
        }
        mockMvc.perform(get(APPENDIX).param("download", "true").with(as(owner)))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"FP-1-CR-01-appendix.pdf\""));
    }

    @Test
    void appendixView_otherCustomer403_anonymous401_badParam400_missing404() throws Exception {
        mockMvc.perform(get(APPENDIX).with(as(other))).andExpect(status().isForbidden());
        mockMvc.perform(get(APPENDIX)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(APPENDIX).param("download", "maybe").with(as(owner)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST_PARAMETER"));
        verifyNoInteractions(appendixService);

        when(appendixService.getPdf(CR_ID)).thenThrow(new AppException(ErrorCode.APPENDIX_NOT_FOUND));
        mockMvc.perform(get(APPENDIX).with(as(owner)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("APPENDIX_NOT_FOUND"));
    }

    @Test
    void customerSign_ownerOnly() throws Exception {
        String body = "{\"signatureImage\":\"x\",\"agreed\":true,\"signPlace\":\"Hue\"}";
        for (User caller : new User[]{admin, other}) {
            mockMvc.perform(json(post(APPENDIX + "/customer-sign"), body).with(as(caller)))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(json(post(APPENDIX + "/customer-sign"), body)).andExpect(status().isUnauthorized());
        verifyNoInteractions(signingService);

        mockMvc.perform(json(post(APPENDIX + "/customer-sign"), body).with(as(owner))).andExpect(status().isOk());

        verify(signingService).customerSign(eq(CR_ID), eq(owner.getId()),
                argThat(r -> "Hue".equals(r.getSignPlace()) && r.getAgreed()), any(ClientInfo.class));
    }

    @Test
    void appendixSignCode_ownerOnly() throws Exception {
        for (User caller : new User[]{admin, other}) {
            mockMvc.perform(post(APPENDIX + "/sign-code").with(as(caller))).andExpect(status().isForbidden());
        }
        mockMvc.perform(post(APPENDIX + "/sign-code")).andExpect(status().isUnauthorized());
        verifyNoInteractions(signingService);

        mockMvc.perform(post(APPENDIX + "/sign-code").with(as(owner))).andExpect(status().isOk());

        verify(signingService).requestSignCode(eq(CR_ID), eq(owner.getId()), anyString());
    }

    @Test
    void customerSign_missingBody_reachesTheServiceValidation() throws Exception {
        doThrow(new AppException(ErrorCode.INVALID_SIGNATURE))
                .when(signingService).customerSign(eq(CR_ID), eq(owner.getId()), isNull(), any(ClientInfo.class));

        mockMvc.perform(post(APPENDIX + "/customer-sign").with(as(owner)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SIGNATURE"));
    }

    @Test
    void generateAndVerifyIdentity_adminOnly() throws Exception {
        for (String url : new String[]{ADMIN_CR + "/appendix/generate",
                ADMIN_CR + "/appendix/identity-verification"}) {
            for (User caller : new User[]{owner, other}) {
                mockMvc.perform(post(url).with(as(caller))).andExpect(status().isForbidden());
            }
            mockMvc.perform(post(url)).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(appendixService, signingService);

        mockMvc.perform(post(ADMIN_CR + "/appendix/generate").with(as(admin))).andExpect(status().isOk());
        when(signingService.verifyIdentity(eq(CR_ID), eq(admin.getId()), any())).thenReturn(true, false);
        String body = "{\"method\":\"VIDEO_CALL\",\"note\":\"checked\",\"documentRevision\":1}";
        mockMvc.perform(json(post(ADMIN_CR + "/appendix/identity-verification"), body).with(as(admin)))
                .andExpect(jsonPath("$.message").value("Identity verified"));
        mockMvc.perform(json(post(ADMIN_CR + "/appendix/identity-verification"), body).with(as(admin)))
                .andExpect(jsonPath("$.message").value("Identity already verified"));

        verify(appendixService).generate(CR_ID, admin.getId());
    }

    @Test
    void generate_serviceErrorPassesThrough() throws Exception {
        doThrow(new AppException(ErrorCode.APPENDIX_TEMPLATE_MISSING))
                .when(appendixService).generate(CR_ID, admin.getId());

        mockMvc.perform(post(ADMIN_CR + "/appendix/generate").with(as(admin)))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("APPENDIX_TEMPLATE_MISSING"));
    }

    @Test
    void lifecycleActions_adminOnly() throws Exception {
        String reason = "{\"reason\":\"scope dropped\"}";
        for (User caller : new User[]{owner, other}) {
            mockMvc.perform(post(ADMIN_CR + "/advance").with(as(caller))).andExpect(status().isForbidden());
            mockMvc.perform(post(ADMIN_CR + "/complete").with(as(caller))).andExpect(status().isForbidden());
            mockMvc.perform(json(post(ADMIN_CR + "/cancel"), reason).with(as(caller)))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(post(ADMIN_CR + "/advance")).andExpect(status().isUnauthorized());
        mockMvc.perform(post(ADMIN_CR + "/complete")).andExpect(status().isUnauthorized());
        mockMvc.perform(json(post(ADMIN_CR + "/cancel"), reason)).andExpect(status().isUnauthorized());
        verifyNoInteractions(lifecycleService);

        mockMvc.perform(post(ADMIN_CR + "/advance").with(as(admin))).andExpect(status().isOk());
        mockMvc.perform(post(ADMIN_CR + "/complete").with(as(admin))).andExpect(status().isOk());
        mockMvc.perform(json(post(ADMIN_CR + "/cancel"), reason).with(as(admin))).andExpect(status().isOk());

        verify(lifecycleService).advance(CR_ID, admin.getId());
        verify(lifecycleService).complete(CR_ID, admin.getId());
        verify(lifecycleService).cancel(CR_ID, admin.getId(), "scope dropped");
    }

    @Test
    void cancel_blankReason_400_andServiceErrorsPassThrough() throws Exception {
        mockMvc.perform(json(post(ADMIN_CR + "/cancel"), "{\"reason\":\"  \"}").with(as(admin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(lifecycleService);

        doThrow(new AppException(ErrorCode.INVALID_STEP)).when(lifecycleService).complete(CR_ID, admin.getId());

        mockMvc.perform(post(ADMIN_CR + "/complete").with(as(admin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_STEP"));
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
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
    @Import({SecurityConfig.class, ChangeRequestController.class, AdminChangeRequestController.class,
            GlobalExceptionHandler.class, ResourceAccess.class})
    static class TestConfig {
        @Bean
        ChangeRequestService changeRequestService() {
            return mock(ChangeRequestService.class);
        }

        @Bean
        ChangeRequestWorkflowService changeRequestWorkflowService() {
            return mock(ChangeRequestWorkflowService.class);
        }

        @Bean
        ChangeRequestPriceService changeRequestPriceService() {
            return mock(ChangeRequestPriceService.class);
        }

        @Bean
        ChangeRequestAppendixService changeRequestAppendixService() {
            return mock(ChangeRequestAppendixService.class);
        }

        @Bean
        ChangeRequestSigningService changeRequestSigningService() {
            return mock(ChangeRequestSigningService.class);
        }

        @Bean
        ChangeRequestLifecycleService changeRequestLifecycleService() {
            return mock(ChangeRequestLifecycleService.class);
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
