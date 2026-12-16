package com.fis.OS.service;

import com.fis.OS.dto.response.ChangeRequestDetail;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/**
 * Change Request use cases (epic-4, SD-epic-4-change-request §8).
 *
 * @author Claude Code
 */
public interface ChangeRequestService {

    /**
     * Creates a Change Request on the caller's project (US-24, SD §4.1). Validation order: title/description
     * ({@code VALIDATION_ERROR}) -> files ({@code NO_FILES_PROVIDED}, {@code TOO_MANY_FILES}, {@code FILE_TOO_LARGE},
     * {@code INVALID_FILE_TYPE}) -> project ({@code PROJECT_NOT_FOUND}, {@code FORBIDDEN_ACCESS},
     * {@code PROJECT_CANCELLED}, {@code CHANGE_REQUEST_NOT_ALLOWED}); nothing is uploaded or stored before all pass.
     * Then the files are streamed to the private bucket and the CR is inserted; uploaded objects are deleted
     * (best effort) if the insert fails.
     *
     * @param projectId   the project id
     * @param actorId     the calling customer
     * @param title       the raw title
     * @param description the raw description
     * @param files       the attachments, may be null
     * @return the created CR
     */
    ChangeRequestDetail create(UUID projectId, UUID actorId, String title, String description,
                               List<MultipartFile> files);
}
