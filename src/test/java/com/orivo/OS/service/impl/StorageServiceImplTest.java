package com.orivo.OS.service.impl;

import com.orivo.OS.config.R2Properties;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.StorageBucketResolver;
import com.orivo.OS.service.StorageService;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests of {@link StorageServiceImpl} with a mocked S3 client (no real R2).
 *
 * @author Claude Code
 */
class StorageServiceImplTest {

    private final S3Client client = mock(S3Client.class);
    private final R2Properties properties = properties();
    private final StorageServiceImpl service =
            new StorageServiceImpl(client, properties, new StorageBucketResolver(properties));

    @Test
    void putBytes_putsContentUnderTheExactKey() throws IOException {
        byte[] content = {1, 2, 3, 4};

        String key = service.putBytes("contracts/p/contract.pdf", content, "application/pdf");

        ArgumentCaptor<PutObjectRequest> request = ArgumentCaptor.forClass(PutObjectRequest.class);
        ArgumentCaptor<RequestBody> body = ArgumentCaptor.forClass(RequestBody.class);
        verify(client).putObject(request.capture(), body.capture());
        assertThat(key).isEqualTo("contracts/p/contract.pdf");
        assertThat(request.getValue().bucket()).isEqualTo("test-bucket");
        assertThat(request.getValue().key()).isEqualTo(key);
        assertThat(request.getValue().contentType()).isEqualTo("application/pdf");
        assertThat(request.getValue().contentLength()).isEqualTo(4L);
        assertThat(request.getValue().acl()).isNull();
        assertThat(body.getValue().contentStreamProvider().newStream().readAllBytes()).isEqualTo(content);
    }

    @Test
    void putBytes_clientFailure_propagates() {
        RuntimeException failure = new RuntimeException("R2 down");
        when(client.putObject(any(PutObjectRequest.class), any(RequestBody.class))).thenThrow(failure);

        assertThatThrownBy(() -> service.putBytes("k", new byte[0], "application/pdf")).isSameAs(failure);
    }

    @ParameterizedTest
    @CsvSource({"project/p/reference/a.png, private-bucket", "users/avts/u.png, test-bucket"})
    void everyOperation_usesTheBucketOfTheKey(String key, String bucket) throws IOException {
        MockMultipartFile file = new MockMultipartFile("f", "a.png", "image/png", new byte[]{1, 2});
        when(client.getObjectAsBytes(any(GetObjectRequest.class))).thenReturn(response());

        assertThat(service.uploadWithKey(file, key)).isEqualTo(key);
        service.putBytes(key, new byte[]{1}, "image/png");
        service.getObject(key);
        service.getObjectAsBase64(key);
        service.delete(key);

        ArgumentCaptor<PutObjectRequest> puts = ArgumentCaptor.forClass(PutObjectRequest.class);
        ArgumentCaptor<GetObjectRequest> gets = ArgumentCaptor.forClass(GetObjectRequest.class);
        ArgumentCaptor<DeleteObjectRequest> delete = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(client, times(2)).putObject(puts.capture(), any(RequestBody.class));
        verify(client, times(2)).getObjectAsBytes(gets.capture());
        verify(client).deleteObject(delete.capture());
        assertThat(puts.getAllValues()).allSatisfy(r -> {
            assertThat(r.bucket()).isEqualTo(bucket);
            assertThat(r.key()).isEqualTo(key);
        });
        assertThat(gets.getAllValues()).allSatisfy(r -> {
            assertThat(r.bucket()).isEqualTo(bucket);
            assertThat(r.key()).isEqualTo(key);
        });
        assertThat(delete.getValue().bucket()).isEqualTo(bucket);
        assertThat(delete.getValue().key()).isEqualTo(key);
    }

