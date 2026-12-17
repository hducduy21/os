package com.orivo.OS.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Binding for {@code app.r2.*} properties used to configure the Cloudflare R2 S3 client.
 *
 * @author Claude Code
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.r2")
public class R2Properties {

    /** Cloudflare account ID — forms the R2 endpoint hostname. */
    private String accountId;

    /** R2 API token access key. */
    private String accessKey;

    /** R2 API token secret key. */
    private String secretKey;

    /** Existing R2 bucket: avatars and legacy keys (public access as configured today). */
    private String bucket;

    /**
     * Private R2 bucket for every project asset key ({@code project/...}); no public host.
     * Required: {@link com.orivo.OS.service.StorageBucketResolver} fails startup if it is blank.
     */
    private String privateBucket;

    /**
     * Optional custom public URL of the existing bucket (e.g. a Cloudflare R2 public bucket domain or a CDN URL).
     * Required to generate public (non-presigned) avatar links; never used for project assets.
     */
    private String publicUrl;
}
