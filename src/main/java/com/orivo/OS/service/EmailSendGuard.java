package com.orivo.OS.service;

import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ProjectLeadLinkState;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.entity.ChatChannelMember;
import com.orivo.OS.repository.ChatChannelMemberRepository;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.repository.ProjectLeadRepository;
import com.orivo.OS.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Set;

/**
 * Send-time guard of the outbox worker (SD-epic-5 §4.2): a claimed email is sent only while it is still wanted.
 * The recipient must still exist and be ACTIVE; an invoice reminder ({@code INVOICE_DUE_SOON},
 * {@code INVOICE_OVERDUE}) additionally needs its invoice still remindable
 * ({@link ReminderStagePolicy#isRemindable}, US-54-BE-2, US-124). A chat
 * email ({@code CHAT_UNREAD_MESSAGES}, US-58, SD-epic-5 §14.4) needs the recipient still a member of its channel and
 * the channel not read since the email was queued. An email of a project lead (US-104, SD-epic-10 §4.4) needs only the
 * lead still {@code SHARED} with an active link; the user rules are skipped.
 *
 * @author Claude Code
 */
@Component
@RequiredArgsConstructor
public class EmailSendGuard {

    /** Cancel reason stored in {@code last_error} when the recipient is gone or not ACTIVE. */
    public static final String RECIPIENT_NOT_ACTIVE = "RecipientNotActive";
    /** Cancel reason when a reminder's invoice was paid, or its project paused, cancelled or finished, before sending. */
    public static final String REMINDER_NO_LONGER_DUE = "ReminderNoLongerDue";

    /** Cancel reason when the recipient of a chat email is no longer a member of its channel (US-58). */
    public static final String NOT_CHANNEL_MEMBER = "NotChannelMember";
    /** Cancel reason when the recipient read the channel after the chat email was queued (US-58 AC2). */
    public static final String CHAT_ALREADY_READ = "ChatAlreadyRead";
    /** Cancel reason when a lead was closed, or its link revoked or expired, after its email was queued (US-104). */
    public static final String LEAD_LINK_NOT_ACTIVE = "LeadLinkNotActive";

    private static final Set<String> REMINDER_TYPES = Set.of(NotificationType.INVOICE_DUE_SOON.name(),
            NotificationType.INVOICE_OVERDUE.name());

    private final UserRepository userRepository;
    private final InvoiceRepository invoiceRepository;
    private final ChatChannelMemberRepository chatChannelMemberRepository;
    private final ProjectLeadRepository projectLeadRepository;
    private final Clock clock;

    /**
     * Checks the claimed email.
     *
     * @param email the claimed row
     * @return empty when the email may be sent, else the log-safe cancel reason
     * @author Claude Code
     */
    @Transactional(readOnly = true)
    public Optional<String> cancelReason(ClaimedEmail email) {
        if (email.projectLeadId() != null) {
            // the contact of a lead has no account: only the lead decides
            return leadLinkActive(email) ? Optional.empty() : Optional.of(LEAD_LINK_NOT_ACTIVE);
        }
        boolean active = userRepository.findById(email.recipientUserId())
                .map(user -> user.getStatus() == UserStatus.ACTIVE)
                .orElse(false);
        if (!active) {
            return Optional.of(RECIPIENT_NOT_ACTIVE);
        }
        if (isReminder(email) && !reminderStillDue(email)) {
            return Optional.of(REMINDER_NO_LONGER_DUE);
        }
        if (ChatUnreadEmailRenderer.NOTIFICATION_TYPE.equals(email.notificationType())) {
            return chatCancelReason(email);
        }
        return Optional.empty();
    }

    private Optional<String> chatCancelReason(ClaimedEmail email) {
        if (email.chatChannelId() == null) {
            // channel deleted (FK set null): nobody can open the conversation any more
            return Optional.of(NOT_CHANNEL_MEMBER);
        }
        Optional<ChatChannelMember> member = chatChannelMemberRepository
                .findByChannelIdAndUserId(email.chatChannelId(), email.recipientUserId());
        if (member.isEmpty()) {
            return Optional.of(NOT_CHANNEL_MEMBER);
        }
        LocalDateTime lastReadAt = member.get().getLastReadAt();
        if (lastReadAt != null && email.createdAt() != null && !lastReadAt.isBefore(email.createdAt())) {
            return Optional.of(CHAT_ALREADY_READ);
        }
        return Optional.empty();
    }

    private boolean leadLinkActive(ClaimedEmail email) {
        return projectLeadRepository.findById(email.projectLeadId())
                .map(lead -> lead.getStatus() == ProjectLeadStatus.SHARED
                        && lead.linkState(AppTime.nowUtc(clock)) == ProjectLeadLinkState.ACTIVE)
                .orElse(false);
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
