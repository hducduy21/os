package com.orivo.OS.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * Attachment of a Change Request (SD-epic-4-change-request §7). The file is streamed by
 * {@code GET /api/change-requests/{crId}/attachments/{id}}; the storage key is never exposed.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChangeRequestAttachmentResponse {
    private UUID id;
    /** Sanitized original file name. */
    private String name;
    /** Detected content type ({@code image/png}, {@code image/jpeg}, {@code application/pdf}). */
    private String contentType;
    /** {@code image} or {@code pdf}. */
    private String kind;
    /** Size in bytes. */
    private Long fileSize;
}
