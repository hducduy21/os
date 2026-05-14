package com.fis.OS.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * General application beans — kept separate from SecurityConfig to avoid circular dependencies
 * between the password encoder, UserDetailsService, and the security filter chain.
 *
 * @author Claude Code
 */
@Configuration
public class AppConfig {

    /**
     * Password encoder used for hashing and verifying user passwords.
     *
     * @return a BCrypt password encoder
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
