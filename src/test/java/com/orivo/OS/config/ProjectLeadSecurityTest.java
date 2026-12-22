package com.orivo.OS.config;

import com.orivo.OS.controller.AdminLeadController;
import com.orivo.OS.controller.ProjectInviteController;
import com.orivo.OS.controller.PublicLeadController;
import com.orivo.OS.dto.response.ProjectInviteClaimResponse;
import com.orivo.OS.dto.response.ProjectInviteView;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.GlobalExceptionHandler;
import com.orivo.OS.exception.RateLimitedException;
import com.orivo.OS.service.ProjectInviteService;
import com.orivo.OS.service.ProjectLeadClaimService;
import com.orivo.OS.service.ProjectLeadService;
import com.orivo.OS.service.ProjectLeadShareService;
import com.orivo.OS.service.WebsiteLeadService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Access control and HTTP mapping of the project lead endpoints (epic-10): real {@link SecurityConfig} and
 * controllers, mocked services, no DB.
 *
 * @author Claude Code
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = ProjectLeadSecurityTest.TestConfig.class)
@TestPropertySource(properties = "app.cors.allowed-origins=http://localhost:5173")
class ProjectLeadSecurityTest {

    private static final String LEADS = "/api/admin/leads";
    private static final String ONE = LEADS + "/" + UUID.randomUUID();
    private static final String CLAIM = "/api/project-invite/claim";
    private static final String INVITE = "/api/public/project-invite";
    private static final String SUBMIT = "/api/public/project-leads";
    private static final String BODY =
            "{\"type\":\"WEBSITE\",\"description\":\"d\",\"email\":\"a@b.com\",\"phone\":\"0901234567\"}";

    private final User customer = user(Role.CUSTOMER);
    private final User admin = user(Role.ADMIN);

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private ProjectLeadService leadService;
    @Autowired
    private ProjectLeadShareService shareService;
    @Autowired
    private ProjectInviteService inviteService;
    @Autowired
    private ProjectLeadClaimService claimService;
    @Autowired
    private WebsiteLeadService websiteLeadService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        reset(leadService, shareService, inviteService, claimService, websiteLeadService);
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void adminEndpoints_customer403_anonymous401() throws Exception {
        List<MockHttpServletRequestBuilder> requests = List.of(get(LEADS), post(LEADS), get(ONE), put(ONE),
                post(ONE + "/cancel"), post(ONE + "/link"), post(ONE + "/link/renew"),
                post(ONE + "/link/regenerate"), delete(ONE + "/link"), post(ONE + "/send-email"));
        for (MockHttpServletRequestBuilder request : requests) {
            mockMvc.perform(request).andExpect(status().isUnauthorized());
            mockMvc.perform(request.with(as(customer))).andExpect(status().isForbidden());
        }
        verifyNoInteractions(leadService, shareService);
    }

    @Test
    void adminList_unknownFilterValue_is400() throws Exception {
        for (String query : new String[]{"?status=nope", "?source=", "?size=abc"}) {
            mockMvc.perform(get(LEADS + query).with(as(admin)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST_PARAMETER"));
        }
        verifyNoInteractions(leadService);
    }

    @Test
    void claim_anonymous401_admin403_customerOk() throws Exception {
        mockMvc.perform(post(CLAIM)).andExpect(status().isUnauthorized());
        mockMvc.perform(post(CLAIM).with(as(admin))).andExpect(status().isForbidden());
        verifyNoInteractions(claimService);
        UUID projectId = UUID.randomUUID();
        when(claimService.claim("tok", customer.getId()))
                .thenReturn(new ProjectInviteClaimResponse(projectId, true));

        mockMvc.perform(post(CLAIM).header("X-Invite-Token", "tok").with(as(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.projectId").value(projectId.toString()))
                .andExpect(jsonPath("$.data.created").value(true));
    }

    @Test
    void invite_anonymousAllowed_noStore() throws Exception {
        when(inviteService.view(isNull(), any(), isNull()))
                .thenReturn(new ProjectInviteView(ProjectInviteView.State.CLAIMED, null, null, null));

        mockMvc.perform(get(INVITE))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void invite_rateLimited_hasRetryAfter() throws Exception {
        when(inviteService.view(any(), any(), any()))
                .thenThrow(new RateLimitedException(ErrorCode.TOO_MANY_REQUESTS, 42));

        mockMvc.perform(get(INVITE))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "42"));
    }

    @Test
    void publicPaths_onlyTheExactMethodAndPathAreOpen() throws Exception {
        mockMvc.perform(post(INVITE)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(SUBMIT)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/public/other")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(INVITE + "/extra")).andExpect(status().isUnauthorized());
    }

    @Test
    void submit_anonymous201_invalidNeverReachesTheService() throws Exception {
        mockMvc.perform(post(SUBMIT).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.fieldErrors.email").exists())
                .andExpect(jsonPath("$.data.fieldErrors.phone").exists());
        verifyNoInteractions(websiteLeadService);

        mockMvc.perform(post(SUBMIT).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated());
        verify(websiteLeadService).submit(any(), any());
    }

    private static RequestPostProcessor as(User user) {
        return authentication(new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
    }

    private static User user(Role role) {
        return User.builder().id(UUID.randomUUID()).email(role.name() + "@x.com").role(role).build();
    }

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, AdminLeadController.class, ProjectInviteController.class,
            PublicLeadController.class, GlobalExceptionHandler.class})
    static class TestConfig {

        @Bean
        ProjectLeadService leadService() {
            return mock(ProjectLeadService.class);
        }

        @Bean
        ProjectLeadShareService shareService() {
            return mock(ProjectLeadShareService.class);
        }

        @Bean
        ProjectInviteService inviteService() {
            return mock(ProjectInviteService.class);
        }

        @Bean
        ProjectLeadClaimService claimService() {
            return mock(ProjectLeadClaimService.class);
        }

        @Bean
        WebsiteLeadService websiteLeadService() {
            return mock(WebsiteLeadService.class);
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
            return new SecurityErrorWriter(new ObjectMapper());
        }
    }
}
