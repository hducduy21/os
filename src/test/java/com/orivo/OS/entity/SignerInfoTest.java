package com.orivo.OS.entity;

import com.orivo.OS.entity.enums.SignerIdType;
import org.hibernate.type.format.jackson.JacksonJsonFormatMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests of {@link SignerInfo}: JSON column mapping through Hibernate's Jackson mapper and {@code toString}.
 *
 * @author Claude Code
 */
class SignerInfoTest {

    private final JacksonJsonFormatMapper mapper = new JacksonJsonFormatMapper();

    private static SignerInfo.SignerInfoBuilder signer() {
        return SignerInfo.builder()
                .name("Nguyễn Văn A")
                .idType(SignerIdType.CCCD)
                .idNumber("012345678901")
                .phone("0912345678")
                .email("signer@example.com")
                .address("Hà Nội")
                .updatedAt(LocalDateTime.of(2026, 12, 5, 10, 15, 30));
    }

    private String write(SignerInfo value) {
        return mapper.toString(value, SignerInfo.class);
    }

    private SignerInfo read(String json) {
        return mapper.fromString(json, SignerInfo.class);
    }

    @ParameterizedTest
    @EnumSource(SignerIdType.class)
    void json_roundTrip_keepsAllFields(SignerIdType idType) {
        SignerInfo original = signer().idType(idType).build();

        assertThat(read(write(original))).isEqualTo(original);
    }

    @Test
    void json_updatedAt_isStoredAsIsoText() {
        assertThat(write(signer().build())).contains("\"updatedAt\":\"2026-12-05T10:15:30\"");
    }

    @Test
    void json_updatedAtWithNanos_roundTrips() {
        SignerInfo original = signer().updatedAt(LocalDateTime.of(2026, 12, 5, 10, 15, 0, 123456000)).build();

        assertThat(read(write(original)).getUpdatedAt()).isEqualTo(original.getUpdatedAt());
    }

    @Test
    void json_nullFields_roundTrip() {
        SignerInfo original = new SignerInfo();

        assertThat(read(write(original))).isEqualTo(original);
    }

    @Test
    void json_blankUpdatedAt_readsAsNull() {
        assertThat(read("{\"updatedAt\":\"  \"}").getUpdatedAt()).isNull();
    }

    @Test
    void json_invalidUpdatedAt_fails() {
        assertThatThrownBy(() -> read("{\"updatedAt\":\"yesterday\"}"))
                .hasStackTraceContaining("not an ISO-8601 local date-time");
    }

    @Test
    void json_unknownProperty_isIgnored() {
        assertThat(read("{\"name\":\"A\",\"idTitle\":\"ID number\"}").getName()).isEqualTo("A");
    }

    @Test
    void toString_excludesIdNumber() {
        assertThat(signer().build().toString())
                .contains("Nguyễn Văn A")
                .doesNotContain("012345678901")
                .doesNotContain("idNumber");
    }

    @Test
    void contractToString_excludesSignerSnapshot() {
        Contract contract = Contract.builder().signerInfo(signer().build()).build();

        assertThat(contract.toString()).doesNotContain("012345678901").doesNotContain("signerInfo=");
    }
}
