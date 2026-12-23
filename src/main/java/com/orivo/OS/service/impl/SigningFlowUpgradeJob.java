package com.orivo.OS.service.impl;

import com.orivo.OS.config.AsyncConfig;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.ContractRepository;
import com.orivo.OS.service.ChangeRequestAppendixTx;
import com.orivo.OS.service.SigningFlowUpgradeTx;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Moves documents that were waiting for the customer's signature at the release to the verify-first order (US-118,
 * SD-epic-3 §24.8). After every application start, in the background: unsigned appendices of revision 0 are generated
 * again (new clause, waiting for the identity verification), and owners of unsigned contracts with signer information
 * are asked to confirm it again. Signed documents are never touched and nothing is deleted.
 * <p>
 * Safe to run again: a regenerated appendix has revision 1 and is not selected, notifications are deduplicated. Each
 * item has its own transaction; a failure is logged with the id and retried at the next start (an admin can also
 * generate that appendix). Disabled with {@code app.signing-upgrade.enabled=false}.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.signing-upgrade.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class SigningFlowUpgradeJob {

    private final ChangeRequestRepository changeRequestRepository;
    private final ContractRepository contractRepository;
    private final ChangeRequestAppendixTx appendixTx;
    private final SigningFlowUpgradeTx upgradeTx;

    /**
     * Entry point after the application has started; never throws.
     */
    @Async(AsyncConfig.ACTIVITY_EXECUTOR)
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        try {
            run();
        } catch (RuntimeException e) {
            log.error("onApplicationReady - signing flow upgrade failed", e);
        }
    }

    /**
     * Processes every remaining document once.
     */
    void run() {
        log.info("run - start");
        process("appendix", changeRequestRepository.findIdsWithOutdatedAppendix(ChangeRequestAppendixTx.UNSIGNED_STEPS),
                crId -> appendixTx.generateLocked(crId, null));
        process("contract", contractRepository.findProjectIdsToConfirmAgain(), upgradeTx::notifyContractOwner);
        log.info("run - end");
    }

    private static void process(String kind, List<UUID> ids, Consumer<UUID> action) {
        int failed = 0;
        for (UUID id : ids) {
            try {
                action.accept(id);
            } catch (AppException e) {
                failed++;
                log.error("process - {} {} failed: {}", kind, id, e.getErrorCode());
            } catch (RuntimeException e) {
                failed++;
                log.error("process - {} {} failed", kind, id, e);
            }
        }
        log.info("process - {}: selected={} failed={}", kind, ids.size(), failed);
    }
}
