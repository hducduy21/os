package com.orivo.OS.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Registers {@link ChatEmailProperties} (US-58).
 *
 * @author Claude Code
 */
@Configuration
@EnableConfigurationProperties(ChatEmailProperties.class)
public class ChatEmailConfig {
}
