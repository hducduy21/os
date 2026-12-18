package com.orivo.OS.service.impl;

import com.orivo.OS.config.MailDeliveryGate;
import com.orivo.OS.entity.ChatChannel;
import com.orivo.OS.entity.ChatChannelMember;
import com.orivo.OS.entity.ChatMessage;
import com.orivo.OS.entity.EmailOutbox;
import com.orivo.OS.entity.NotificationPreference;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ChannelType;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.NotificationAudience;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.repository.ChatChannelMemberRepository;
import com.orivo.OS.repository.ChatMessageRepository;
import com.orivo.OS.repository.EmailOutboxRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.ChatUnreadEmailRenderer;
import com.orivo.OS.service.ChatUnreadEmailTx.Outcome;
import com.orivo.OS.service.EffectiveNotificationPreferences;
import com.orivo.OS.service.NotificationPreferencePolicy;
import com.orivo.OS.service.RenderedEmail;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link ChatUnreadEmailTxImpl} (US-58-BE-1, SD-epic-5 §14.2-14.3, §14.8): window timing with fixed
 * times, watermark rules, eligibility, mail disabled, dedup.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ChatUnreadEmailTxImplTest {

    private static final Duration DELAY = Duration.ofMinutes(5);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 18, 10, 0);

    @Mock
    private ChatChannelMemberRepository memberRepository;
    @Mock
    private ChatMessageRepository messageRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private EmailOutboxRepository emailOutboxRepository;
    @Mock
    private NotificationPreferencePolicy preferencePolicy;
    @Mock
    private MailDeliveryGate mailGate;
    @Mock
    private ChatUnreadEmailRenderer renderer;
    @InjectMocks
    private ChatUnreadEmailTxImpl tx;

    private final UUID memberId = UUID.randomUUID();
    private final UUID channelId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final LocalDateTime joinedAt = NOW.minusDays(2);
    private ChatChannel channel;
    private ChatChannelMember member;
    private User user;

    @BeforeEach
    void setUp() {
        channel = ChatChannel.builder().id(channelId).type(ChannelType.PROJECT)
                .project(Project.builder().id(UUID.randomUUID()).name("Shop").code("ORV-2026-0001").build()).build();
        user = User.builder().id(userId).email(" an@example.com ").fullName("An").role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE).build();
        member = ChatChannelMember.builder().id(memberId).channel(channel).user(user).joinedAt(joinedAt).build();
    }

    // ---- locking / window ----

    @Test
    void process_rowLockedElsewhere_skipsWithoutAnyRead() {
        when(memberRepository.lockForChatEmail(memberId)).thenReturn(Optional.empty());

        assertThat(tx.process(memberId, NOW, DELAY)).isEqualTo(Outcome.SKIPPED_LOCKED);

        verifyNoInteractions(messageRepository, emailOutboxRepository, renderer);
        verify(memberRepository, never()).updateLastEmailedAt(any(), any());
    }

    @Test
    void process_nothingPending_doesNothingAndKeepsWatermark() {
        lockMember();
        when(messageRepository.findOldestPendingForEmail(channelId, userId, joinedAt, NOW)).thenReturn(null);

        assertThat(tx.process(memberId, NOW, DELAY)).isEqualTo(Outcome.NOTHING_PENDING);

        verify(memberRepository, never()).updateLastEmailedAt(any(), any());
        verifyNoInteractions(emailOutboxRepository);
    }

    @Test
    void process_oldestMessageYoungerThanDelay_windowStaysOpen() {
        lockMember();
        when(messageRepository.findOldestPendingForEmail(channelId, userId, joinedAt, NOW))
                .thenReturn(NOW.minus(DELAY).plusSeconds(1));

        assertThat(tx.process(memberId, NOW, DELAY)).isEqualTo(Outcome.WINDOW_OPEN);

        verify(memberRepository, never()).updateLastEmailedAt(any(), any());
        verifyNoInteractions(emailOutboxRepository);
    }

    @Test
    void process_oldestMessageExactlyDelayOld_windowIsOver() {
        lockMember();
        eligible();
        pending(NOW.minus(DELAY), 1, message(NOW.minus(DELAY)));
        stubRender();

        assertThat(tx.process(memberId, NOW, DELAY)).isEqualTo(Outcome.QUEUED);
    }

    // ---- queue ----

    @Test
    void process_threeMessagesOneWindow_queuesOneEmailAndAdvancesWatermarkToNewest() {
        lockMember();
        eligible();
        ChatMessage m3 = message(NOW.minusMinutes(6));
        ChatMessage m2 = message(NOW.minusMinutes(7));
        ChatMessage m1 = message(NOW.minusMinutes(8));
        pending(m1.getCreatedAt(), 3, m3, m2, m1);
        stubRender();

        assertThat(tx.process(memberId, NOW, DELAY)).isEqualTo(Outcome.QUEUED);

        ArgumentCaptor<EmailOutbox> row = ArgumentCaptor.forClass(EmailOutbox.class);
        verify(emailOutboxRepository).saveAndFlush(row.capture());
        EmailOutbox saved = row.getValue();
        assertThat(saved.getRecipientUserId()).isEqualTo(userId);
        assertThat(saved.getToEmail()).isEqualTo("an@example.com");
        assertThat(saved.getNotificationType()).isEqualTo("CHAT_UNREAD_MESSAGES");
        assertThat(saved.getDedupKey()).isEqualTo("CHAT:" + channelId + ":" + m3.getId());
        assertThat(saved.getChatChannelId()).isEqualTo(channelId);
        assertThat(saved.getProjectId()).isEqualTo(channel.getProject().getId());
        assertThat(saved.getLanguage()).isEqualTo("vi");
        assertThat(saved.getSubject()).isEqualTo("subj");
        verify(memberRepository).updateLastEmailedAt(memberId, m3.getCreatedAt());
        ArgumentCaptor<ChatUnreadEmailRenderer.Request> req =
                ArgumentCaptor.forClass(ChatUnreadEmailRenderer.Request.class);
        verify(renderer).render(req.capture());
        assertThat(req.getValue().totalCount()).isEqualTo(3);
        assertThat(req.getValue().newestMessages()).hasSize(3);
        assertThat(req.getValue().audience()).isEqualTo(NotificationAudience.OWNER);
        assertThat(req.getValue().projectName()).isEqualTo("Shop");
        assertThat(req.getValue().channelType()).isEqualTo(ChannelType.PROJECT);
    }

    @Test
    void process_messagesLimitedToRendererMaxShown() {
        lockMember();
        eligible();
        ChatMessage newest = message(NOW.minusMinutes(6));
        when(messageRepository.findOldestPendingForEmail(channelId, userId, joinedAt, NOW))
                .thenReturn(NOW.minusMinutes(30));
        when(messageRepository.countPendingForEmail(channelId, userId, joinedAt, NOW)).thenReturn(40L);
        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        when(messageRepository.findNewestPendingForEmail(eq(channelId), eq(userId), eq(joinedAt), eq(NOW),
                page.capture())).thenReturn(List.of(newest));
        stubRender();

        tx.process(memberId, NOW, DELAY);

        assertThat(page.getValue().getPageSize()).isEqualTo(ChatUnreadEmailRenderer.MAX_SHOWN);
        assertThat(page.getValue().getPageNumber()).isZero();
    }

    @Test
    void process_secondWindow_countsOnlyMessagesAfterAdvancedWatermark() {
        LocalDateTime emailed = NOW.minusMinutes(20);
        ReflectionLastEmailed.set(member, emailed);
        lockMember();
        eligible();
        ChatMessage fresh = message(NOW.minusMinutes(6));
        when(messageRepository.findOldestPendingForEmail(channelId, userId, emailed, NOW))
                .thenReturn(fresh.getCreatedAt());
        when(messageRepository.countPendingForEmail(channelId, userId, emailed, NOW)).thenReturn(1L);
        when(messageRepository.findNewestPendingForEmail(eq(channelId), eq(userId), eq(emailed), eq(NOW), any()))
                .thenReturn(List.of(fresh));
        stubRender();

        assertThat(tx.process(memberId, NOW, DELAY)).isEqualTo(Outcome.QUEUED);
    }

    @Test
    void process_adminRecipient_rendersForAdminAudience() {
        user.setRole(Role.ADMIN);
        lockMember();
        eligible();
        pending(NOW.minusMinutes(9), 1, message(NOW.minusMinutes(9)));
        stubRender();

        tx.process(memberId, NOW, DELAY);

        ArgumentCaptor<ChatUnreadEmailRenderer.Request> req =
                ArgumentCaptor.forClass(ChatUnreadEmailRenderer.Request.class);
        verify(renderer).render(req.capture());
        assertThat(req.getValue().audience()).isEqualTo(NotificationAudience.ADMINS);
    }

    @Test
    void process_supportChannel_hasNoProjectIdAndNoProjectLabel() {
        channel.setType(ChannelType.SUPPORT);
        channel.setProject(null);
        lockMember();
        eligible();
        pending(NOW.minusMinutes(9), 1, message(NOW.minusMinutes(9)));
        stubRender();

        tx.process(memberId, NOW, DELAY);

        ArgumentCaptor<EmailOutbox> row = ArgumentCaptor.forClass(EmailOutbox.class);
        verify(emailOutboxRepository).saveAndFlush(row.capture());
        assertThat(row.getValue().getProjectId()).isNull();
        assertThat(row.getValue().getChatChannelId()).isEqualTo(channelId);
    }

    @Test
    void process_existingDedupKey_isDuplicateAndWatermarkStillAdvances() {
        lockMember();
        eligible();
        ChatMessage m = message(NOW.minusMinutes(9));
        pending(m.getCreatedAt(), 1, m);
        when(emailOutboxRepository.existsByRecipientUserIdAndDedupKey(userId,
                "CHAT:" + channelId + ":" + m.getId())).thenReturn(true);

        assertThat(tx.process(memberId, NOW, DELAY)).isEqualTo(Outcome.DUPLICATE);

        verify(emailOutboxRepository, never()).saveAndFlush(any());
        verify(memberRepository).updateLastEmailedAt(memberId, m.getCreatedAt());
    }

    // ---- eligibility: nothing queued, watermark advanced ----

    @Test
    void process_mailDisabled_advancesWatermarkOnlyAndLoadsNoRecipient() {
        lockMember();
        ChatMessage m = message(NOW.minusMinutes(9));
        pending(m.getCreatedAt(), 1, m);
        when(mailGate.isEnabled()).thenReturn(false);

        assertThat(tx.process(memberId, NOW, DELAY)).isEqualTo(Outcome.SKIPPED_NOT_ELIGIBLE);

        verify(memberRepository).updateLastEmailedAt(memberId, m.getCreatedAt());
        verifyNoInteractions(emailOutboxRepository, renderer, userRepository);
    }

    @ParameterizedTest
    @EnumSource(value = UserStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void process_recipientNotActive_noEmailWatermarkAdvanced(UserStatus status) {
        user.setStatus(status);
        lockMember();
        when(mailGate.isEnabled()).thenReturn(true);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        ChatMessage m = message(NOW.minusMinutes(9));
        pending(m.getCreatedAt(), 1, m);

        assertThat(tx.process(memberId, NOW, DELAY)).isEqualTo(Outcome.SKIPPED_NOT_ELIGIBLE);

        verify(memberRepository).updateLastEmailedAt(memberId, m.getCreatedAt());
        verify(emailOutboxRepository, never()).saveAndFlush(any());
        verifyNoInteractions(renderer);
    }

    @Test
    void process_recipientWithoutEmailOrDeleted_noEmailWatermarkAdvanced() {
        lockMember();
        when(mailGate.isEnabled()).thenReturn(true);
        user.setEmail("  ");
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        ChatMessage m = message(NOW.minusMinutes(9));
        pending(m.getCreatedAt(), 1, m);

        assertThat(tx.process(memberId, NOW, DELAY)).isEqualTo(Outcome.SKIPPED_NOT_ELIGIBLE);

        when(userRepository.findById(userId)).thenReturn(Optional.empty());
        assertThat(tx.process(memberId, NOW, DELAY)).isEqualTo(Outcome.SKIPPED_NOT_ELIGIBLE);
        verify(emailOutboxRepository, never()).saveAndFlush(any());
    }

    @Test
    void process_toggleOff_noEmailWatermarkAdvanced() {
        lockMember();
        when(mailGate.isEnabled()).thenReturn(true);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(preferencePolicy.of(userId)).thenReturn(prefs(false));
        ChatMessage m = message(NOW.minusMinutes(9));
        pending(m.getCreatedAt(), 1, m);

        assertThat(tx.process(memberId, NOW, DELAY)).isEqualTo(Outcome.SKIPPED_NOT_ELIGIBLE);

        verify(memberRepository).updateLastEmailedAt(memberId, m.getCreatedAt());
        verify(emailOutboxRepository, never()).saveAndFlush(any());
        verifyNoInteractions(renderer);
    }

    // ---- watermark ----

    @Test
    void watermarkOf_isGreatestOfLastReadAndEmailedOrJoined() {
        LocalDateTime joined = LocalDateTime.of(2026, 12, 1, 0, 0);
        LocalDateTime emailed = LocalDateTime.of(2026, 12, 5, 0, 0);
        LocalDateTime read = LocalDateTime.of(2026, 12, 9, 0, 0);

        // never emailed, never read -> joinedAt
        assertThat(ChatUnreadEmailTxImpl.watermarkOf(chatMember(joined, null, null))).isEqualTo(joined);
        // emailed replaces joinedAt
        assertThat(ChatUnreadEmailTxImpl.watermarkOf(chatMember(joined, null, emailed))).isEqualTo(emailed);
        // read after email -> read wins
        assertThat(ChatUnreadEmailTxImpl.watermarkOf(chatMember(joined, read, emailed))).isEqualTo(read);
        // read before email -> email wins
        assertThat(ChatUnreadEmailTxImpl.watermarkOf(chatMember(joined, joined.plusDays(1), emailed)))
                .isEqualTo(emailed);
        // read but never emailed -> greatest(read, joined)
        assertThat(ChatUnreadEmailTxImpl.watermarkOf(chatMember(joined, read, null))).isEqualTo(read);
        assertThat(ChatUnreadEmailTxImpl.watermarkOf(chatMember(joined, joined.minusDays(1), null)))
                .isEqualTo(joined);
    }

    @Test
    void dedupKey_isChannelAndNewestMessage() {
        UUID message = UUID.randomUUID();

        assertThat(ChatUnreadEmailTxImpl.dedupKey(channelId, message)).isEqualTo("CHAT:" + channelId + ":" + message);
    }

    // ---- helpers ----

    private void lockMember() {
        when(memberRepository.lockForChatEmail(memberId)).thenReturn(Optional.of(member));
    }

    private void eligible() {
        when(mailGate.isEnabled()).thenReturn(true);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(preferencePolicy.of(userId)).thenReturn(prefs(true));
    }

    private void stubRender() {
        when(renderer.render(any())).thenReturn(new RenderedEmail("subj", "text", "html"));
    }

    private void pending(LocalDateTime oldest, long total, ChatMessage... newestFirst) {
        LocalDateTime watermark = ChatUnreadEmailTxImpl.watermarkOf(member);
        when(messageRepository.findOldestPendingForEmail(channelId, userId, watermark, NOW)).thenReturn(oldest);
        when(messageRepository.countPendingForEmail(channelId, userId, watermark, NOW)).thenReturn(total);
        when(messageRepository.findNewestPendingForEmail(eq(channelId), eq(userId), eq(watermark), eq(NOW), any()))
                .thenReturn(List.of(newestFirst));
    }

    private ChatMessage message(LocalDateTime createdAt) {
        User sender = User.builder().id(UUID.randomUUID()).fullName("Linh").role(Role.ADMIN).build();
        return ChatMessage.builder().id(UUID.randomUUID()).channel(channel).sender(sender).content("hi")
                .createdAt(createdAt).build();
    }

    private ChatChannelMember chatMember(LocalDateTime joined, LocalDateTime read, LocalDateTime emailed) {
        ChatChannelMember m = ChatChannelMember.builder().joinedAt(joined).lastReadAt(read).build();
        ReflectionLastEmailed.set(m, emailed);
        return m;
    }

    private static EffectiveNotificationPreferences prefs(boolean teamMessagesEmail) {
        return EffectiveNotificationPreferences.from(NotificationPreference.builder()
                .teamMessagesEmail(teamMessagesEmail).emailLanguage(EmailLanguage.VI).build());
    }

    /** {@code last_emailed_at} has no builder-visible setter issue; set it through the Lombok setter. */
    private static final class ReflectionLastEmailed {
        static void set(ChatChannelMember member, LocalDateTime value) {
            member.setLastEmailedAt(value);
        }
    }
}
