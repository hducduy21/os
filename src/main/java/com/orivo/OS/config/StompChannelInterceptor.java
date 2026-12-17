package com.orivo.OS.config;

import com.orivo.OS.repository.ChatChannelMemberRepository;
import com.orivo.OS.entity.User;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.InvalidTokenException;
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
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.UUID;

/**
 * STOMP channel interceptor that authenticates CONNECT with an access token through
 * {@link AccessTokenAuthenticator} (refresh, untyped, expired or tampered tokens are rejected with
 * an ERROR frame; a BANNED / not-ACTIVE account gets an ERROR frame whose message is the error code
 * {@code ACCOUNT_BANNED} / {@code ACCOUNT_DISABLED}, US-4), stores the token expiry and user id in
 * the session attributes, re-validates the session on every SEND and SUBSCRIBE (US-6: ERROR frame
 * {@code TOKEN_EXPIRED} / {@code ACCOUNT_BANNED} / {@code ACCOUNT_DISABLED} / {@code UNAUTHORIZED},
 * frame dropped) and validates channel membership on subscription.
 *
 * @author Claude Code
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class StompChannelInterceptor implements ChannelInterceptor {

    private static final String CHANNEL_TOPIC_PREFIX = "/topic/channel/";

    private final AccessTokenAuthenticator accessTokenAuthenticator;
    private final ChatChannelMemberRepository memberRepository;

    /**
     * Intercepts inbound STOMP frames to enforce JWT auth on CONNECT, session re-validation on
     * SEND / SUBSCRIBE and membership checks on SUBSCRIBE.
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

        StompCommand command = accessor.getCommand();
        if (StompCommand.CONNECT.equals(command)) {
            authenticateConnection(accessor);
        }

        if (StompCommand.SEND.equals(command) || StompCommand.SUBSCRIBE.equals(command)) {
            // US-6: throws MessagingException(code) -> ERROR frame, frame dropped.
            accessTokenAuthenticator.revalidate(accessor.getSessionAttributes());
        }

        if (StompCommand.SUBSCRIBE.equals(command)) {
            validateSubscription(accessor);
        }

        return message;
    }

    private void authenticateConnection(StompHeaderAccessor accessor) {
        log.info("authenticateConnection - start");
        String token = AccessTokenAuthenticator.bearerTokenOf(accessor.getFirstNativeHeader("Authorization"));
        if (token == null) {
            throw new MessagingException("Missing or invalid Authorization header");
        }
        try {
            AuthenticatedPrincipal principal = accessTokenAuthenticator.authenticate(token);
            User user = principal.user();
            AccessTokenAuthenticator.storeSession(accessor.getSessionAttributes(), principal);
            accessor.setUser(new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
        } catch (InvalidTokenException e) {
            // Never log the token itself.
            log.warn("authenticateConnection - bearer rejected: {}", e.getMessage());
            throw new MessagingException("Authentication failed");
        } catch (AppException e) {
            // Status rejection (UserStatusPolicy): the ERROR frame message is the code itself.
            log.warn("authenticateConnection - account rejected: {}", e.getErrorCode());
            throw new MessagingException(e.getErrorCode().name());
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
