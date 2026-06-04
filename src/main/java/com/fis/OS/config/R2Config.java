package com.fis.OS.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;

/**
 * Spring configuration that wires an {@link S3Client} and {@link S3Presigner} pointing at
 * the Cloudflare R2 endpoint derived from {@link R2Properties}.
 *
 * @author Claude Code
 */
@Configuration
@EnableConfigurationProperties(R2Properties.class)
public class R2Config {

    private static final String R2_ENDPOINT_TEMPLATE = "https://%s.r2.cloudflarestorage.com";

    /**
     * Creates the S3-compatible client configured for Cloudflare R2.
     *
     * @param props the R2 connection properties
     * @return a configured {@link S3Client}
     */
    @Bean
    public S3Client r2Client(R2Properties props) {
        return S3Client.builder()
                .endpointOverride(URI.create(R2_ENDPOINT_TEMPLATE.formatted(props.getAccountId())))
                .region(Region.of("auto"))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(props.getAccessKey(), props.getSecretKey())
                ))
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(true)
                        .build())
                .build();
    }

    /**
     * Creates the presigner used to generate short-lived, pre-authenticated download URLs.
     *
     * @param props the R2 connection properties
     * @return a configured {@link S3Presigner}
     */
    @Bean
    public S3Presigner r2Presigner(R2Properties props) {
        return S3Presigner.builder()
                .endpointOverride(URI.create(R2_ENDPOINT_TEMPLATE.formatted(props.getAccountId())))
                .region(Region.of("auto"))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(props.getAccessKey(), props.getSecretKey())
                ))
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(true)
                        .build())
                .build();
    }
}
