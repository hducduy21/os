package com.orivo.OS.config;

import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.InvalidTokenException;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link JwtAuthenticationFilter}: delegation, anonymous fallback, skipped paths.
 *
 * @author Claude Code
 */
class JwtAuthenticationFilterTest {

    private AccessTokenAuthenticator authenticator;
    private JwtAuthenticationFilter filter;
    private FilterChain chain;
    private User user;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        authenticator = mock(AccessTokenAuthenticator.class);
        filter = new JwtAuthenticationFilter(authenticator, new SecurityErrorWriter(new tools.jackson.databind.ObjectMapper()));
        chain = mock(FilterChain.class);
        user = User.builder().id(UUID.randomUUID()).email("a@example.com").password("x")
                .fullName("A").role(Role.CUSTOMER).status(UserStatus.ACTIVE).build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletRequest request(String uri, String authorization) {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", uri);
        req.setRequestURI(uri);
        if (authorization != null) {
            req.addHeader("Authorization", authorization);
        }
        return req;
    }

    @Test
    void validAccessToken_setsAuthenticationAndContinues() throws Exception {
        when(authenticator.authenticate("tok")).thenReturn(new AuthenticatedPrincipal(user, Instant.now()));
        MockHttpServletRequest req = request("/api/projects", "Bearer tok");

        filter.doFilter(req, new MockHttpServletResponse(), chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal()).isSameAs(user);
        verify(chain).doFilter(eq(req), any());
    }

    @Test
    void invalidToken_staysAnonymousAndContinues() throws Exception {
        for (String reason : new String[]{"not an access token", "expired", "invalid"}) {
            reset(authenticator);
            SecurityContextHolder.clearContext();
            when(authenticator.authenticate("tok")).thenThrow(new InvalidTokenException(reason));

            filter.doFilter(request("/api/projects", "Bearer tok"), new MockHttpServletResponse(), chain);

            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        }
        verify(chain, times(3)).doFilter(any(), any());
    }

    @Test
    void noOrNonBearerHeader_doesNotAuthenticate() throws Exception {
        filter.doFilter(request("/api/projects", null), new MockHttpServletResponse(), chain);
        filter.doFilter(request("/api/projects", "Basic abc"), new MockHttpServletResponse(), chain);

        verifyNoInteractions(authenticator);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(chain, times(2)).doFilter(any(), any());
    }

    @Test
    void shouldNotFilter_authAndWebhookPaths() {
        assertThat(filter.shouldNotFilter(request("/api/auth/login", null))).isTrue();
        assertThat(filter.shouldNotFilter(request("/api/auth/refresh", null))).isTrue();
        assertThat(filter.shouldNotFilter(request("/api/auth", null))).isTrue();
        assertThat(filter.shouldNotFilter(request("/api/payments/payos/webhook", null))).isTrue();
    }

    @Test
    void shouldNotFilter_otherPaths_false() {
        assertThat(filter.shouldNotFilter(request("/api/projects", null))).isFalse();
        assertThat(filter.shouldNotFilter(request("/api/authors", null))).isFalse();
        assertThat(filter.shouldNotFilter(request("/api/payments/payos/webhook/x", null))).isFalse();
        assertThat(filter.shouldNotFilter(request("/api/payments/payos", null))).isFalse();
    }

    @Test
    void shouldNotFilter_respectsContextPath() {
        MockHttpServletRequest req = request("/app/api/auth/login", null);
        req.setContextPath("/app");

        assertThat(filter.shouldNotFilter(req)).isTrue();
    }

    @Test
    void staleBearerOnAuthPath_neverAuthenticates() throws Exception {
        MockHttpServletRequest req = request("/api/auth/refresh", "Bearer stale");

        filter.doFilter(req, new MockHttpServletResponse(), chain);

        verifyNoInteractions(authenticator);
        verify(chain).doFilter(eq(req), any());
    }

    @Test
    void bannedOrDisabledAccount_writes403WithCodeAndStopsChain() throws Exception {
        for (ErrorCode code : new ErrorCode[]{ErrorCode.ACCOUNT_BANNED, ErrorCode.ACCOUNT_DISABLED}) {
            reset(authenticator, chain);
            SecurityContextHolder.clearContext();
            when(authenticator.authenticate("tok")).thenThrow(new AppException(code));
            MockHttpServletResponse res = new MockHttpServletResponse();

            filter.doFilter(request("/api/projects", "Bearer tok"), res, chain);

            assertThat(res.getStatus()).isEqualTo(403);
            assertThat(res.getContentType()).startsWith("application/json");
            assertThat(res.getContentAsString()).contains("\"code\":\"" + code.name() + "\"")
                    .contains("\"success\":false");
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
            verifyNoInteractions(chain);
        }
    }

    @Test
    void validToken_authenticatesExactlyOnce() throws Exception {
        when(authenticator.authenticate("tok")).thenReturn(new AuthenticatedPrincipal(user, Instant.now()));

        filter.doFilter(request("/api/projects", "Bearer tok"), new MockHttpServletResponse(), chain);

        verify(authenticator, times(1)).authenticate("tok");
        verifyNoMoreInteractions(authenticator);
    }
}
