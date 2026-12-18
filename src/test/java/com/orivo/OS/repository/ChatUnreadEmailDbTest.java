package com.orivo.OS.repository;

import com.orivo.OS.config.MailDeliveryGate;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.ChatUnreadEmailTx;
import com.orivo.OS.service.ChatUnreadEmailTx.Outcome;
import com.orivo.OS.service.impl.ChatUnreadEmailJob;
import com.orivo.OS.support.TestDatabaseGuard;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Database tests (throwaway test DB, profile {@code test}) of the batched chat email (US-58-BE-1, SD-epic-5 §14.8):
 * migration 064 backfill (pre-release messages never emailed), candidate query, windows per channel, sender
 * excluded, mail disabled advances the watermark only, FK {@code ON DELETE SET NULL}, and two job instances in
 * parallel queue one row. {@link MailDeliveryGate} is mocked so mail can be switched on without an SMTP sender.
 *
 * @author Claude Code
 */
@SpringBootTest(properties = "app.chat-email.scan-delay=PT24H")
@ActiveProfiles("test")
class ChatUnreadEmailDbTest {

    private static final Duration DELAY = Duration.ofMinutes(5);

    @Value("${spring.datasource.url}")
    private String datasourceUrl;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ChatChannelMemberRepository memberRepository;
    @Autowired
    private ChatUnreadEmailTx emailTx;
    @Autowired
    private ChatUnreadEmailJob job;
    @MockitoBean
    private MailDeliveryGate mailGate;

