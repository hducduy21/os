package com.orivo.OS.config;

import com.orivo.OS.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link SecurityErrorWriter}.
 *
 * @author Claude Code
 */
class SecurityErrorWriterTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final SecurityErrorWriter writer = new SecurityErrorWriter(mapper);

    @Test
    void write_setsStatusJsonContentTypeAndBodyWithCode() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        writer.write(response, ErrorCode.ACCOUNT_BANNED);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentType()).startsWith("application/json");
        JsonNode body = mapper.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("code").asString()).isEqualTo("ACCOUNT_BANNED");
        assertThat(body.get("message").asString()).isEqualTo(ErrorCode.ACCOUNT_BANNED.getMessage());
    }

    @Test
    void write_usesStatusOfEachErrorCode() throws Exception {
        MockHttpServletResponse disabled = new MockHttpServletResponse();
        MockHttpServletResponse unauthorized = new MockHttpServletResponse();

        writer.write(disabled, ErrorCode.ACCOUNT_DISABLED);
        writer.write(unauthorized, ErrorCode.UNAUTHORIZED);

        assertThat(disabled.getStatus()).isEqualTo(403);
        assertThat(mapper.readTree(disabled.getContentAsString()).get("code").asString()).isEqualTo("ACCOUNT_DISABLED");
        assertThat(unauthorized.getStatus()).isEqualTo(ErrorCode.UNAUTHORIZED.getStatus().value());
    }
}
