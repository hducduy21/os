package com.orivo.OS.config;

import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.InvalidTokenException;
import com.orivo.OS.repository.ChatChannelMemberRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.messaging.support.MessageHeaderAccessor;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link StompChannelInterceptor} CONNECT authentication.
 *
 * @author Claude Code
 */
class StompChannelInterceptorTest {

    private AccessTokenAuthenticator authenticator;
    private ChatChannelMemberRepository memberRepository;
    private StompChannelInterceptor interceptor;
    private User user;

    @BeforeEach
    void setUp() {
        authenticator = mock(AccessTokenAuthenticator.class);
        memberRepository = mock(ChatChannelMemberRepository.class);
        interceptor = new StompChannelInterceptor(authenticator, memberRepository);
        user = User.builder().id(UUID.randomUUID()).email("a@example.com").password("x")
                .fullName("A").role(Role.CUSTOMER).status(UserStatus.ACTIVE).build();
    }

    private Message<byte[]> connect(String authorization) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        if (authorization != null) {
            accessor.addNativeHeader("Authorization", authorization);
        }
        accessor.setSessionAttributes(new HashMap<>());
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private Message<byte[]> frame(StompCommand command, String destination, Map<String, Object> attrs) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
        if (destination != null) accessor.setDestination(destination);
        accessor.setSessionAttributes(attrs);
        accessor.setUser(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                user, null, user.getAuthorities()));
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    @Test
    void connect_storesExpiryAndUserIdInSessionAttributes() {
        Instant exp = Instant.parse("2026-12-07T10:15:00Z");
        when(authenticator.authenticate("tok")).thenReturn(new AuthenticatedPrincipal(user, exp));
        Message<byte[]> message = connect("Bearer tok");

        interceptor.preSend(message, null);

        Map<String, Object> attrs = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class)
                .getSessionAttributes();
        assertThat(attrs).containsEntry(AccessTokenAuthenticator.SESSION_USER_ID, user.getId())
                .containsEntry(AccessTokenAuthenticator.SESSION_EXPIRES_AT, exp);
        verify(authenticator, never()).revalidate(any());
    }

    @Test
    void connect_withoutSessionAttributes_unauthorized() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        accessor.addNativeHeader("Authorization", "Bearer tok");
        accessor.setLeaveMutable(true);
        when(authenticator.authenticate("tok")).thenReturn(new AuthenticatedPrincipal(user, Instant.now()));

        assertThatThrownBy(() -> interceptor.preSend(
                MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders()), null))
                .isInstanceOf(MessagingException.class).hasMessage("UNAUTHORIZED");
    }

    @Test
    void send_validSession_passesAndRevalidatesOnce() {
        Map<String, Object> attrs = new HashMap<>();
        Message<byte[]> message = frame(StompCommand.SEND, "/app/chat.send", attrs);

        assertThat(interceptor.preSend(message, null)).isSameAs(message);

        verify(authenticator, times(1)).revalidate(attrs);
        verifyNoInteractions(memberRepository);
    }

    @Test
    void sendAndSubscribe_revalidationFails_codeBecomesErrorMessageAndFrameDropped() {
        for (String code : new String[]{"TOKEN_EXPIRED", "ACCOUNT_BANNED", "ACCOUNT_DISABLED", "UNAUTHORIZED"}) {
            for (StompCommand command : new StompCommand[]{StompCommand.SEND, StompCommand.SUBSCRIBE}) {
                reset(authenticator);
                when(authenticator.revalidate(any())).thenThrow(new MessagingException(code));
                String dest = command == StompCommand.SEND ? "/app/chat.send"
                        : "/topic/channel/" + UUID.randomUUID();

                assertThatThrownBy(() -> interceptor.preSend(frame(command, dest, new HashMap<>()), null))
                        .isInstanceOf(MessagingException.class).hasMessage(code);
            }
        }
        verifyNoInteractions(memberRepository);
    }

    @Test
    void subscribe_validSessionMember_passes() {
        UUID channelId = UUID.randomUUID();
        when(memberRepository.existsByChannelIdAndUserEmail(channelId, "a@example.com")).thenReturn(true);
        Message<byte[]> message = frame(StompCommand.SUBSCRIBE, "/topic/channel/" + channelId, new HashMap<>());

        assertThat(interceptor.preSend(message, null)).isSameAs(message);

        verify(authenticator, times(1)).revalidate(any());
    }

    @Test
    void subscribe_validSessionNonMember_stillDenied() {
        UUID channelId = UUID.randomUUID();
        when(memberRepository.existsByChannelIdAndUserEmail(channelId, "a@example.com")).thenReturn(false);

        assertThatThrownBy(() -> interceptor.preSend(
                frame(StompCommand.SUBSCRIBE, "/topic/channel/" + channelId, new HashMap<>()), null))
                .isInstanceOf(MessagingException.class).hasMessageContaining("Access denied");
    }

    @Test
    void otherCommands_notRevalidated() {
        interceptor.preSend(frame(StompCommand.UNSUBSCRIBE, null, new HashMap<>()), null);
        interceptor.preSend(frame(StompCommand.DISCONNECT, null, new HashMap<>()), null);

        verifyNoInteractions(authenticator);
    }

    @Test
    void connect_accessToken_setsUser() {
        when(authenticator.authenticate("tok")).thenReturn(new AuthenticatedPrincipal(user, Instant.now()));
        Message<byte[]> message = connect("Bearer tok");

        Message<?> result = interceptor.preSend(message, null);

        assertThat(result).isSameAs(message);
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        assertThat(accessor.getUser()).isNotNull();
        assertThat(((org.springframework.security.authentication.UsernamePasswordAuthenticationToken)
                accessor.getUser()).getPrincipal()).isSameAs(user);
    }

    @Test
    void connect_refreshUntypedExpiredOrTampered_throwsAuthenticationFailed() {
        for (String reason : new String[]{"not an access token", "expired", "invalid (SignatureException)"}) {
            reset(authenticator);
            when(authenticator.authenticate("tok")).thenThrow(new InvalidTokenException(reason));

            assertThatThrownBy(() -> interceptor.preSend(connect("Bearer tok"), null))
                    .isInstanceOf(MessagingException.class)
                    .hasMessage("Authentication failed");
        }
    }

    @Test
    void connect_missingOrNonBearerHeader_throwsWithoutAuthenticating() {
        assertThatThrownBy(() -> interceptor.preSend(connect(null), null))
                .isInstanceOf(MessagingException.class);
        assertThatThrownBy(() -> interceptor.preSend(connect("Basic abc"), null))
                .isInstanceOf(MessagingException.class);
        assertThatThrownBy(() -> interceptor.preSend(connect("Bearer "), null))
                .isInstanceOf(MessagingException.class);

        verifyNoInteractions(authenticator);
    }

    @Test
    void connect_bannedOrDisabledAccount_throwsMessagingExceptionWithCode() {
        for (ErrorCode code : new ErrorCode[]{ErrorCode.ACCOUNT_BANNED, ErrorCode.ACCOUNT_DISABLED}) {
            reset(authenticator);
            when(authenticator.authenticate("tok")).thenThrow(new AppException(code));

            assertThatThrownBy(() -> interceptor.preSend(connect("Bearer tok"), null))
                    .isInstanceOf(MessagingException.class)
                    .hasMessage(code.name());
        }
    }

    @Test
    void connect_bannedAccount_doesNotSetUser() {
        when(authenticator.authenticate("tok")).thenThrow(new AppException(ErrorCode.ACCOUNT_BANNED));
        Message<byte[]> message = connect("Bearer tok");

        assertThatThrownBy(() -> interceptor.preSend(message, null)).isInstanceOf(MessagingException.class);

        assertThat(MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class).getUser()).isNull();
    }
}
