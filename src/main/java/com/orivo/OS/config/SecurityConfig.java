package com.orivo.OS.config;

import com.orivo.OS.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;

/**
 * Spring Security configuration — stateless JWT-based REST API security.
 *
 * @author Claude Code
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthFilter;
    private final UserDetailsService userDetailsService;
    private final PasswordEncoder passwordEncoder;
    private final SecurityErrorWriter securityErrorWriter;

    @Value("${app.cors.allowed-origins}")
    private String allowedOrigins;

    /**
     * Configures the security filter chain: disables CSRF, enforces stateless sessions,
     * permits auth endpoints publicly, and protects everything else with JWT.
     *
     * @param http the HttpSecurity builder
     * @return the configured SecurityFilterChain
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        log.info("securityFilterChain - start");
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) ->
                                securityErrorWriter.write(response, ErrorCode.UNAUTHORIZED))
                        // URL-level role denial (e.g. CUSTOMER on /api/admin/**): write 403 directly;
                        // the default sendError(403) re-dispatches to /error unauthenticated -> 401.
                        .accessDeniedHandler((request, response, accessDeniedException) ->
                                securityErrorWriter.write(response, ErrorCode.FORBIDDEN_ACCESS)))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/**").permitAll()
                        .requestMatchers("/api/payments/payos/webhook").permitAll()
                        .requestMatchers("/ws/**").permitAll()
                        // epic-10: exact method and path only, never a /api/public/** wildcard
                        .requestMatchers(HttpMethod.GET, "/api/public/project-invite").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/public/project-leads").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().authenticated()
                )
                .authenticationProvider(authenticationProvider())
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);
        log.info("securityFilterChain - end");
        return http.build();
    }

    /**
     * Configures the DAO authentication provider with the user details service and password encoder.
     *
     * @return a configured DaoAuthenticationProvider
     */
    @Bean
    public DaoAuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return provider;
    }

    /**
     * Allows cross-origin requests from the frontend dev server.
     *
     * @return the CORS configuration source
     * @author Claude Code
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of(allowedOrigins.split(",")));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        // Lets the browser read cross-origin: Retry-After of a 429 login throttle response (US-7)
        // and Content-Disposition (filename) of the contract download (US-23-BE-3)
        config.setExposedHeaders(List.of("Retry-After", "Content-Disposition"));
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        // Only apply to API paths — WebSocket/SockJS paths handle their own CORS via
        // WebSocketConfig.setAllowedOriginPatterns to avoid duplicate response headers.
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(SecurityConfig.class);
}
