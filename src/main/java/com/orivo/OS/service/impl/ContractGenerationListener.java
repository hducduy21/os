package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.ContractGenerationRequestedEvent;
import com.orivo.OS.service.ContractService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Generates the contract synchronously right after the price confirmation commits.
 * Failures are logged with the project id and swallowed: the price confirmation is already
 * committed, the step stays {@code CONFIRM_CONTRACT_GENERATING} and an admin can retry.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ContractGenerationListener {

    private final ContractService contractService;

    /**
     * Runs contract generation (in its own transaction) after the confirming transaction commits.
     *
     * @param event the generation request
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onContractGenerationRequested(ContractGenerationRequestedEvent event) {
        log.info("onContractGenerationRequested - start: project={}", event.projectId());
        try {
            contractService.generate(event.projectId());
        } catch (RuntimeException e) {
            log.error("onContractGenerationRequested - contract generation failed for project {}; "
                    + "step stays CONFIRM_CONTRACT_GENERATING, admin retry required", event.projectId(), e);
        }
        log.info("onContractGenerationRequested - end: project={}", event.projectId());
    }
}
