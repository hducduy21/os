package com.orivo.OS.service;

import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Project;
import com.orivo.OS.repository.ContractRepository;
import com.orivo.OS.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Contract part of the signing flow upgrade (US-118, SD-epic-3 §24.8), one transaction per contract. Nothing is written
 * to the project or its contract: only the owner can confirm the signer information.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SigningFlowUpgradeTx {

    private final ProjectRepository projectRepository;
    private final ContractRepository contractRepository;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * Tells the owner once ({@code SIGNING_PROCESS_CHANGED}, deduplicated) to confirm the signer information again.
     * Does nothing when the owner has already done so since the contract was selected.
     *
     * @param projectId the project ID
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public void notifyContractOwner(UUID projectId) {
        log.info("notifyContractOwner - start: project={}", projectId);
        Project project = projectRepository.findById(projectId).orElse(null);
        Contract contract = contractRepository.findByProjectId(projectId).orElse(null);
        if (project == null || contract == null || contract.getRevision() != 0) {
            log.info("notifyContractOwner - end: project={} nothing to do", projectId);
            return;
        }
        eventPublisher.publishEvent(NotificationEvents.signingProcessChanged(project, contract));
        log.info("notifyContractOwner - end: project={}", projectId);
    }
}
