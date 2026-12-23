package com.orivo.OS.service;

import com.orivo.OS.dto.response.ChangeRequestDetail;
import com.orivo.OS.dto.response.ChangeRequestSummary;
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

    /**
     * Lists the CRs of a project, newest first (US-24). Allowed for CANCELLED projects and closed CRs.
     *
     * @param projectId the project id
     * @return the CRs, possibly empty
     * @throws com.orivo.OS.exception.AppException {@code PROJECT_NOT_FOUND}
     */
    List<ChangeRequestSummary> listForProject(UUID projectId);

    /**
     * Returns one CR with its attachments (US-24). Allowed for CANCELLED projects and closed CRs. The identity
     * verification record is filled only when the caller is an admin (US-117).
     *
     * @param crId the CR id
     * @return the detail
     * @throws com.orivo.OS.exception.AppException {@code CHANGE_REQUEST_NOT_FOUND}
     */
    ChangeRequestDetail getDetail(UUID crId);

    /**
     * Loads one attachment file of a CR from the private bucket (US-24).
     *
     * @param crId         the CR id
     * @param attachmentId the attachment id
     * @return the bytes, stored content type and sanitized file name
     * @throws com.orivo.OS.exception.AppException {@code CHANGE_REQUEST_ATTACHMENT_NOT_FOUND} (unknown id or an
     *                                           attachment of another CR), {@code STORAGE_OBJECT_NOT_FOUND}
     */
    AttachmentFile getAttachment(UUID crId, UUID attachmentId);

    /**
     * An attachment ready to be streamed.
     *
     * @param content     the file bytes
     * @param contentType the stored content type
     * @param fileName    the sanitized original file name
     */
    record AttachmentFile(byte[] content, String contentType, String fileName) {
    }
}
