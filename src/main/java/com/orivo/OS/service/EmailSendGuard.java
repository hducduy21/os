package com.orivo.OS.service;

import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.Set;

/**
 * Send-time guard of the outbox worker (SD-epic-5 §4.2): a claimed email is sent only while it is still wanted.
 * The recipient must still exist and be ACTIVE; an invoice reminder ({@code INVOICE_DUE_SOON},
 * {@code INVOICE_OVERDUE}) additionally needs its invoice still PENDING on an ACTIVE project (US-54-BE-2).
 *
 * @author Claude Code
 */
@Component
@RequiredArgsConstructor
public class EmailSendGuard {

    /** Cancel reason stored in {@code last_error} when the recipient is gone or not ACTIVE. */
    public static final String RECIPIENT_NOT_ACTIVE = "RecipientNotActive";
    /** Cancel reason when a reminder's invoice was paid, or its project is no longer ACTIVE, before sending. */
    public static final String REMINDER_NO_LONGER_DUE = "ReminderNoLongerDue";

    private static final Set<String> REMINDER_TYPES = Set.of(NotificationType.INVOICE_DUE_SOON.name(),
            NotificationType.INVOICE_OVERDUE.name());

    private final UserRepository userRepository;
    private final InvoiceRepository invoiceRepository;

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
        if (!active) {
            return Optional.of(RECIPIENT_NOT_ACTIVE);
        }
        if (isReminder(email) && !reminderStillDue(email)) {
            return Optional.of(REMINDER_NO_LONGER_DUE);
        }
        return Optional.empty();
    }

    private static boolean isReminder(ClaimedEmail email) {
        return email.notificationType() != null && REMINDER_TYPES.contains(email.notificationType());
    }

    private boolean reminderStillDue(ClaimedEmail email) {
        // a reminder row always carries its invoice; without one there is nothing to remind about
        return email.invoiceId() != null && invoiceRepository.findWithProjectById(email.invoiceId())
                .map(ReminderStagePolicy::isRemindable)
                .orElse(false);
    }
}
