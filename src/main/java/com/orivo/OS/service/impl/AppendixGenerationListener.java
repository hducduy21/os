package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.AppendixGenerationRequestedEvent;
import com.orivo.OS.service.ChangeRequestAppendixService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Generates the CR appendix synchronously right after the owner's price confirmation commits (US-27-BE-2,
 * SD-epic-4 §4.2). Failures are logged with the CR id and swallowed: the confirmation is already committed, the CR
 * stays at {@code CONFIRM_CONTRACT_GENERATING} and an admin can retry.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AppendixGenerationListener {

    private final ChangeRequestAppendixService appendixService;

    /**
     * Runs the appendix generation (in its own transaction) after the confirming transaction commits.
     *
     * @param event the generation request
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAppendixGenerationRequested(AppendixGenerationRequestedEvent event) {
        log.info("onAppendixGenerationRequested - start: cr={}", event.changeRequestId());
        try {
            appendixService.generate(event.changeRequestId(), event.actorUserId());
        } catch (RuntimeException e) {
            log.error("onAppendixGenerationRequested - appendix generation failed for cr {}; "
                    + "step stays CONFIRM_CONTRACT_GENERATING, admin retry required", event.changeRequestId(), e);
        }
        log.info("onAppendixGenerationRequested - end: cr={}", event.changeRequestId());
    }
}
