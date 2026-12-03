package com.fis.OS.service.impl;

import com.fis.OS.config.R2Properties;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests of {@link StorageServiceImpl#putBytes} with a mocked S3 client (no real R2).
 *
 * @author Claude Code
 */
class StorageServiceImplTest {

    private final S3Client client = mock(S3Client.class);
    private final R2Properties properties = mock(R2Properties.class);
    private final StorageServiceImpl service = new StorageServiceImpl(client, properties);

    @Test
    void putBytes_putsContentUnderTheExactKey() throws IOException {
        when(properties.getBucket()).thenReturn("test-bucket");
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
}
