package com.orivo.OS.service;

/**
 * Applies a signature (and an optional text such as the place of signing) to a PDF stored in R2 and stores the result
 * as a new object (SD-epic-3 §20.2, §24.3). The source object is never changed, so a caller whose transaction fails
 * keeps its unsigned document. Shared by customer sign (US-21), Orivo sign (US-23) and the epic-4 appendix.
 *
 * @author Claude Code
 */
public interface SignedPdfStore {

    /**
     * Loads the object at {@code sourceKey}, locates every token of {@code overlay} first, then draws the image (and
     * the text) in one document and stores it once at {@code targetKey}.
     *
     * @param sourceKey            the storage key of the PDF to sign
     * @param targetKey            a new key from {@link StorageKeys}; must differ from {@code sourceKey}
     * @param overlay              what to draw and where
     * @param expectedSourceSha256 lower-case hex SHA-256 the source must have; null = not checked
     * @return the hashes of the source and of the stored signed PDF
     * @throws com.orivo.OS.exception.AppException {@code DOCUMENT_CHANGED} (409) if the source does not have the
     *         expected hash; {@code SIGN_PLACEHOLDER_NOT_FOUND} (422) if any token is missing; {@code INVALID_SIGN_PLACE}
     *         (400) if the text cannot be printed by the overlay font or does not fit;
     *         {@code STORAGE_OBJECT_NOT_FOUND} (404) if the object is missing; {@code CONTRACT_SIGNING_FAILED} (500) if
     *         the PDF/image/font cannot be read or the PDF cannot be written. Nothing is stored in these cases
     */
    SignedPdf signAt(String sourceKey, String targetKey, SignOverlay overlay, String expectedSourceSha256);

    /**
     * Hashes of one signing (lower-case hex SHA-256).
     *
     * @param sourceSha256 the PDF before the signature was drawn
     * @param signedSha256 the stored PDF
     */
    record SignedPdf(String sourceSha256, String signedSha256) {
    }
}
