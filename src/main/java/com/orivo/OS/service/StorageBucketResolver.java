package com.orivo.OS.service;

import com.orivo.OS.config.R2Properties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Routes an R2 object key to its bucket (SD-epic-3 section 11): keys starting with {@code project/}
 * (every {@link StorageKeys} output) go to the private bucket {@code app.r2.private-bucket}; all other
 * keys (avatars, legacy {@code projects/...} and {@code contracts/...} keys) go to the existing bucket
 * {@code app.r2.bucket}.
 * <p>
 * Construction fails when either bucket name is blank, so the application refuses to start without
 * {@code R2_PRIVATE_BUCKET}.
 *
 * @author Claude Code
 */
@Slf4j
@Component
public class StorageBucketResolver {

    private final String publicBucket;
    private final String privateBucket;

    /**
     * Creates the resolver from the R2 properties.
     *
     * @param r2Properties the R2 configuration
     * @throws IllegalStateException if {@code app.r2.bucket} or {@code app.r2.private-bucket} is blank
     */
    public StorageBucketResolver(R2Properties r2Properties) {
        this.publicBucket = requireBucket(r2Properties.getBucket(), "app.r2.bucket (R2_BUCKET)");
        this.privateBucket = requireBucket(r2Properties.getPrivateBucket(),
                "app.r2.private-bucket (R2_PRIVATE_BUCKET)");
        if (publicBucket.equals(privateBucket)) {
            throw new IllegalStateException("app.r2.private-bucket must differ from app.r2.bucket");
        }
        log.info("StorageBucketResolver - buckets configured: existing={}, private={}", publicBucket, privateBucket);
    }

    /**
     * Returns the bucket that holds the given key.
     *
     * @param key the object key
     * @return the private bucket for project asset keys, otherwise the existing bucket
     */
    public String bucketFor(String key) {
        return StorageKeys.isProjectAsset(key) ? privateBucket : publicBucket;
    }

    private static String requireBucket(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required R2 bucket configuration: " + name);
        }
        return value.trim();
    }
}
