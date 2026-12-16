package com.fis.OS.config;

import com.fis.OS.controller.ChangeRequestController;
import com.fis.OS.dto.response.ChangeRequestDetail;
import com.fis.OS.entity.ChangeRequest;
import com.fis.OS.entity.Project;
import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.Role;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.exception.GlobalExceptionHandler;
import com.fis.OS.repository.ChangeRequestRepository;
import com.fis.OS.repository.ChatChannelMemberRepository;
import com.fis.OS.repository.InvoiceRepository;
import com.fis.OS.repository.NotificationRepository;
import com.fis.OS.repository.ProjectRepository;
import com.fis.OS.service.ChangeRequestService;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Access control and HTTP mapping of the Change Request endpoints (US-24): real {@link SecurityConfig},
 * {@link ResourceAccess} and {@link ChangeRequestController}, mocked service and repositories, no DB.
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

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        reset(service, projectRepository, changeRequestRepository);
        Project project = Project.builder().id(PROJECT_ID).customer(owner).build();
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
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
    @Import({SecurityConfig.class, ChangeRequestController.class, GlobalExceptionHandler.class, ResourceAccess.class})
    static class TestConfig {
        @Bean
        ChangeRequestService changeRequestService() {
            return mock(ChangeRequestService.class);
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
