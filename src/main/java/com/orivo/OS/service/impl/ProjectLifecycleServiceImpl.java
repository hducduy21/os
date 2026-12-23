package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.PayosLinkClosedEvent;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectStatusChange;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.ProjectStatusChangeRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.NotificationEvents;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectLifecycleService;
import com.orivo.OS.service.ProjectRowLock;
import com.orivo.OS.service.ProjectStatusPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Implementation of {@link ProjectLifecycleService}: project row lock first, then the policy, then the status, the
 * history row, the activity and one {@code PROJECT_STATUS_CHANGED} event (delivered after commit).
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectLifecycleServiceImpl implements ProjectLifecycleService {

    private final ProjectRowLock projectRowLock;
    private final ProjectRepository projectRepository;
    private final ProjectStatusChangeRepository projectStatusChangeRepository;
    private final InvoiceRepository invoiceRepository;
    private final UserRepository userRepository;
    private final ProjectActivityService projectActivityService;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void complete(UUID projectId, UUID adminId) {
        log.info("complete - start: project={}", projectId);
        Project project = projectRowLock.lock(projectId);
        // payments take the same lock, so the invoice statuses read here are final for this transaction
        ProjectStatusPolicy.requireCompletable(project,
                invoiceRepository.findByProjectIdAndChangeRequestIsNull(projectId));
        changeStatus(project, ProjectStatus.COMPLETED, null, adminId, "Project completed");
        log.info("complete - end: project={}", projectId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void pause(UUID projectId, UUID adminId, String reason) {
        log.info("pause - start: project={}", projectId);
        changeStatusWithReason(projectId, ProjectStatus.PAUSED, reason, adminId, "Project paused");
        log.info("pause - end: project={}", projectId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void resume(UUID projectId, UUID adminId, String reason) {
        log.info("resume - start: project={}", projectId);
        changeStatusWithReason(projectId, ProjectStatus.ACTIVE, reason, adminId, "Project resumed");
        log.info("resume - end: project={}", projectId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void cancel(UUID projectId, UUID adminId, String reason) {
        log.info("cancel - start: project={}", projectId);
        Project project = changeStatusWithReason(projectId, ProjectStatus.CANCELLED, reason, adminId,
                "Project cancelled");
        int cancelledInvoices = cancelUnpaidInvoices(project);
        log.info("cancel - end: project={} cancelledInvoices={}", projectId, cancelledInvoices);
    }

    /**
     * Cancels every unpaid invoice of the locked project, Change Request invoices included. Period invoices stay
     * payable, because they bill delivered points (US-141, SD-epic-17 §5). Payments and link creation
     * take the same lock, so the statuses and order codes read here are final for this transaction.
     *
     * @return the number of cancelled invoices
     */
    private int cancelUnpaidInvoices(Project project) {
        List<Invoice> unpaid = invoiceRepository.findByProject(project).stream()
                .filter(invoice -> invoice.getStatus().isUnpaid() && invoice.getKind() != InvoiceKind.PERIOD)
                .toList();
        LocalDateTime now = AppTime.nowUtc(clock);
        for (Invoice invoice : unpaid) {
            invoice.setStatus(InvoiceStatus.CANCELLED);
            invoice.setCancelledAt(now);
            // the link fields are kept so that a late webhook still finds the invoice
            if (InvoiceServiceImpl.hasOpenPayosLink(invoice)) {
                eventPublisher.publishEvent(new PayosLinkClosedEvent(invoice.getId(), invoice.getPayosOrderCode(),
                        PayosLinkClosedEvent.PROJECT_CANCELLED));
            }
        }
        invoiceRepository.saveAll(unpaid);
        return unpaid.size();
    }

    /** Checks the reason, then locks the project, checks the transition and writes it. */
    private Project changeStatusWithReason(UUID projectId, ProjectStatus next, String rawReason, UUID adminId,
                                           String activity) {
        String reason = ChangeRequestWorkflowServiceImpl.normalizeReason(rawReason);
        Project project = projectRowLock.lock(projectId);
        ProjectStatusPolicy.requireTransition(project, next);
        changeStatus(project, next, reason, adminId, activity);
        return project;
    }

    /**
     * Writes a checked status change of the locked project.
     *
     * @param reason   customer-visible reason; null only for COMPLETED; never logged
     * @param activity activity text; never contains the reason
     */
    private void changeStatus(Project project, ProjectStatus next, String reason, UUID adminId, String activity) {
        User admin = userRepository.findById(adminId)
                .orElseThrow(() -> new AppException(ErrorCode.UNAUTHORIZED));
        ProjectStatus previous = project.getStatus();
        project.setStatus(next);
        Project saved = projectRepository.save(project);
        projectStatusChangeRepository.save(ProjectStatusChange.builder()
                .projectId(project.getId())
                .fromStatus(previous)
                .toStatus(next)
                .reason(reason)
                .changedBy(admin.getId())
                .changedAt(AppTime.nowUtc(clock))
                .build());
        projectActivityService.record(saved, admin, activity);
        eventPublisher.publishEvent(NotificationEvents.projectStatusChanged(saved, next, reason, admin.getId()));
    }
}