    @Test
    void upload_buildsKeyInFolderWithSafeExtension() throws IOException {
        MockMultipartFile file = new MockMultipartFile("f", "me.png", "image/png", new byte[]{1});

        String key = service.upload(file, "users/x");

        assertThat(key).startsWith("users/x/").endsWith(".png");
        ArgumentCaptor<PutObjectRequest> request = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(client).putObject(request.capture(), any(RequestBody.class));
        assertThat(request.getValue().bucket()).isEqualTo("test-bucket");
        assertThat(request.getValue().key()).isEqualTo(key);
    }

    @Test
    void getObject_returnsBytesAndContentType_andBase64Encodes() {
        when(client.getObjectAsBytes(any(GetObjectRequest.class))).thenReturn(response());

        StorageService.StoredObject object = service.getObject("project/p/a.pdf");

        assertThat(object.content()).isEqualTo(new byte[]{1, 2, 3});
        assertThat(object.contentType()).isEqualTo("application/pdf");
        assertThat(service.getObjectAsBase64("project/p/a.pdf")).isEqualTo("AQID");
    }

    @Test
    void getObject_missingKey_isStorageObjectNotFound() {
        NoSuchKeyException missing = NoSuchKeyException.builder().message("nope").build();
        when(client.getObjectAsBytes(any(GetObjectRequest.class))).thenThrow(missing);

        for (ThrowingCallable call : List.<ThrowingCallable>of(
                () -> service.getObject("project/p/a.pdf"),
                () -> service.getObjectAsBase64("contracts/p/contract.pdf"))) {
            assertThatThrownBy(call)
                    .isInstanceOf(AppException.class)
                    .hasCause(missing)
                    .extracting(e -> ((AppException) e).getErrorCode())
                    .isEqualTo(ErrorCode.STORAGE_OBJECT_NOT_FOUND);
        }
        assertThat(ErrorCode.STORAGE_OBJECT_NOT_FOUND.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void otherS3Errors_areRethrownByEveryOperation() {
        S3Exception denied = (S3Exception) S3Exception.builder().statusCode(403).message("denied")
                .awsErrorDetails(AwsErrorDetails.builder().errorCode("AccessDenied").build()).build();
        MockMultipartFile file = new MockMultipartFile("f", "a.png", "image/png", new byte[]{1});
        when(client.getObjectAsBytes(any(GetObjectRequest.class))).thenThrow(denied);
        when(client.putObject(any(PutObjectRequest.class), any(RequestBody.class))).thenThrow(denied);
        when(client.deleteObject(any(DeleteObjectRequest.class))).thenThrow(denied);

        assertThatThrownBy(() -> service.getObject("project/p/a")).isSameAs(denied);
        assertThatThrownBy(() -> service.putBytes("project/p/a", new byte[0], "image/png")).isSameAs(denied);
        assertThatThrownBy(() -> service.uploadWithKey(file, "project/p/a")).isSameAs(denied);
        assertThatThrownBy(() -> service.delete("project/p/a")).isSameAs(denied);
    }

    @Test
    void getPublicUrl_projectKey_isRefused() {
        assertThatThrownBy(() -> service.getPublicUrl("project/p/contract/contract.pdf"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void getPublicUrl_avatarKey_usesPublicHost() {
        assertThat(service.getPublicUrl("users/avts/u.png"))
                .isEqualTo("https://cdn.example.com/users/avts/u.png");
    }

    @Test
    void getPublicUrl_notConfigured_throws() {
        properties.setPublicUrl(" ");

        assertThatThrownBy(() -> service.getPublicUrl("users/avts/u.png"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.STORAGE_PUBLIC_URL_NOT_CONFIGURED);
    }

    private static R2Properties properties() {
        R2Properties properties = new R2Properties();
        properties.setBucket("test-bucket");
        properties.setPrivateBucket("private-bucket");
        properties.setPublicUrl("https://cdn.example.com");
        return properties;
    }

    private static ResponseBytes<GetObjectResponse> response() {
        return ResponseBytes.fromByteArray(
                GetObjectResponse.builder().contentType("application/pdf").build(), new byte[]{1, 2, 3});
    }
}
