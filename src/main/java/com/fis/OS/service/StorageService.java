package com.fis.OS.service;

import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;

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
     * @param folder logical folder / prefix (e.g. "references", "proposals")
     * @return the object key stored in R2
     * @throws IOException if the file input stream cannot be read
     */
    String upload(MultipartFile file, String folder) throws IOException;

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
     * Generates a pre-signed GET URL that is valid for the specified duration.
     *
     * @param key    the object key
     * @param expiry how long the URL should remain valid
     * @return the presigned URL string
     */
    String getPresignedUrl(String key, Duration expiry);
}
