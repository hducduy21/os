package com.orivo.OS.service;

import com.orivo.OS.dto.response.ChangeRequestDetail;

import java.util.List;
import java.util.UUID;

/**
 * Transactional part of Change Request creation (US-24, SD-epic-4-change-request §4.1): runs after the attachments
 * were uploaded. Separate bean so the facade ({@link ChangeRequestService}) can clean up the uploaded objects when
 * this transaction fails.
 *
 * @author Claude Code
 */
public interface ChangeRequestCreationTx {

    /** An attachment already stored in R2, ready to be recorded. */
    record StoredAttachment(String name, String contentType, String kind, long fileSize, String storageKey) {
    }

    /**
     * Locks the project row, re-checks owner and creation rules, allocates the next number ({@code max(seq) + 1}),
     * inserts the CR (ACTIVE, REQUIREMENTS / REQUIREMENT_ANALYSIS, deposit 0, project currency) and its attachment
     * rows, records the activity and publishes {@code ADMIN_CR_CREATED}. The project itself is not changed.
     *
     * @param projectId   the project id
     * @param actorId     the creating customer (must own the project)
     * @param crId        the id assigned to the CR (already used in the attachment keys)
     * @param text        the validated title and description
     * @param attachments the stored attachments, possibly empty
     * @return the created CR detail
     */
    ChangeRequestDetail insert(UUID projectId, UUID actorId, UUID crId, ChangeRequestInput.Text text,
                               List<StoredAttachment> attachments);
}
