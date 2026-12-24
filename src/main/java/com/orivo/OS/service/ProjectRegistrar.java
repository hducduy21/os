package com.orivo.OS.service;

import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * Turns prepared requirement data into a new customer project: the common part of {@code createProject} and the claim
 * of a project lead (US-105, SD-epic-10 §4.3). Runs in the caller's transaction, so a later failure also gives the
 * project code back. Notifications are the caller's job.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProjectRegistrar {

    private final ProjectRepository projectRepository;
    private final ProjectCodeAllocator projectCodeAllocator;
    private final ProjectActivityService projectActivityService;
    private final ChatService chatService;

    /**
     * Sets the start state, the code and the owner's country, saves the project, records "Project created" and creates
     * its chat channel. The country is copied for good, so an owner who has not confirmed it yet is rejected with 409
     * {@code COUNTRY_NOT_CONFIRMED} before anything is saved (US-126).
     *
     * @param project  the unsaved project holding the requirement data
     * @param customer the owner
     * @return the saved project
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Project register(Project project, User customer) {
        log.info("register - start");
        if (!customer.isCountryConfirmed()) {
            log.warn("register - rejected: country not confirmed, userId={}", customer.getId());
            throw new AppException(ErrorCode.COUNTRY_NOT_CONFIRMED);
        }
        project.setCustomer(customer);
        // snapshot (US-127): a later profile change must not alter payment method or document language
        project.setCountry(customer.getCountry());
        project.setStatus(ProjectStatus.ACTIVE);
        project.setStep(ProjectStep.REQUIREMENT_ANALYSIS);
        project.setPaid(BigDecimal.ZERO);
        // atomic per-year counter, never count(): parallel creates must not collide (BUG-060)
        project.setCode(projectCodeAllocator.next());
        Project saved = projectRepository.save(project);
        projectActivityService.record(saved, customer, "Project created");
        chatService.createProjectChannel(saved);
        log.info("register - end: projectId={}", saved.getId());
        return saved;
    }
}
