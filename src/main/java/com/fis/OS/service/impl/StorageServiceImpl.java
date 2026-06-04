package com.fis.OS.service.impl;

import com.fis.OS.config.R2Properties;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.service.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.io.IOException;
import java.time.Duration;
import java.util.UUID;

/**
 * Cloudflare R2 implementation of {@link StorageService} using the AWS SDK v2 S3 client.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StorageServiceImpl implements StorageService {

    private final S3Client r2Client;
    private final S3Presigner r2Presigner;
    private final R2Properties r2Properties;

    /**
     * {@inheritDoc}
     */
    @Override
    public String upload(MultipartFile file, String folder) throws IOException {
        log.info("upload - start: folder={}, originalFilename={}", folder, file.getOriginalFilename());

        String key = folder + "/" + UUID.randomUUID() + getExtension(file);

        r2Client.putObject(
                PutObjectRequest.builder()
                        .bucket(r2Properties.getBucket())
                        .key(key)
                        .contentType(file.getContentType())
                        .contentLength(file.getSize())
                        .build(),
                RequestBody.fromInputStream(file.getInputStream(), file.getSize())
        );

        log.info("upload - end: key={}", key);
        return key;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void delete(String key) {
        log.info("delete - start: key={}", key);

        r2Client.deleteObject(
                DeleteObjectRequest.builder()
                        .bucket(r2Properties.getBucket())
                        .key(key)
                        .build()
        );

        log.info("delete - end: key={}", key);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getPublicUrl(String key) {
        String publicUrl = r2Properties.getPublicUrl();
        if (publicUrl == null || publicUrl.isBlank()) {
            throw new AppException(ErrorCode.STORAGE_PUBLIC_URL_NOT_CONFIGURED);
        }
        return publicUrl.stripTrailing() + "/" + key;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getPresignedUrl(String key, Duration expiry) {
        log.info("getPresignedUrl - start: key={}, expiry={}", key, expiry);

        String url = r2Presigner.presignGetObject(
                GetObjectPresignRequest.builder()
                        .signatureDuration(expiry)
                        .getObjectRequest(req -> req
                                .bucket(r2Properties.getBucket())
                                .key(key))
                        .build()
        ).url().toString();

        log.info("getPresignedUrl - end: key={}", key);
        return url;
    }

    private String getExtension(MultipartFile file) {
        String original = file.getOriginalFilename();
        if (original == null || !original.contains(".")) {
            return "";
        }
        return original.substring(original.lastIndexOf('.'));
    }
}
