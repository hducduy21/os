package com.orivo.OS.service.impl;

import com.orivo.OS.config.R2Properties;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.StorageBucketResolver;
import com.orivo.OS.service.StorageKeys;
import com.orivo.OS.service.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.IOException;
import java.util.Base64;
import java.util.UUID;

/**
 * Cloudflare R2 implementation of {@link StorageService} using the AWS SDK v2 S3 client.
 * The bucket of every operation comes from {@link StorageBucketResolver#bucketFor(String)}:
 * project asset keys ({@code project/...}) use the private bucket, everything else the existing bucket.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StorageServiceImpl implements StorageService {

    private final S3Client r2Client;
    private final R2Properties r2Properties;
    private final StorageBucketResolver bucketResolver;

    /**
     * {@inheritDoc}
     */
    @Override
    public String upload(MultipartFile file, String folder) throws IOException {
        log.info("upload - start: folder={}, originalFilename={}", folder, file.getOriginalFilename());

        String key = folder + "/" + UUID.randomUUID() + StorageKeys.extensionOf(file.getOriginalFilename());
        putMultipart(key, file);

        log.info("upload - end: key={}", key);
        return key;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String uploadWithKey(MultipartFile file, String key) throws IOException {
        log.info("uploadWithKey - start: key={}, originalFilename={}", key, file.getOriginalFilename());

        putMultipart(key, file);

        log.info("uploadWithKey - end: key={}", key);
        return key;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String uploadWithKey(MultipartFile file, String key, String contentType) throws IOException {
        log.info("uploadWithKey - start: key={}, contentType={}", key, contentType);

        putMultipart(key, file, contentType);

        log.info("uploadWithKey - end: key={}", key);
        return key;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String putBytes(String key, byte[] content, String contentType) {
        log.info("putBytes - start: key={}, size={}", key, content.length);

        String bucket = bucketResolver.bucketFor(key);
        try {
            r2Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(bucket)
                            .key(key)
                            .contentType(contentType)
                            .contentLength((long) content.length)
                            .build(),
                    RequestBody.fromBytes(content)
            );
        } catch (S3Exception e) {
            logStorageFailure("putBytes", bucket, e);
            throw e;
        }

        log.info("putBytes - end: key={}", key);
        return key;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void delete(String key) {
        log.info("delete - start: key={}", key);

        String bucket = bucketResolver.bucketFor(key);
        try {
            r2Client.deleteObject(
                    DeleteObjectRequest.builder()
                            .bucket(bucket)
                            .key(key)
                            .build()
            );
        } catch (S3Exception e) {
            logStorageFailure("delete", bucket, e);
            throw e;
        }

        log.info("delete - end: key={}", key);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getPublicUrl(String key) {
        if (StorageKeys.isProjectAsset(key)) {
            throw new IllegalArgumentException("Project assets have no public URL");
        }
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
    public String getObjectAsBase64(String key) {
        log.info("getObjectAsBase64 - start: key={}", key);

        String content = Base64.getEncoder().encodeToString(fetch("getObjectAsBase64", key).asByteArray());

        log.info("getObjectAsBase64 - end: key={}", key);
        return content;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public StoredObject getObject(String key) {
        log.info("getObject - start: key={}", key);

        ResponseBytes<GetObjectResponse> response = fetch("getObject", key);
        StoredObject result = new StoredObject(response.asByteArray(), response.response().contentType());

        log.info("getObject - end: key={}", key);
        return result;
    }

    private void putMultipart(String key, MultipartFile file) throws IOException {
        putMultipart(key, file, file.getContentType());
    }

    private void putMultipart(String key, MultipartFile file, String contentType) throws IOException {
        String bucket = bucketResolver.bucketFor(key);
        try {
            r2Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(bucket)
                            .key(key)
                            .contentType(contentType)
                            .contentLength(file.getSize())
                            .build(),
                    RequestBody.fromInputStream(file.getInputStream(), file.getSize())
            );
        } catch (S3Exception e) {
            logStorageFailure("putMultipart", bucket, e);
            throw e;
        }
    }

    /**
     * Downloads an object from the bucket of its key. A missing object becomes
     * {@code STORAGE_OBJECT_NOT_FOUND} (404); any other storage error (missing bucket, access denied)
     * is logged with the bucket name and rethrown (500).
     */
    private ResponseBytes<GetObjectResponse> fetch(String operation, String key) {
        String bucket = bucketResolver.bucketFor(key);
        try {
            return r2Client.getObjectAsBytes(
                    GetObjectRequest.builder()
                            .bucket(bucket)
                            .key(key)
                            .build()
            );
        } catch (NoSuchKeyException e) {
            log.warn("{} - object not found in bucket {}", operation, bucket);
            throw new AppException(ErrorCode.STORAGE_OBJECT_NOT_FOUND, e);
        } catch (S3Exception e) {
            logStorageFailure(operation, bucket, e);
            throw e;
        }
    }

    private void logStorageFailure(String operation, String bucket, S3Exception e) {
        log.error("{} - storage error on bucket {}: status={}, code={}", operation, bucket, e.statusCode(),
                e.awsErrorDetails() != null ? e.awsErrorDetails().errorCode() : null);
    }
}
