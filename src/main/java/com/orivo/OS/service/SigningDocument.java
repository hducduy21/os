package com.orivo.OS.service;

import java.util.UUID;

/**
 * The exact document version a signing code is issued and checked for (US-119, SD-epic-3 §24.4).
 *
 * @param projectId       the project
 * @param changeRequestId the Change Request of an appendix, or null for the main contract
 * @param revision        the document revision
 * @param fileKey         the private key of the unsigned PDF; never exposed or logged
 * @author Claude Code
 */
public record SigningDocument(UUID projectId, UUID changeRequestId, int revision, String fileKey) {

    /**
     * Returns the id the document's codes are found by.
     *
     * @return the Change Request id, or the project id for the main contract
     */
    public UUID documentId() {
        return changeRequestId == null ? projectId : changeRequestId;
    }

    /**
     * Returns ids and revision only.
     *
     * @return a log-safe description
     */
    @Override
    public String toString() {
        return "SigningDocument[project=" + projectId + ", changeRequest=" + changeRequestId
                + ", revision=" + revision + "]";
    }
}
