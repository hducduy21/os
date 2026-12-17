package com.orivo.OS.service;

import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * Abstraction over the Cloudflare R2 object storage.
 *
 * @author Claude Code
 */
public interface StorageService {

    /**
     * Uploads a multipart file to R2 under the given folder prefix and returns the object key.
     *
     * @param file   the file to upload
     * @param folder logical folder / prefix (e.g. "references")
     * @return the object key stored in R2
     * @throws IOException if the file input stream cannot be read
     */
    String upload(MultipartFile file, String folder) throws IOException;

    /**
     * Uploads a multipart file to R2 under an explicit, caller-provided key, overwriting any
     * existing object at that key.
     *
     * @param file the file to upload
     * @param key  the exact object key to store the file under
     * @return the object key stored in R2 (same as {@code key})
     * @throws IOException if the file input stream cannot be read
     */
    String uploadWithKey(MultipartFile file, String key) throws IOException;

    /**
     * Uploads a multipart file under an explicit key with a caller-chosen content type (US-12: the type
     * detected from the file's magic bytes, never the client-declared one), overwriting any existing object.
     *
     * @param file        the file to upload
     * @param key         the exact object key to store the file under
     * @param contentType the MIME type to store on the object
     * @return the object key stored in R2 (same as {@code key})
     * @throws IOException if the file input stream cannot be read
     */
    String uploadWithKey(MultipartFile file, String key, String contentType) throws IOException;

    /**
     * Uploads raw bytes to R2 under an explicit key, overwriting any existing object at that key.
     * Used for private objects (e.g. the contract PDF) that are never exposed through a public URL.
     *
     * @param key         the exact object key
     * @param content     the bytes to store
     * @param contentType the MIME type to store on the object
     * @return the object key stored in R2 (same as {@code key})
     */
    String putBytes(String key, byte[] content, String contentType);

    /**
     * Deletes an object from R2.
     *
     * @param key the object key to delete
     */
    void delete(String key);

    /**
     * Returns the public URL for an object key using the configured {@code app.r2.public-url}.
     * Throws if no public URL is configured.
     *
     * @param key the object key
     * @return the public URL string
     */
    String getPublicUrl(String key);

    /**
     * Downloads an object from R2 and returns its content as a Base64-encoded string.
     *
     * @param key the object key
     * @return the Base64-encoded object content
     */
    String getObjectAsBase64(String key);

    /**
     * Downloads an object from R2 and returns its raw bytes along with its stored content type.
     *
     * @param key the object key
     * @return the object's raw bytes and content type
     */
    StoredObject getObject(String key);

    /**
     * Raw object bytes paired with the content type stored in R2, suitable for streaming
     * directly back in an HTTP response.
     *
     * @param content     the raw object bytes
     * @param contentType the MIME type stored on the R2 object
     */
    record StoredObject(byte[] content, String contentType) {
    }
}
