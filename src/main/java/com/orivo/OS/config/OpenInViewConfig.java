package com.orivo.OS.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Open-in-view as Spring Boot configures it, except for requests that wait for an external server (US-119). With
 * open-in-view the request keeps its database connection from the first query (the access check) until the response is
 * written, so a slow SMTP server would hold connections and could block the whole application. Without it every
 * transaction uses its own {@code EntityManager}; the excluded endpoints must return plain DTOs built inside their
 * transactions. The interceptor bean switches off Boot's own registration.
 *
 * @author Claude Code
 */
@Configuration
public class OpenInViewConfig {

    /** Requests without open-in-view. */
    static final String[] EXCLUDED_PATHS = {"/api/projects/*/contract/sign-code",
            "/api/change-requests/*/appendix/sign-code"};

    /**
     * Creates the interceptor.
     *
     * @return the open-in-view interceptor
     */
    @Bean
    public OpenEntityManagerInViewInterceptor openEntityManagerInViewInterceptor() {
        return new OpenEntityManagerInViewInterceptor();
    }

    /**
     * Registers the interceptor for all other paths.
     *
     * @param interceptor the open-in-view interceptor
     * @return the MVC configuration
     */
    @Bean
    public WebMvcConfigurer openInViewConfigurer(OpenEntityManagerInViewInterceptor interceptor) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addWebRequestInterceptor(interceptor).excludePathPatterns(EXCLUDED_PATHS);
            }
        };
    }
}