    private final UUID recipient = UUID.randomUUID();
    private final UUID sender = UUID.randomUUID();
    private final List<UUID> channels = new ArrayList<>();
    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        TestDatabaseGuard.check(datasourceUrl);
        cleanUp();
        when(mailGate.isEnabled()).thenReturn(true);
        now = AppTime.nowUtc();
        insertUser(recipient, "CUSTOMER");
        insertUser(sender, "ADMIN");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM email_outbox WHERE recipient_user_id IN (?, ?)", recipient, sender);
        for (UUID channel : channels) {
            jdbc.update("DELETE FROM chat_messages WHERE channel_id = ?", channel);
            jdbc.update("DELETE FROM chat_channel_members WHERE channel_id = ?", channel);
            jdbc.update("DELETE FROM chat_channels WHERE id = ?", channel);
        }
        channels.clear();
        jdbc.update("DELETE FROM notification_preferences WHERE user_id IN (?, ?)", recipient, sender);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", recipient, sender);
    }

    @Test
    void migration064_columnsFkAndIndexExist() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM information_schema.columns WHERE table_name = "
                + "'chat_channel_members' AND column_name = 'last_emailed_at'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM information_schema.columns WHERE table_name = "
                + "'email_outbox' AND column_name = 'chat_channel_id'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_indexes WHERE indexname = "
                + "'idx_chat_messages_created_at'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM information_schema.table_constraints WHERE "
                + "constraint_name = 'fk_email_outbox_chat_channel'", Integer.class)).isEqualTo(1);
    }

    @Test
    void preReleaseMessages_neverEmailedAfterBackfill() {
        UUID channel = channel();
        // member existed before the release: joined long ago, never read, watermark still null
        UUID member = member(channel, recipient, now.minusDays(30), null);
        message(channel, sender, now.minusDays(2));
        assertThat(memberRepository.findChatEmailCandidates(now.minus(DELAY), 100)).contains(member);

        // the same statement migration 064 runs on existing rows
        jdbc.update("UPDATE chat_channel_members SET last_emailed_at = (now() AT TIME ZONE 'UTC') WHERE id = ?",
                member);

        assertThat(memberRepository.findChatEmailCandidates(now.minus(DELAY), 100)).doesNotContain(member);
        assertThat(job.runAt(now)).isZero();
        assertThat(outboxRows()).isZero();
    }

    @Test
    void candidates_senderOwnMessagesAndReadMessagesAndYoungMessagesAreNotPending() {
        UUID channel = channel();
        UUID member = member(channel, recipient, now.minusHours(2), null);
        message(channel, recipient, now.minusMinutes(30));
        assertThat(memberRepository.findChatEmailCandidates(now.minus(DELAY), 100)).doesNotContain(member);

        message(channel, sender, now.minusMinutes(2));
        assertThat(memberRepository.findChatEmailCandidates(now.minus(DELAY), 100)).doesNotContain(member);

        jdbc.update("UPDATE chat_channel_members SET last_read_at = ? WHERE id = ?", now.minusMinutes(1), member);
        message(channel, sender, now.minusMinutes(20));
        // read at now-1min covers everything older
        assertThat(memberRepository.findChatEmailCandidates(now.minus(DELAY), 100)).doesNotContain(member);
    }

    @Test
    void candidates_messageOlderThanDelayMakesTheMemberACandidate_andLimitIsHonoured() {
        UUID channel = channel();
        UUID member = member(channel, recipient, now.minusHours(2), null);
        message(channel, sender, now.minusMinutes(6));

        assertThat(memberRepository.findChatEmailCandidates(now.minus(DELAY), 100)).contains(member);
        assertThat(memberRepository.findChatEmailCandidates(now.minus(DELAY), 0)).isEmpty();
    }

    @Test
    void job_threeMessagesOneWindow_oneEmail_thenNothingUntilNewerMessageAndSecondWindowHasOnlyNewer() {
        UUID channel = channel();
        UUID member = member(channel, recipient, now.minusHours(3), null);
        message(channel, sender, now.minusMinutes(9));
        message(channel, sender, now.minusMinutes(8));
        UUID newest = message(channel, sender, now.minusMinutes(7));

        assertThat(job.runAt(now)).isEqualTo(1);

        assertThat(outboxRows()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT dedup_key FROM email_outbox WHERE recipient_user_id = ?",
                String.class, recipient)).isEqualTo("CHAT:" + channel + ":" + newest);
        assertThat(jdbc.queryForObject("SELECT chat_channel_id FROM email_outbox WHERE recipient_user_id = ?",
                UUID.class, recipient)).isEqualTo(channel);
        assertThat(jdbc.queryForObject("SELECT notification_type FROM email_outbox WHERE recipient_user_id = ?",
                String.class, recipient)).isEqualTo("CHAT_UNREAD_MESSAGES");
        assertThat(watermark(member)).isNotNull();
        assertThat(job.runAt(now)).isZero();

        // second window: only the new message
        message(channel, sender, now.minusMinutes(6));
        assertThat(job.runAt(now)).isEqualTo(1);
        assertThat(outboxRows()).isEqualTo(2);
        assertThat(job.runAt(now)).isZero();
    }

    @Test
    void job_readBeforeScan_nothingQueued() {
        UUID channel = channel();
        member(channel, recipient, now.minusHours(3), now.minusMinutes(1));
        message(channel, sender, now.minusMinutes(9));

        assertThat(job.runAt(now)).isZero();
        assertThat(outboxRows()).isZero();
    }

    @Test
    void job_twoChannels_twoEmails() {
        UUID a = channel();
        UUID b = channel();
        member(a, recipient, now.minusHours(3), null);
        member(b, recipient, now.minusHours(3), null);
        message(a, sender, now.minusMinutes(9));
        message(b, sender, now.minusMinutes(9));

        assertThat(job.runAt(now)).isEqualTo(2);

        assertThat(outboxRows()).isEqualTo(2);
    }

    @Test
    void job_toggleOff_noEmailButWatermarkAdvancedSoTurningOnLaterSendsNothingOld() {
        UUID channel = channel();
        UUID member = member(channel, recipient, now.minusHours(3), null);
        message(channel, sender, now.minusMinutes(9));
        jdbc.update("INSERT INTO notification_preferences (id, user_id, team_messages_email) VALUES (?, ?, false)",
                UUID.randomUUID(), recipient);

        assertThat(job.runAt(now)).isZero();

        assertThat(outboxRows()).isZero();
        assertThat(watermark(member)).isNotNull();
        jdbc.update("UPDATE notification_preferences SET team_messages_email = true WHERE user_id = ?", recipient);
        assertThat(job.runAt(now)).isZero();
        assertThat(outboxRows()).isZero();
    }

    @Test
    void job_recipientNotActive_noEmailWatermarkAdvanced() {
        UUID channel = channel();
        UUID member = member(channel, recipient, now.minusHours(3), null);
        message(channel, sender, now.minusMinutes(9));
        jdbc.update("UPDATE users SET status = 'BANNED' WHERE id = ?", recipient);

        job.runAt(now);

        assertThat(outboxRows()).isZero();
        assertThat(watermark(member)).isNotNull();
    }

    @Test
    void job_mailDisabled_advancesWatermarkOnlyAndLaterEnableSendsNothingOld() {
        when(mailGate.isEnabled()).thenReturn(false);
        UUID channel = channel();
        UUID member = member(channel, recipient, now.minusHours(3), null);
        message(channel, sender, now.minusMinutes(9));

        assertThat(job.runAt(now)).isZero();

        assertThat(outboxRows()).isZero();
        assertThat(watermark(member)).isNotNull();
        when(mailGate.isEnabled()).thenReturn(true);
        assertThat(job.runAt(now)).isZero();
        assertThat(outboxRows()).isZero();
    }

    @Test
    void process_twoInstancesInParallel_oneOutboxRow() throws Exception {
        UUID channel = channel();
        UUID member = member(channel, recipient, now.minusHours(3), null);
        message(channel, sender, now.minusMinutes(9));
        CountDownLatch start = new CountDownLatch(1);

        List<CompletableFuture<Outcome>> futures = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            futures.add(CompletableFuture.supplyAsync(() -> {
                try {
                    start.await();
                    return emailTx.process(member, now, DELAY);
                } catch (Exception e) {
                    return null;
                }
            }));
        }
        start.countDown();
        for (CompletableFuture<Outcome> f : futures) {
            f.get(60, TimeUnit.SECONDS);
        }

        assertThat(outboxRows()).isEqualTo(1);
        assertThat(watermark(member)).isNotNull();
    }

    @Test
    void deletingTheChannel_setsOutboxChatChannelIdToNull() {
        UUID channel = channel();
        member(channel, recipient, now.minusHours(3), null);
        message(channel, sender, now.minusMinutes(9));
        job.runAt(now);
        assertThat(outboxRows()).isEqualTo(1);

        jdbc.update("DELETE FROM chat_messages WHERE channel_id = ?", channel);
        jdbc.update("DELETE FROM chat_channel_members WHERE channel_id = ?", channel);
        jdbc.update("DELETE FROM chat_channels WHERE id = ?", channel);

        assertThat(jdbc.queryForObject("SELECT chat_channel_id FROM email_outbox WHERE recipient_user_id = ?",
                UUID.class, recipient)).isNull();
    }

    // ---- fixtures ----

    private void insertUser(UUID id, String role) {
        jdbc.update("INSERT INTO users (id, email, full_name, password, role, status, privacy_policy_accepted, "
                        + "created_at) VALUES (?, ?, ?, 'x', ?, 'ACTIVE', true, now())",
                id, "chat-" + id + "@example.com", "User " + role, role);
    }

    private UUID channel() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO chat_channels (id, name, type, created_at) VALUES (?, ?, 'SUPPORT', ?)", id,
                "Support " + id, now.minusDays(40));
        channels.add(id);
        return id;
    }

    private UUID member(UUID channel, UUID user, LocalDateTime joinedAt, LocalDateTime lastReadAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO chat_channel_members (id, channel_id, user_id, joined_at, last_read_at) "
                + "VALUES (?, ?, ?, ?, ?)", id, channel, user, joinedAt, lastReadAt);
        return id;
    }

    private UUID message(UUID channel, UUID from, LocalDateTime createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO chat_messages (id, channel_id, sender_id, content, created_at) "
                + "VALUES (?, ?, ?, ?, ?)", id, channel, from, "hello " + id, createdAt);
        return id;
    }

    private int outboxRows() {
        return jdbc.queryForObject("SELECT count(*) FROM email_outbox WHERE recipient_user_id = ?", Integer.class,
                recipient);
    }

    private LocalDateTime watermark(UUID member) {
        return jdbc.queryForObject("SELECT last_emailed_at FROM chat_channel_members WHERE id = ?",
                LocalDateTime.class, member);
    }
}
