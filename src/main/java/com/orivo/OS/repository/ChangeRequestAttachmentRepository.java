package com.orivo.OS.repository;

import com.orivo.OS.entity.ChangeRequestAttachment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data repository for {@link ChangeRequestAttachment} (SD-epic-4-change-request §8).
 *
 * @author Claude Code
 */
public interface ChangeRequestAttachmentRepository extends JpaRepository<ChangeRequestAttachment, UUID> {

    /**
     * Lists the attachments of a CR in upload order.
     *
     * @param changeRequestId the CR id
     * @return the attachments, possibly empty
     */
    List<ChangeRequestAttachment> findByChangeRequestIdOrderByCreatedAtAsc(UUID changeRequestId);

    /**
     * Finds an attachment only if it belongs to the given CR (an id of another CR is "not found").
     *
     * @param id              the attachment id
     * @param changeRequestId the CR id
     * @return the attachment, or empty
     */
    Optional<ChangeRequestAttachment> findByIdAndChangeRequestId(UUID id, UUID changeRequestId);
}
