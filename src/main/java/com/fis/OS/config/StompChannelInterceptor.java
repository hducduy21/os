package com.fis.OS.config;

import com.fis.OS.repository.ChatChannelMemberRepository;
import com.fis.OS.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.UUID;

/**
 * STOMP channel interceptor that authenticates connections via JWT and validates
 * channel membership on subscription.
 *
 * @author Claude Code
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class StompChannelInterceptor implements ChannelInterceptor {

    private static final String CHANNEL_TOPIC_PREFIX = "/topic/channel/";

    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final ChatChannelMemberRepository memberRepository;

    /**
     * Intercepts inbound STOMP frames to enforce JWT auth on CONNECT
     * and membership checks on SUBSCRIBE.
     *
     * @param message the STOMP message
     * @param channel the message channel
     * @return the message (pass-through) or throws on auth failure
     */
    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor =
                MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) return message;

        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            authenticateConnection(accessor);
        }

        if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            validateSubscription(accessor);
        }

        return message;
    }

    private void authenticateConnection(StompHeaderAccessor accessor) {
        log.info("authenticateConnection - start");
        String authHeader = accessor.getFirstNativeHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            throw new MessagingException("Missing or invalid Authorization header");
        }
        String token = authHeader.substring(7);
        try {
            String email = jwtService.extractUsername(token);
            UserDetails userDetails = userRepository.findByEmail(email)
                    .orElseThrow(() -> new MessagingException("User not found: " + email));
            if (!jwtService.isTokenValid(token, userDetails)) {
                throw new MessagingException("JWT token is expired or invalid");
            }
            UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                    userDetails, null, userDetails.getAuthorities());
            accessor.setUser(auth);
        } catch (MessagingException e) {
            throw e;
        } catch (Exception e) {
            log.warn("authenticateConnection - token validation failed: {}", e.getMessage());
            throw new MessagingException("Authentication failed");
        }
        log.info("authenticateConnection - end");
    }

    private void validateSubscription(StompHeaderAccessor accessor) {
        String destination = accessor.getDestination();
        if (destination == null || !destination.startsWith(CHANNEL_TOPIC_PREFIX)) return;

        log.info("validateSubscription - start for destination: {}", destination);
        try {
            UUID channelId = UUID.fromString(destination.substring(CHANNEL_TOPIC_PREFIX.length()));
            Principal principal = accessor.getUser();
            if (principal == null) {
                throw new MessagingException("Not authenticated");
            }
            if (!memberRepository.existsByChannelIdAndUserEmail(channelId, principal.getName())) {
                throw new MessagingException("Access denied to channel " + channelId);
            }
        } catch (IllegalArgumentException e) {
            // Non-UUID suffix — not a channel subscription, allow through
        }
        log.info("validateSubscription - end");
    }
}
