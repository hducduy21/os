package com.orivo.OS.service;

/**
 * Applies a signature (and an optional text such as the place of signing) to a PDF stored in R2
 * and overwrites the same object (SD-epic-3 §5.3, §20.2). Shared by customer sign (US-21), Orivo
 * sign (US-23) and the epic-4 appendix.
 *
 * @author Claude Code
 */
public interface SignedPdfStore {

    /**
     * Loads the object at {@code key}, locates every token of {@code overlay} first, then draws the
     * image (and the text) in one document and overwrites the object once.
     *
     * @param key     the storage key of the PDF (e.g. {@code StorageKeys.projectContract(id)})
     * @param overlay what to draw and where
     * @return the signed PDF bytes that were stored
     * @throws com.orivo.OS.exception.AppException {@code SIGN_PLACEHOLDER_NOT_FOUND} (422) if any
     *         token is missing (nothing written); {@code INVALID_SIGN_PLACE} (400) if the text cannot
     *         be printed by the overlay font or does not fit; {@code STORAGE_OBJECT_NOT_FOUND} (404)
     *         if the object is missing; {@code CONTRACT_SIGNING_FAILED} (500) if the PDF/image/font
     *         cannot be read or the PDF cannot be written
     */
    byte[] signAt(String key, SignOverlay overlay);
}
