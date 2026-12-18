package com.orivo.OS.service.impl;

import com.orivo.OS.config.ChatEmailProperties;
import com.orivo.OS.repository.ChatChannelMemberRepository;
import com.orivo.OS.service.ChatUnreadEmailTx;
import com.orivo.OS.service.ChatUnreadEmailTx.Outcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link ChatUnreadEmailJob} (US-58-BE-1, SD-epic-5 §14.3): cutoff from the injected clock, batch
 * size, per-member isolation, never throws.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ChatUnreadEmailJobTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 18, 10, 0);

    @Mock
    private ChatChannelMemberRepository memberRepository;
    @Mock
    private ChatUnreadEmailTx emailTx;
    private ChatEmailProperties properties;
    private ChatUnreadEmailJob job;

    @BeforeEach
    void setUp() {
        properties = new ChatEmailProperties();
        job = new ChatUnreadEmailJob(properties, memberRepository, emailTx,
                Clock.fixed(Instant.parse("2026-12-18T10:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void runAt_usesCutoffNowMinusDelayAndBatchSize() {
        properties.setDelay(Duration.ofMinutes(5));
        properties.setBatchSize(50);
        when(memberRepository.findChatEmailCandidates(NOW.minusMinutes(5), 50)).thenReturn(List.of());

        assertThat(job.runAt(NOW)).isZero();

        verify(memberRepository).findChatEmailCandidates(NOW.minusMinutes(5), 50);
        verify(emailTx, never()).process(any(), any(), any());
    }

    @Test
    void runAt_invalidConfig_fallsBackToDefaults() {
        properties.setDelay(null);
        properties.setBatchSize(0);
        when(memberRepository.findChatEmailCandidates(NOW.minusMinutes(5), 200)).thenReturn(List.of());

        job.runAt(NOW);

        verify(memberRepository).findChatEmailCandidates(NOW.minusMinutes(5), 200);
    }

    @Test
    void runAt_countsOnlyQueuedOutcomes() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        when(memberRepository.findChatEmailCandidates(any(), anyInt())).thenReturn(List.of(a, b, c));
        when(emailTx.process(a, NOW, Duration.ofMinutes(5))).thenReturn(Outcome.QUEUED);
        when(emailTx.process(b, NOW, Duration.ofMinutes(5))).thenReturn(Outcome.SKIPPED_NOT_ELIGIBLE);
        when(emailTx.process(c, NOW, Duration.ofMinutes(5))).thenReturn(Outcome.QUEUED);

        assertThat(job.runAt(NOW)).isEqualTo(2);
    }

    @Test
    void runAt_oneFailingMemberNeverStopsTheOthers() {
        UUID bad = UUID.randomUUID();
        UUID dup = UUID.randomUUID();
        UUID good = UUID.randomUUID();
        when(memberRepository.findChatEmailCandidates(any(), anyInt())).thenReturn(List.of(bad, dup, good));
        when(emailTx.process(bad, NOW, Duration.ofMinutes(5))).thenThrow(new IllegalStateException("boom"));
        when(emailTx.process(dup, NOW, Duration.ofMinutes(5)))
                .thenThrow(new DataIntegrityViolationException("duplicate"));
        when(emailTx.process(good, NOW, Duration.ofMinutes(5))).thenReturn(Outcome.QUEUED);

        assertThat(job.runAt(NOW)).isEqualTo(1);

        verify(emailTx).process(good, NOW, Duration.ofMinutes(5));
    }

    @Test
    void run_neverThrowsEvenWhenTheScanFails() {
        when(memberRepository.findChatEmailCandidates(any(), anyInt())).thenThrow(new IllegalStateException("db"));

        assertThatCode(job::run).doesNotThrowAnyException();
    }

    @Test
    void run_usesTheInjectedClockForNow() {
        when(memberRepository.findChatEmailCandidates(NOW.minusMinutes(5), 200)).thenReturn(List.of());

        job.run();

        verify(memberRepository).findChatEmailCandidates(NOW.minusMinutes(5), 200);
    }
}
