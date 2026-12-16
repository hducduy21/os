package com.fis.OS.service;

import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.UserStatus;
import com.fis.OS.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link EmailSendGuard}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class EmailSendGuardTest {

    @Mock
    private UserRepository userRepository;
    @InjectMocks
    private EmailSendGuard guard;

    private final UUID userId = UUID.randomUUID();

    @ParameterizedTest
    @EnumSource(UserStatus.class)
    void cancelReason_onlyActiveRecipientsAreSent(UserStatus status) {
        when(userRepository.findById(userId)).thenReturn(Optional.of(User.builder().status(status).build()));

        Optional<String> reason = guard.cancelReason(email());

        assertThat(reason).isEqualTo(status == UserStatus.ACTIVE
                ? Optional.empty() : Optional.of(EmailSendGuard.RECIPIENT_NOT_ACTIVE));
    }

    @Test
    void cancelReason_recipientGone_cancels() {
        when(userRepository.findById(userId)).thenReturn(Optional.empty());

        assertThat(guard.cancelReason(email())).contains(EmailSendGuard.RECIPIENT_NOT_ACTIVE);
    }

    private ClaimedEmail email() {
        return new ClaimedEmail(UUID.randomUUID(), userId, "PAYMENT_RECEIVED", null, null, "c@example.com", "s",
                "t", "h", 1);
    }
}
