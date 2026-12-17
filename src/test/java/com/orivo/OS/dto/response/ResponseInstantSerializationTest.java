package com.orivo.OS.dto.response;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Date-times of response DTOs end with {@code Z} on both wire formats of the application: the REST JSON
 * mapper and the STOMP message converter (SD-epic-3 §21.7). Needs the application context for the
 * configured mapper and converter.
 *
 * @author Claude Code
 */
@SpringBootTest
@ActiveProfiles("test")
class ResponseInstantSerializationTest {

    private static final String JSON = "\"createdAt\":\"2026-12-13T05:04:03.123456Z\"";

    private final ChatMessageResponse message = ChatMessageResponse.builder()
            .createdAt(Instant.parse("2026-12-13T05:04:03.123456Z"))
            .build();

    @Autowired
    private JsonMapper jsonMapper;
    @Autowired
    private SimpMessagingTemplate messagingTemplate;

    @Test
    void restJson_instantEndsWithZ() {
        assertThat(jsonMapper.writeValueAsString(message)).contains(JSON);
    }

    @Test
    void stompPayload_instantEndsWithZ() {
        Message<?> frame = messagingTemplate.getMessageConverter().toMessage(message, null);

        assertThat(new String((byte[]) frame.getPayload(), StandardCharsets.UTF_8)).contains(JSON);
    }

    @Test
    void restJson_localDateStaysDateOnly() {
        ProjectDetailResponse detail = ProjectDetailResponse.builder().dueDate(LocalDate.of(2026, 12, 31)).build();

        assertThat(jsonMapper.writeValueAsString(detail)).contains("\"dueDate\":\"2026-12-31\"");
    }
}
