package com.orivo.OS.config;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * Configures STOMP over WebSocket with an in-memory message broker.
 * Clients connect to {@code /ws}, subscribe to {@code /topic/channel/{id}},
 * and publish to {@code /app/chat/{id}}.
 *
 * <p>This config is the sole CORS handler for {@code /ws/**} paths. Spring Security's
 * CorsFilter is scoped to {@code /api/**} only, preventing duplicate CORS headers.
 *
 * @author Claude Code
 */
@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final StompChannelInterceptor stompChannelInterceptor;

    @Value("${app.cors.allowed-origins}")
    private String allowedOrigins;

    /**
     * Registers the STOMP WebSocket endpoint. SockJS is enabled as a fallback
     * for browsers that do not support native WebSockets.
     * Allowed origins are sourced from {@code app.cors.allowed-origins} so that
     * WebSocket and REST CORS stay in sync.
     *
     * @param registry the endpoint registry
     */
    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns(allowedOrigins.split(","))
                .withSockJS();
    }

    /**
     * Configures the in-memory simple broker for {@code /topic} and {@code /queue},
     * sets the application destination prefix to {@code /app}, and enables user-specific
     * destinations under {@code /user} for targeted push notifications (e.g. unread counts).
     *
     * @param registry the message broker registry
     */
    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic", "/queue");
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
    }

    /**
     * Registers the JWT authentication interceptor on the inbound STOMP channel.
     *
     * @param registration the channel registration
     */
    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(stompChannelInterceptor);
    }
}
