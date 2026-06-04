package com.fis.OS.config;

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

    /** Target R2 bucket name. */
    private String bucket;

    /**
     * Optional custom public URL (e.g. a Cloudflare R2 public bucket domain or a CDN URL).
     * Required to generate public (non-presigned) object links.
     */
    private String publicUrl;
}
