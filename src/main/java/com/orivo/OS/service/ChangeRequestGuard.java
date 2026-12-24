package com.orivo.OS.service;

import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ChangeRequestStatus;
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
 *     <li>load the CR (404 {@code CHANGE_REQUEST_NOT_FOUND}), {@code refresh} its project with
 *     {@code PESSIMISTIC_READ} ({@code FOR SHARE}), then the CR with {@code PESSIMISTIC_WRITE} (fresh state under the
 *     row locks, open-in-view safe, BUG-025 pattern; lock order project -> CR);</li>
 *     <li>owner re-check for owner actions (403 {@code FORBIDDEN_ACCESS});</li>
 *     <li>project {@code PAUSED} -> 400 {@code PROJECT_PAUSED}, {@code CANCELLED} -> 400 {@code PROJECT_CANCELLED}
 *     (COMPLETED is allowed);</li>
 *     <li>CR status not {@code ACTIVE} -> 400 {@code CHANGE_REQUEST_CLOSED}.</li>
 * </ol>
 * The step guard is left to the caller. Must run inside the caller's transaction (the lock lasts until commit).
 * A CR action must never write the project row: upgrading the shared lock could deadlock.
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
     * @return the locked, refreshed CR (ACTIVE, project neither paused nor cancelled)
     * @throws AppException {@code CHANGE_REQUEST_NOT_FOUND}, {@code PROJECT_PAUSED}, {@code PROJECT_CANCELLED},
     *                      {@code CHANGE_REQUEST_CLOSED}
     */
    public ChangeRequest lockForAdmin(UUID crId) {
        return lock(crId, null, false);
    }

    /**
     * Locks a CR for an owner action: the caller must be the customer who owns the CR's project.
     *
     * @param crId    the CR id
     * @param ownerId the caller's user id
     * @return the locked, refreshed CR (ACTIVE, project neither paused nor cancelled)
     * @throws AppException {@code CHANGE_REQUEST_NOT_FOUND}, {@code FORBIDDEN_ACCESS}, {@code PROJECT_PAUSED},
     *                      {@code PROJECT_CANCELLED}, {@code CHANGE_REQUEST_CLOSED}
     */
    public ChangeRequest lockForOwner(UUID crId, UUID ownerId) {
        return lock(crId, ownerId, true);
    }

    /**
     * Checks an owner action without locking anything, with the same rules as {@link #lockForOwner}. Only a precheck:
     * the action itself must lock.
     *
     * @param crId    the CR id
     * @param ownerId the caller's user id
     * @return the CR as stored, or as already loaded in the caller's persistence context
     * @throws AppException as {@link #lockForOwner}
     */
    public ChangeRequest readForOwner(UUID crId, UUID ownerId) {
        ChangeRequest cr = load(crId);
        requireAllowed(cr, ownerId, true);
        return cr;
    }

    private ChangeRequest load(UUID crId) {
        return changeRequestRepository.findById(crId)
                .orElseThrow(() -> new AppException(ErrorCode.CHANGE_REQUEST_NOT_FOUND));
    }

    private ChangeRequest lock(UUID crId, UUID ownerId, boolean ownerAction) {
        log.info("lock - start");
        ChangeRequest cr = load(crId);
        Project project = cr.getProject();
        // shared: CRs of one project work in parallel, but a pause, cancel or payment (exclusive lock) waits
        entityManager.refresh(project, LockModeType.PESSIMISTIC_READ);
        entityManager.refresh(cr, LockModeType.PESSIMISTIC_WRITE);
        requireAllowed(cr, ownerId, ownerAction);
        log.info("lock - end");
        return cr;
    }

    private static void requireAllowed(ChangeRequest cr, UUID ownerId, boolean ownerAction) {
        Project project = cr.getProject();
        if (ownerAction && !isOwner(project, ownerId)) {
            log.warn("requireAllowed - rejected cr={}: caller is not the owner", cr.getId());
            throw new AppException(ErrorCode.FORBIDDEN_ACCESS);
        }
        ProjectStatusPolicy.requireEditable(project);
        if (cr.getStatus() != ChangeRequestStatus.ACTIVE) {
            log.warn("requireAllowed - rejected cr={}: status {}", cr.getId(), cr.getStatus());
            throw new AppException(ErrorCode.CHANGE_REQUEST_CLOSED);
        }
    }

    private static boolean isOwner(Project project, UUID userId) {
        User owner = project.getCustomer();
        return owner != null && userId != null && userId.equals(owner.getId());
    }
}
