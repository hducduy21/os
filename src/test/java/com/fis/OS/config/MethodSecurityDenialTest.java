package com.fis.OS.config;

import com.fis.OS.exception.ErrorCode;
import com.fis.OS.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.util.Map;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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

    /** A {@code @PreAuthorize} denial must be a 403, not swallowed by the catch-all handler (BUG-003). */
    @Test
    @WithMockUser(roles = "CUSTOMER")
    void preAuthorizeDenied_returns403() throws Exception {
        mockMvc.perform(get("/t/admin"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(ErrorCode.FORBIDDEN_ACCESS.getMessage()));
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void malformedPathId_returns400() throws Exception {
        mockMvc.perform(get("/t/items/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(ErrorCode.INVALID_REQUEST_PARAMETER.getMessage()));
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void emptyOrMalformedBody_returns400() throws Exception {
        for (String body : new String[]{"", "{not json"}) {
            mockMvc.perform(post("/t/body").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(ErrorCode.MALFORMED_REQUEST_BODY.getMessage()));
        }
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void unsupportedMethod_returns405() throws Exception {
        mockMvc.perform(delete("/t/customer"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.message").value(ErrorCode.METHOD_NOT_ALLOWED.getMessage()));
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

        @GetMapping("/t/items/{id}")
        String item(@PathVariable("id") UUID id) {
            return "ok";
        }

        @PostMapping("/t/body")
        String body(@RequestBody Map<String, String> body) {
            return "ok";
        }
    }
}
