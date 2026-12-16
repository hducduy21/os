package com.fis.OS.service;

import com.fis.OS.entity.enums.UserStatus;
import com.fis.OS.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Send-time guard of the outbox worker (SD-epic-5 §4.2): a claimed email is sent only while it is still wanted.
 * Today: the recipient must still exist and be ACTIVE. The reminder rule (invoice still PENDING, project ACTIVE)
 * is added here by US-54.
 *
 * @author Claude Code
 */
@Component
@RequiredArgsConstructor
public class EmailSendGuard {

    /** Cancel reason stored in {@code last_error} when the recipient is gone or not ACTIVE. */
    public static final String RECIPIENT_NOT_ACTIVE = "RecipientNotActive";

    private final UserRepository userRepository;

    /**
     * Checks the claimed email.
     *
     * @param email the claimed row
     * @return empty when the email may be sent, else the log-safe cancel reason
     * @author Claude Code
     */
    @Transactional(readOnly = true)
    public Optional<String> cancelReason(ClaimedEmail email) {
        boolean active = userRepository.findById(email.recipientUserId())
                .map(user -> user.getStatus() == UserStatus.ACTIVE)
                .orElse(false);
        return active ? Optional.empty() : Optional.of(RECIPIENT_NOT_ACTIVE);
    }
}
