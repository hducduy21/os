package com.orivo.OS.service;

import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ProjectLeadRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Common start of every admin write on a project lead (SD-epic-10 §7): load, {@code refresh} with
 * {@code PESSIMISTIC_WRITE} (fresh state under the row lock), then the status check. A claim that commits first
 * therefore gives the admin 409. Must run inside the caller's transaction.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProjectLeadGuard {

    private final ProjectLeadRepository leadRepository;
    private final EntityManager entityManager;

    /**
     * Locks a lead that is still open for admin writes.
     *
     * @param leadId the lead id
     * @return the locked, refreshed lead
     * @throws AppException {@code PROJECT_LEAD_NOT_FOUND}, {@code PROJECT_LEAD_ALREADY_CLAIMED} or
     *                      {@code PROJECT_LEAD_CANCELLED}
     */
    public ProjectLead lockOpen(UUID leadId) {
        ProjectLead lead = leadRepository.findById(leadId)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_LEAD_NOT_FOUND));
        entityManager.refresh(lead, LockModeType.PESSIMISTIC_WRITE);
        if (lead.getStatus().isClosed()) {
            log.warn("lockOpen - rejected lead={}: status {}", leadId, lead.getStatus());
            throw new AppException(lead.getStatus() == ProjectLeadStatus.CLAIMED
                    ? ErrorCode.PROJECT_LEAD_ALREADY_CLAIMED : ErrorCode.PROJECT_LEAD_CANCELLED);
        }
        return lead;
    }
}
