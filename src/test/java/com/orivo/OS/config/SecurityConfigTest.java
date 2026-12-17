package com.orivo.OS.config;

import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.repository.UserRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests the JSON error responses written by the {@link SecurityConfig} filter chain
 * (no DB; collaborators of the JWT filter are mocks).
 *
 * @author Claude Code
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = SecurityConfigTest.TestConfig.class)
@TestPropertySource(properties = "app.cors.allowed-origins=http://localhost:5173")
class SecurityConfigTest {

    @Autowired
    private WebApplicationContext context;

    /** Real service (signs and parses real tokens); shared with the filter chain built in {@link TestConfig}. */
    private static final JwtService jwtService = newJwtService();

    /** Mocked user lookup used by the real {@link AccessTokenAuthenticator}. */
    private static final UserRepository userRepository = mock(UserRepository.class);

    private static JwtService newJwtService() {
        JwtService service = new JwtService();
        ReflectionTestUtils.setField(service, "jwtSecret",
                "unit-test-only-dummy-jwt-secret-not-for-real-use-0123456789-abcdefghijklmnopqrstuvwxyz");
        ReflectionTestUtils.setField(service, "jwtExpiration", 900_000L);
        ReflectionTestUtils.setField(service, "jwtRefreshExpiration", 604_800_000L);
        return service;
    }

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        reset(userRepository);
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Autowired
    private org.springframework.web.cors.CorsConfigurationSource corsConfigurationSource;

    @Test
    void corsConfiguration_exposesRetryAfterAndContentDispositionHeadersOnApiPaths() {
        var request = new org.springframework.mock.web.MockHttpServletRequest("POST", "/api/auth/login");
        request.setServletPath("/api/auth/login");

        var cors = corsConfigurationSource.getCorsConfiguration(request);

        org.junit.jupiter.api.Assertions.assertNotNull(cors);
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of("Retry-After", "Content-Disposition"), cors.getExposedHeaders());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void adminUrlAsCustomer_returnsJson403() throws Exception {
        mockMvc.perform(get("/api/admin/projects"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(ErrorCode.FORBIDDEN_ACCESS.getMessage()))
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ACCESS"));
    }

    @Test
    void adminUrlUnauthenticated_returnsJson401() throws Exception {
        mockMvc.perform(get("/api/admin/projects"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value(ErrorCode.UNAUTHORIZED.getMessage()));
    }

    @Test
    void expiredBearerToken_returnsJson401Unauthorized() throws Exception {
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", -1_000L);
        String expired = jwtService.generateAccessToken(customer());
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", 900_000L);

        mockMvc.perform(get("/api/admin/projects").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void garbageBearerToken_returnsJson401Unauthorized() throws Exception {
        mockMvc.perform(get("/api/admin/projects").header("Authorization", "Bearer garbage"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void refreshTokenAsBearer_returnsJson401Unauthorized() throws Exception {
        User user = customer();
        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        String refresh = jwtService.generateRefreshToken(user);

        mockMvc.perform(get("/api/admin/projects").header("Authorization", "Bearer " + refresh))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void untypedLegacyTokenAsBearer_returnsJson401Unauthorized() throws Exception {
        String legacy = Jwts.builder().subject("c@example.com")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(
                        "unit-test-only-dummy-jwt-secret-not-for-real-use-0123456789-abcdefghijklmnopqrstuvwxyz".getBytes()))
                .compact();

        mockMvc.perform(get("/api/admin/projects").header("Authorization", "Bearer " + legacy))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void accessTokenAsBearer_authenticatesButCustomerIsForbiddenOnAdminUrl() throws Exception {
        User user = customer();
        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        String access = jwtService.generateAccessToken(user);

        mockMvc.perform(get("/api/admin/projects").header("Authorization", "Bearer " + access))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ACCESS"));
    }

    // US-1: the customer self-pay endpoint is removed; PayOS (webhook) and admin confirm are the only paths.

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void removedPayEndpoint_asCustomer_returnsJson404() throws Exception {
        mockMvc.perform(post("/api/invoices/{id}/pay", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void removedPayEndpoint_asAdmin_returnsJson404() throws Exception {
        mockMvc.perform(post("/api/invoices/{id}/pay", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void notificationUnreadCount_unauthenticated_returnsJson401() throws Exception {
        mockMvc.perform(get("/api/notifications/unread-count"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void removedPayEndpoint_unauthenticated_returnsJson401() throws Exception {
        mockMvc.perform(post("/api/invoices/{id}/pay", UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void adminConfirmUrl_asCustomer_isForbidden() throws Exception {
        mockMvc.perform(patch("/api/admin/invoices/{id}/confirm", UUID.randomUUID()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ACCESS"));
    }

    private static User customer() {
        return User.builder().id(UUID.randomUUID()).email("c@example.com").password("x")
                .fullName("C").role(Role.CUSTOMER).status(UserStatus.ACTIVE).build();
    }

    @Configuration
    @EnableWebMvc
    @Import(SecurityConfig.class)
    static class TestConfig implements org.springframework.web.servlet.config.annotation.WebMvcConfigurer {
        /** Like Spring Boot's static-resource mapping: an unmapped URL raises NoResourceFoundException (404). */
        @Override
        public void addResourceHandlers(org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry registry) {
            registry.addResourceHandler("/**").addResourceLocations("classpath:/static/");
        }

        /** Real controller + advice so a re-added `/pay` handler would make the 404 tests fail. */
        @Bean
        com.orivo.OS.controller.InvoiceController invoiceController() {
            return new com.orivo.OS.controller.InvoiceController(mock(com.orivo.OS.service.InvoiceService.class));
        }

        @Bean
        com.orivo.OS.exception.GlobalExceptionHandler globalExceptionHandler() {
            return new com.orivo.OS.exception.GlobalExceptionHandler();
        }

        @Bean
        UserDetailsService userDetailsService() {
            return mock(UserDetailsService.class);
        }

        @Bean
        JwtAuthenticationFilter jwtAuthenticationFilter() {
            return new JwtAuthenticationFilter(new AccessTokenAuthenticator(jwtService, userRepository,
                    new com.orivo.OS.service.UserStatusPolicy()), securityErrorWriter());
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
