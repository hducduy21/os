package com.orivo.OS.dto.response;

import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.enums.SignerIdType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Instant;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link SignerInfoResponse#from(SignerInfo)}.
 *
 * @author Claude Code
 */
class SignerInfoResponseTest {

    @Test
    void from_null_returnsNull() {
        assertThat(SignerInfoResponse.from(null)).isNull();
    }

    @ParameterizedTest
    @EnumSource(SignerIdType.class)
    void from_mapsAllFieldsAndDerivesIdTitle(SignerIdType idType) {
        SignerInfo stored = SignerInfo.builder()
                .name("A").idType(idType).idNumber("012345678901").phone("0912345678")
                .email("a@example.com").address("Ha Noi")
                .updatedAt(LocalDateTime.of(2026, 12, 5, 10, 0))
                .build();

        SignerInfoResponse response = SignerInfoResponse.from(stored);

        assertThat(response).usingRecursiveComparison().ignoringFields("idTitle", "updatedAt").isEqualTo(stored);
        // stored value is UTC wall time, returned as the same instant (BUG-032)
        assertThat(response.getUpdatedAt()).isEqualTo(Instant.parse("2026-12-05T10:00:00Z"));
        assertThat(response.getIdTitle()).isEqualTo(idType.title());
    }

    @Test
    void from_noIdType_idTitleNull() {
        SignerInfoResponse response = SignerInfoResponse.from(SignerInfo.builder().name("A").build());

        assertThat(response.getIdType()).isNull();
        assertThat(response.getIdTitle()).isNull();
    }

    @Test
    void toString_excludesIdNumber() {
        SignerInfoResponse response = SignerInfoResponse.builder().name("A").idNumber("012345678901").build();

        assertThat(response.toString()).doesNotContain("012345678901");
    }
}
