package com.orivo.OS.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.ZoneId;

/**
 * General application beans — kept separate from SecurityConfig to avoid circular dependencies
 * between the password encoder, UserDetailsService, and the security filter chain.
 *
 * @author Claude Code
 */
@Configuration
@EnableConfigurationProperties({LoginThrottleProperties.class, LeadProperties.class, SignCodeProperties.class})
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

    /**
     * Business clock (Vietnam time) used for dates printed on documents such as the contract.
     *
     * @return a system clock in Asia/Ho_Chi_Minh
     */
    @Bean
    public Clock clock() {
        return Clock.system(ZoneId.of("Asia/Ho_Chi_Minh"));
    }
}
