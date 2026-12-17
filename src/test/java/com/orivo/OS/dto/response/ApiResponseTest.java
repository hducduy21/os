package com.orivo.OS.dto.response;

import com.orivo.OS.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link ApiResponse} error factories and JSON shape (US-11).
 *
 * @author Claude Code
 */
class ApiResponseTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void errorWithErrorCode_setsCodeAndMessageNoData() {
        ApiResponse<Void> r = ApiResponse.error(ErrorCode.DATA_CONFLICT);

        assertThat(r.isSuccess()).isFalse();
        assertThat(r.getCode()).isEqualTo("DATA_CONFLICT");
        assertThat(r.getMessage()).isEqualTo(ErrorCode.DATA_CONFLICT.getMessage());
        assertThat(r.getData()).isNull();
    }

    @Test
    void errorWithErrorCodeAndData_keepsData() {
        ApiResponse<Map<String, String>> r = ApiResponse.error(ErrorCode.VALIDATION_ERROR, Map.of("a", "b"));

        assertThat(r.getCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(r.getData()).containsEntry("a", "b");
    }

    @Test
    void errorWithExplicitMessage_usesMessageAndCodeName() {
        ApiResponse<Void> r = ApiResponse.error(ErrorCode.INTERNAL_ERROR, "custom", null);

        assertThat(r.getMessage()).isEqualTo("custom");
        assertThat(r.getCode()).isEqualTo("INTERNAL_ERROR");
    }

    @Test
    void legacyErrorString_hasNoCode() {
        assertThat(ApiResponse.error("x").getCode()).isNull();
    }

    @Test
    void successJson_omitsCode() {
        JsonNode json = mapper.valueToTree(ApiResponse.success("d", "ok"));

        assertThat(json.has("code")).isFalse();
        assertThat(json.get("success").asBoolean()).isTrue();
        assertThat(json.get("message").asText()).isEqualTo("ok");
        assertThat(json.get("data").asText()).isEqualTo("d");
    }

    @Test
    void errorJson_includesCode() {
        JsonNode json = mapper.valueToTree(ApiResponse.error(ErrorCode.UNAUTHORIZED));

        assertThat(json.get("code").asText()).isEqualTo("UNAUTHORIZED");
        assertThat(json.get("success").asBoolean()).isFalse();
    }
}
