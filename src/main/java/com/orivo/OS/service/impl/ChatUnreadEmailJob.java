package com.orivo.OS.service.impl;

import com.orivo.OS.config.ChatEmailProperties;
import com.orivo.OS.repository.ChatChannelMemberRepository;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.ChatUnreadEmailTx;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Batched email of unread chat messages (US-58-BE-1, SD-epic-5 §14.3). Every {@code app.chat-email.scan-delay}
 * (default PT1M) it selects up to {@code app.chat-email.batch-size} members having a pending message older than
 * {@code app.chat-email.delay} (default PT5M) and processes each in its own transaction ({@link ChatUnreadEmailTx}).
 * Runs even when mail is disabled (then only watermarks advance, so nothing old is sent later); disabled with
 * {@code app.chat-email.enabled=false}. Never throws; one failing member never stops the others. The chat send path
 * is not involved.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.chat-email.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class ChatUnreadEmailJob {

    private final ChatEmailProperties properties;
    private final ChatChannelMemberRepository memberRepository;
    private final ChatUnreadEmailTx emailTx;
    private final Clock clock;

    /**
     * Scheduled entry point; never throws.
     *
     * @author Claude Code
     */
    @Scheduled(fixedDelayString = "${app.chat-email.scan-delay:PT1M}",
            initialDelayString = "${app.chat-email.scan-delay:PT1M}")
    public void run() {
        try {
            runAt(AppTime.nowUtc(clock));
        } catch (RuntimeException e) {
            log.error("run - failed", e);
        }
    }

    /**
     * Runs one scan.
     *
     * @param now current UTC wall time
     * @return the number of emails queued
     * @author Claude Code
     */
    public int runAt(LocalDateTime now) {
        Duration delay = properties.getDelay() == null ? Duration.ofMinutes(5) : properties.getDelay();
        int batchSize = properties.getBatchSize() > 0 ? properties.getBatchSize() : 200;
        List<UUID> candidates = memberRepository.findChatEmailCandidates(now.minus(delay), batchSize);
        if (candidates.isEmpty()) {
            return 0;
        }
        log.info("runAt - start: candidates={}", candidates.size());
        int queued = 0;
        for (UUID memberId : candidates) {
            if (processSafely(memberId, now, delay) == ChatUnreadEmailTx.Outcome.QUEUED) {
                queued++;
            }
        }
        log.info("runAt - end: candidates={} queued={}", candidates.size(), queued);
        return queued;
    }

    private ChatUnreadEmailTx.Outcome processSafely(UUID memberId, LocalDateTime now, Duration delay) {
        try {
            return emailTx.process(memberId, now, delay);
        } catch (DataIntegrityViolationException e) {
            // another instance queued the same window first (unique recipient + dedup key)
            log.debug("processSafely - duplicate: member={}", memberId);
        } catch (RuntimeException e) {
            log.warn("processSafely - failed: member={} error={}", memberId, e.getClass().getSimpleName());
        }
        return null;
    }
}
