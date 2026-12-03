package com.fis.OS.config;

import com.fis.OS.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Characterization test (no DB/R2 needed): what status does a {@code @PreAuthorize}
 * denial produce when the real {@link GlobalExceptionHandler} is on the classpath.
 *
 * @author Claude Code
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = MethodSecurityDenialTest.TestConfig.class)
class MethodSecurityDenialTest {

    @org.springframework.beans.factory.annotation.Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void preAuthorizeAllowed_returns200() throws Exception {
        mockMvc.perform(get("/t/customer")).andExpect(status().isOk());
    }

    /**
     * Documents CURRENT behaviour: AccessDeniedException is swallowed by the catch-all
     * {@code @ExceptionHandler(Exception.class)} and returned as 500 instead of 403.
     * When fixed, change the expectation to isForbidden().
     */
    @Test
    @WithMockUser(roles = "CUSTOMER")
    void preAuthorizeDenied_currentlyReturns500NotForbidden() throws Exception {
        mockMvc.perform(get("/t/admin")).andExpect(status().isInternalServerError());
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @EnableMethodSecurity
    static class TestConfig {
        @Bean
        SecurityFilterChain chain(HttpSecurity http) throws Exception {
            http.csrf(c -> c.disable()).authorizeHttpRequests(a -> a.anyRequest().authenticated());
            return http.build();
        }

        @Bean
        GlobalExceptionHandler globalExceptionHandler() {
            return new GlobalExceptionHandler();
        }

        @Bean
        TestController testController() {
            return new TestController();
        }
    }

    @RestController
    static class TestController {
        @GetMapping("/t/customer")
        @PreAuthorize("hasRole('CUSTOMER')")
        String customer() {
            return "ok";
        }

        @GetMapping("/t/admin")
        @PreAuthorize("hasRole('ADMIN')")
        String admin() {
            return "ok";
        }
    }
}
