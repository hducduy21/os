package com.orivo.OS.config;

import com.orivo.OS.entity.User;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.InvalidTokenException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Thin filter that authenticates the {@code Authorization: Bearer} access token through
 * {@link AccessTokenAuthenticator}. An invalid, expired or non-access token (e.g. a refresh token)
 * leaves the request anonymous, so protected URLs get the entry point's 401 {@code UNAUTHORIZED}.
 * A valid access token of a BANNED / not-ACTIVE account (admins included, US-4) is answered here
 * with 403 {@code ACCOUNT_BANNED} / {@code ACCOUNT_DISABLED} through {@link SecurityErrorWriter}
 * and the chain stops. Auth endpoints and the PayOS webhook are skipped so a stale bearer never
 * breaks them.
 *
 * @author Claude Code
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    /** Path prefix of the public auth endpoints (login, register, refresh, logout, Google). */
    static final String AUTH_PATH_PREFIX = "/api/auth/";

    /** PayOS webhook path (authenticated by the PayOS signature, not by a bearer). */
    static final String PAYOS_WEBHOOK_PATH = "/api/payments/payos/webhook";

    private final AccessTokenAuthenticator accessTokenAuthenticator;
    private final SecurityErrorWriter securityErrorWriter;

    /**
     * Skips auth endpoints and the PayOS webhook.
     *
     * @param request the incoming HTTP request
     * @return true when the filter must not run for this request
     * @author Claude Code
     */
    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        String path = pathOf(request);
        return path.startsWith(AUTH_PATH_PREFIX)
                || path.equals(AUTH_PATH_PREFIX.substring(0, AUTH_PATH_PREFIX.length() - 1))
                || path.equals(PAYOS_WEBHOOK_PATH);
    }

    /**
     * Authenticates the bearer access token, if any, and continues the chain; a status rejection
     * (403 {@code ACCOUNT_BANNED} / {@code ACCOUNT_DISABLED}) is written directly and stops the chain.
     *
     * @param request     the incoming HTTP request
     * @param response    the HTTP response
     * @param filterChain the remaining filter chain
     * @author Claude Code
     */
    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {
        log.info("doFilterInternal - start");
        String token = AccessTokenAuthenticator.bearerTokenOf(request.getHeader("Authorization"));
        if (token != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            try {
                authenticate(token, request);
            } catch (AppException e) {
                // Valid token, account not usable (UserStatusPolicy): 403 with its code, chain stops.
                log.warn("doFilterInternal - account rejected: {}", e.getErrorCode());
                securityErrorWriter.write(response, e.getErrorCode());
                log.info("doFilterInternal - end");
                return;
            }
        }
        filterChain.doFilter(request, response);
        log.info("doFilterInternal - end");
    }

    private void authenticate(String token, HttpServletRequest request) {
        try {
            User user = accessTokenAuthenticator.authenticate(token).user();
            UsernamePasswordAuthenticationToken authToken =
                    new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
            authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authToken);
        } catch (InvalidTokenException e) {
            // Never log the token itself; the request continues anonymously.
            log.warn("doFilterInternal - bearer rejected: {}", e.getMessage());
        }
    }

    private static String pathOf(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (uri == null) {
            return "";
        }
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            return uri.substring(contextPath.length());
        }
        return uri;
    }
}
