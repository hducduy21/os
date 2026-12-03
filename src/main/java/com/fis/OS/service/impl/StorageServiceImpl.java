package com.fis.OS.service.impl;

import com.fis.OS.config.R2Properties;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.service.StorageService;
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
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.IOException;
import java.util.Base64;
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
    public String uploadWithKey(MultipartFile file, String key) throws IOException {
        log.info("uploadWithKey - start: key={}, originalFilename={}", key, file.getOriginalFilename());

        r2Client.putObject(
                PutObjectRequest.builder()
                        .bucket(r2Properties.getBucket())
                        .key(key)
                        .contentType(file.getContentType())
                        .contentLength(file.getSize())
                        .build(),
                RequestBody.fromInputStream(file.getInputStream(), file.getSize())
        );

        log.info("uploadWithKey - end: key={}", key);
        return key;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String putBytes(String key, byte[] content, String contentType) {
        log.info("putBytes - start: key={}, size={}", key, content.length);

        r2Client.putObject(
                PutObjectRequest.builder()
                        .bucket(r2Properties.getBucket())
                        .key(key)
                        .contentType(contentType)
                        .contentLength((long) content.length)
                        .build(),
                RequestBody.fromBytes(content)
        );

        log.info("putBytes - end: key={}", key);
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
    public String getObjectAsBase64(String key) {
        log.info("getObjectAsBase64 - start: key={}", key);

        byte[] bytes = r2Client.getObjectAsBytes(
                GetObjectRequest.builder()
                        .bucket(r2Properties.getBucket())
                        .key(key)
                        .build()
        ).asByteArray();
        String content = Base64.getEncoder().encodeToString(bytes);

        log.info("getObjectAsBase64 - end: key={}", key);
        return content;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public StoredObject getObject(String key) {
        log.info("getObject - start: key={}", key);

        ResponseBytes<GetObjectResponse> response = r2Client.getObjectAsBytes(
                GetObjectRequest.builder()
                        .bucket(r2Properties.getBucket())
                        .key(key)
                        .build()
        );
        StoredObject result = new StoredObject(response.asByteArray(), response.response().contentType());

        log.info("getObject - end: key={}", key);
        return result;
    }

    private String getExtension(MultipartFile file) {
        String original = file.getOriginalFilename();
        if (original == null || !original.contains(".")) {
            return "";
        }
        return original.substring(original.lastIndexOf('.'));
    }
}
