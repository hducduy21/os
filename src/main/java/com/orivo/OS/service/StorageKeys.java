package com.orivo.OS.service;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Single source of R2 object keys for project assets (SD-epic-3 section 11).
 * <p>
 * Every new project asset key must be built here: all keys start with {@link #PROJECT_PREFIX}, which
 * {@link StorageBucketResolver} routes to the private bucket. Avatars ({@code users/avts/{id}.png})
 * are not project assets and stay in the existing (public) bucket.
 *
 * @author Claude Code
 */
public final class StorageKeys {

    /** Prefix shared by every project asset key; keys with it live in the private bucket. */
    public static final String PROJECT_PREFIX = "project/";

    private static final String PDF_EXTENSION = ".pdf";

    /** Accepted extension shape: a dot followed by 1-10 letters or digits. */
    private static final Pattern SAFE_EXTENSION = Pattern.compile("^\\.[A-Za-z0-9]{1,10}$");

    private StorageKeys() {
    }

    /**
     * Key of a project reference file: {@code project/{projectId}/reference/{uuid}{ext}}.
     *
     * @param projectId the project ID
     * @param ext       the file extension including the dot (e.g. {@code .png}); empty or null for none
     * @return the object key
     */
    public static String projectReference(UUID projectId, String ext) {
        return projectRoot(projectId) + "reference/" + UUID.randomUUID() + normalizeExtension(ext);
    }

    /**
     * New key for one version of a project's contract PDF: {@code project/{projectId}/contract/{uuid}.pdf}. Every
     * generation and signature writes its own object (SD-epic-3 §24.3); the current one is {@code contracts.file_key}.
     * Documents of older releases keep their fixed key {@code .../contract/contract.pdf}.
     *
     * @param projectId the project ID
     * @return a new object key on every call
     */
    public static String projectContract(UUID projectId) {
        return projectRoot(projectId) + "contract/" + UUID.randomUUID() + PDF_EXTENSION;
    }

    /**
     * Key of a change-request attachment (epic-4):
     * {@code project/{projectId}/change-requests/{crId}/attachments/{uuid}{ext}}.
     *
     * @param projectId the project ID
     * @param crId      the change request ID
     * @param ext       the file extension including the dot; empty or null for none
     * @return the object key
     */
    public static String changeRequestAttachment(UUID projectId, UUID crId, String ext) {
        return changeRequestRoot(projectId, crId) + "attachments/" + UUID.randomUUID() + normalizeExtension(ext);
    }

    /**
     * New key for one version of a change request's appendix PDF (epic-4):
     * {@code project/{projectId}/change-requests/{crId}/appendix/{uuid}.pdf}. Same rule as {@link #projectContract};
     * the current one is {@code change_requests.appendix_file_key}, older documents keep {@code .../appendix.pdf}.
     *
     * @param projectId the project ID
     * @param crId      the change request ID
     * @return a new object key on every call
     */
    public static String changeRequestAppendix(UUID projectId, UUID crId) {
        return changeRequestRoot(projectId, crId) + "appendix/" + UUID.randomUUID() + PDF_EXTENSION;
    }

    /**
     * Extracts the extension (including the dot) from an original file name, e.g. {@code .pdf}.
     * Returns an empty string when there is none or when it is not a plain 1-10 character
     * alphanumeric extension, so a client-supplied name can never inject path segments into a key.
     *
     * @param filename the original file name (may be null)
     * @return the extension including the dot, or an empty string
     */
    public static String extensionOf(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        return dot < 0 ? "" : normalizeExtension(filename.substring(dot));
    }

    /**
     * Whether a key belongs to a project asset (and therefore to the private bucket).
     *
     * @param key the object key
     * @return {@code true} if the key starts with {@link #PROJECT_PREFIX}
     */
    public static boolean isProjectAsset(String key) {
        return key != null && key.startsWith(PROJECT_PREFIX);
    }

    private static String projectRoot(UUID projectId) {
        if (projectId == null) {
            throw new IllegalArgumentException("projectId is required");
        }
        return PROJECT_PREFIX + projectId + "/";
    }

    private static String changeRequestRoot(UUID projectId, UUID crId) {
        if (crId == null) {
            throw new IllegalArgumentException("crId is required");
        }
        return projectRoot(projectId) + "change-requests/" + crId + "/";
    }

    private static String normalizeExtension(String ext) {
        if (ext == null || !SAFE_EXTENSION.matcher(ext).matches()) {
            return "";
        }
        return ext;
    }
}
