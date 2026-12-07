package com.fis.OS.config;

import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.Role;
import com.fis.OS.entity.enums.UserStatus;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.exception.InvalidTokenException;
import com.fis.OS.repository.ChatChannelMemberRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.messaging.support.MessageHeaderAccessor;

import java.time.Instant;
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
    private StompChannelInterceptor interceptor;
    private User user;

    @BeforeEach
    void setUp() {
        authenticator = mock(AccessTokenAuthenticator.class);
        interceptor = new StompChannelInterceptor(authenticator, mock(ChatChannelMemberRepository.class));
        user = User.builder().id(UUID.randomUUID()).email("a@example.com").password("x")
                .fullName("A").role(Role.CUSTOMER).status(UserStatus.ACTIVE).build();
    }

    private Message<byte[]> connect(String authorization) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        if (authorization != null) {
            accessor.addNativeHeader("Authorization", authorization);
        }
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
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
