package com.orivo.OS.service;

import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ChangeRequestStatus;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ChangeRequestRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Common guard of every mutating Change Request action (SD-epic-4-change-request §3), applied in this order:
 * <ol>
 *     <li>load the CR (404 {@code CHANGE_REQUEST_NOT_FOUND}) and {@code refresh} it with
 *     {@code PESSIMISTIC_WRITE} (fresh state under the row lock, open-in-view safe, BUG-025 pattern);</li>
 *     <li>owner re-check for owner actions (403 {@code FORBIDDEN_ACCESS});</li>
 *     <li>project {@code CANCELLED} -> 400 {@code PROJECT_CANCELLED} (COMPLETED is allowed);</li>
 *     <li>CR status not {@code ACTIVE} -> 400 {@code CHANGE_REQUEST_CLOSED}.</li>
 * </ol>
 * The step guard is left to the caller. Must run inside the caller's transaction (the lock lasts until commit).
 * Only the CR row is locked; the project row is never written by CR actions.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChangeRequestGuard {

    private final ChangeRequestRepository changeRequestRepository;
    private final EntityManager entityManager;

    /**
     * Locks a CR for an admin action (no owner check).
     *
     * @param crId the CR id
     * @return the locked, refreshed CR (ACTIVE, project not cancelled)
     * @throws AppException {@code CHANGE_REQUEST_NOT_FOUND}, {@code PROJECT_CANCELLED}, {@code CHANGE_REQUEST_CLOSED}
     */
    public ChangeRequest lockForAdmin(UUID crId) {
        return lock(crId, null, false);
    }

    /**
     * Locks a CR for an owner action: the caller must be the customer who owns the CR's project.
     *
     * @param crId    the CR id
     * @param ownerId the caller's user id
     * @return the locked, refreshed CR (ACTIVE, project not cancelled)
     * @throws AppException {@code CHANGE_REQUEST_NOT_FOUND}, {@code FORBIDDEN_ACCESS}, {@code PROJECT_CANCELLED},
     *                      {@code CHANGE_REQUEST_CLOSED}
     */
    public ChangeRequest lockForOwner(UUID crId, UUID ownerId) {
        return lock(crId, ownerId, true);
    }

    private ChangeRequest lock(UUID crId, UUID ownerId, boolean ownerAction) {
        log.info("lock - start");
        ChangeRequest cr = changeRequestRepository.findById(crId)
                .orElseThrow(() -> new AppException(ErrorCode.CHANGE_REQUEST_NOT_FOUND));
        entityManager.refresh(cr, LockModeType.PESSIMISTIC_WRITE);
        Project project = cr.getProject();
        if (ownerAction && !isOwner(project, ownerId)) {
            log.warn("lock - rejected cr={}: caller is not the owner", crId);
            throw new AppException(ErrorCode.FORBIDDEN_ACCESS);
        }
        if (project.getStatus() == ProjectStatus.CANCELLED) {
            log.warn("lock - rejected cr={}: project cancelled", crId);
            throw new AppException(ErrorCode.PROJECT_CANCELLED);
        }
        if (cr.getStatus() != ChangeRequestStatus.ACTIVE) {
            log.warn("lock - rejected cr={}: status {}", crId, cr.getStatus());
            throw new AppException(ErrorCode.CHANGE_REQUEST_CLOSED);
        }
        log.info("lock - end");
        return cr;
    }

    private static boolean isOwner(Project project, UUID userId) {
        User owner = project.getCustomer();
        return owner != null && userId != null && userId.equals(owner.getId());
    }
}
