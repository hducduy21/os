package com.orivo.OS.service;

import com.orivo.OS.entity.SignatureEvidence;
import com.orivo.OS.entity.SigningOtp;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.IdentityVerificationMethod;
import com.orivo.OS.repository.SignatureEvidenceRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Unit tests of {@link ClientInfo} and {@link SignatureEvidenceRecorder} (US-119).
 *
 * @author Claude Code
 */
class SigningSupportTest {

    @Test
    void clientInfo_cleansAndCutsAndHidesItsValues() {
        ClientInfo info = ClientInfo.of("fe80::1%en0", " Agent\r\n/1.0 " + "x".repeat(600));

        assertThat(info.ip()).isEqualTo("fe80::1");
        assertThat(info.userAgent()).startsWith("Agent/1.0").hasSize(ClientInfo.USER_AGENT_MAX);
        assertThat(info.toString()).doesNotContain("fe80").doesNotContain("Agent");
    }

    @ParameterizedTest
    @NullAndEmptySource
    void clientInfo_missingValues(String value) {
        ClientInfo info = ClientInfo.of(value, value);

        assertThat(info.ip()).isEqualTo("unknown");
        assertThat(info.userAgent()).isNull();
    }

    @Test
    void record_consumesTheCodeAndStoresTheEvidenceOfThatSignature() {
        SignatureEvidenceRepository repository = mock(SignatureEvidenceRepository.class);
        SigningOtp otp = SigningOtp.builder().id(UUID.randomUUID()).build();
        User signer = User.builder().email("owner@example.com").build();
        signer.setId(UUID.randomUUID());
        LocalDateTime signedAt = LocalDateTime.of(2026, 12, 23, 10, 0);
        SigningDocument document = new SigningDocument(UUID.randomUUID(), null, 3, "unsigned-key");
        UUID admin = UUID.randomUUID();

        new SignatureEvidenceRecorder(repository).record(otp, signer, ClientInfo.of("203.0.113.1", "UA"), signedAt,
                document, "signed-key", new SignedPdfStore.SignedPdf("a".repeat(64), "b".repeat(64)),
                new SignatureEvidenceRecorder.Verification(IdentityVerificationMethod.IN_PERSON,
                        signedAt.minusDays(1), admin));

        assertThat(otp.getConsumedAt()).isEqualTo(signedAt);
        ArgumentCaptor<SignatureEvidence> captor = ArgumentCaptor.forClass(SignatureEvidence.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue())
                .extracting("projectId", "changeRequestId", "signerUserId", "signerEmail", "signedAt", "ipAddress",
                        "userAgent", "documentRevision", "sourceSha256", "signedSha256", "sourceFileKey",
                        "signedFileKey", "otpId", "verificationMethod", "verifiedAt", "verifiedBy")
                .containsExactly(document.projectId(), null, signer.getId(), "owner@example.com", signedAt,
                        "203.0.113.1", "UA", 3, "a".repeat(64), "b".repeat(64), "unsigned-key", "signed-key",
                        otp.getId(), IdentityVerificationMethod.IN_PERSON, signedAt.minusDays(1), admin);
    }

    @Test
    void evidence_isImmutable() {
        assertThat(SignatureEvidence.class.isAnnotationPresent(org.hibernate.annotations.Immutable.class)).isTrue();
    }
}
