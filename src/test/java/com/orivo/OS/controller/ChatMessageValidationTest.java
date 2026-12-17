package com.orivo.OS.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orivo.OS.dto.response.ChatMessageResponse;
import com.orivo.OS.exception.GlobalExceptionHandler;
import com.orivo.OS.service.ChatService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Bean Validation tests (US-10, BE-2) for {@code POST /api/chat/channels/{id}/messages}, run through
 * {@link ChatController} with the real validator and {@link GlobalExceptionHandler} in a standalone MockMvc
 * (no Spring context, no DB).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ChatMessageValidationTest {

    private static final UUID CHANNEL_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final String EMAIL = "user@example.com";

    @Mock
    private ChatService chatService;

    private MockMvc mvc;
    private final ObjectMapper om = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new ChatController(chatService))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    private MockHttpServletRequestBuilder send(Object content) throws Exception {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("content", content);
        return post("/api/chat/channels/{id}/messages", CHANNEL_ID)
                .principal(() -> EMAIL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsBytes(body));
    }

    private JsonNode expect400(MockHttpServletRequestBuilder req) throws Exception {
        MvcResult r = mvc.perform(req).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR")).andReturn();
        return om.readTree(r.getResponse().getContentAsString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", "\t\n  "})
    void blankOrWhitespaceContent_returns400WithFieldError(String content) throws Exception {
        JsonNode body = expect400(send(content));

        assertThat(body.at("/data/fieldErrors/content").asText()).isEqualTo("is required");
        verifyNoInteractions(chatService);
    }

    @Test
    void nullContent_returns400() throws Exception {
        JsonNode body = expect400(send(null));

        assertThat(body.at("/data/fieldErrors/content").asText()).isEqualTo("is required");
        verifyNoInteractions(chatService);
    }

    @Test
    void missingContentProperty_returns400() throws Exception {
        MockHttpServletRequestBuilder req = post("/api/chat/channels/{id}/messages", CHANNEL_ID)
                .principal(() -> EMAIL).contentType(MediaType.APPLICATION_JSON).content("{}");

        JsonNode body = expect400(req);

        assertThat(body.at("/data/fieldErrors/content").asText()).isEqualTo("is required");
        verifyNoInteractions(chatService);
    }

    @Test
    void content5001Chars_returns400_andDoesNotEchoContent() throws Exception {
        String content = "ab".repeat(2500) + "Z";
        assertThat(content).hasSize(5001);

        MvcResult r = mvc.perform(send(content)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.data.fieldErrors.content").value("must be at most 5000 characters"))
                .andReturn();

        assertThat(r.getResponse().getContentAsString()).doesNotContain(content).doesNotContain("abab");
        verifyNoInteractions(chatService);
    }

    @Test
    void content5000Chars_isAccepted() throws Exception {
        String content = "x".repeat(5000);
        when(chatService.sendMessage(any(), any(), any())).thenReturn(ChatMessageResponse.builder().build());

        mvc.perform(send(content)).andExpect(status().isOk());

        verify(chatService).sendMessage(CHANNEL_ID, content, EMAIL);
    }

    @Test
    void validMessage_isPassedUnchanged() throws Exception {
        String content = "  Hello, team!  ";
        ChatMessageResponse response = ChatMessageResponse.builder().content(content).build();
        when(chatService.sendMessage(eq(CHANNEL_ID), any(), eq(EMAIL))).thenReturn(response);

        mvc.perform(send(content)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").value(content));

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(chatService).sendMessage(eq(CHANNEL_ID), captor.capture(), eq(EMAIL));
        assertThat(captor.getValue()).isEqualTo(content);
    }
}
