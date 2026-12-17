package com.orivo.OS.service.impl;

import com.orivo.OS.dto.response.ChatMessageResponse;
import com.orivo.OS.entity.ChatChannel;
import com.orivo.OS.entity.ChatMessage;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.repository.ChatChannelMemberRepository;
import com.orivo.OS.repository.ChatChannelRepository;
import com.orivo.OS.repository.ChatMessageRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for content validation in {@link ChatServiceImpl#sendMessage} (US-10, BE-2). The STOMP
 * {@code @MessageMapping} path bypasses {@code @Valid}, so these cover it at service level.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ChatServiceImplSendMessageTest {

    private static final UUID CHANNEL_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final String EMAIL = "sender@example.com";

    @Mock
    private ChatChannelRepository channelRepository;
    @Mock
    private ChatChannelMemberRepository memberRepository;
    @Mock
    private ChatMessageRepository messageRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private SimpMessagingTemplate messagingTemplate;

    @InjectMocks
    private ChatServiceImpl service;

    private User sender;
    private ChatChannel channel;

    @BeforeEach
    void setUp() {
        sender = User.builder().id(UUID.randomUUID()).email(EMAIL).fullName("Sender").role(Role.CUSTOMER).build();
        channel = ChatChannel.builder().id(CHANNEL_ID).name("Support").build();
    }

    private void assertRejected(String content, String expectedMessage) {
        assertThatThrownBy(() -> service.sendMessage(CHANNEL_ID, content, EMAIL))
                .isInstanceOf(FieldValidationException.class)
                .satisfies(e -> {
                    FieldValidationException ex = (FieldValidationException) e;
                    assertThat(ex.getFieldErrors()).containsOnlyKeys("content");
                    assertThat(ex.getFieldErrors().get("content")).isEqualTo(expectedMessage);
                    if (content != null && content.length() > 10) {
                        assertThat(ex.getMessage()).doesNotContain(content);
                        assertThat(ex.getFieldErrors().toString()).doesNotContain(content);
                    }
                });
        verify(messageRepository, never()).save(any());
        verifyNoInteractions(messagingTemplate);
        verifyNoInteractions(userRepository, channelRepository, memberRepository);
    }

    @Test
    void sendMessage_nullContent_throwsRequired() {
        assertRejected(null, "is required");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "     ", "\t\n\r "})
    void sendMessage_blankContent_throwsRequired(String content) {
        assertRejected(content, "is required");
    }

    @Test
    void sendMessage_5001Chars_throwsMax5000_withoutEchoingContent() {
        assertRejected("q".repeat(5001), "must be at most 5000 characters");
    }

    @Test
    void sendMessage_5000Chars_isSavedAndBroadcast() {
        String content = "a".repeat(5000);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(sender));
        when(channelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(channel));
        when(memberRepository.existsByChannelAndUser(channel, sender)).thenReturn(true);
        when(memberRepository.findByChannel(channel)).thenReturn(List.of());
        when(messageRepository.save(any(ChatMessage.class))).thenAnswer(inv -> inv.getArgument(0));

        ChatMessageResponse response = service.sendMessage(CHANNEL_ID, content, EMAIL);

        ArgumentCaptor<ChatMessage> saved = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messageRepository).save(saved.capture());
        assertThat(saved.getValue().getContent()).isEqualTo(content);
        verify(messagingTemplate).convertAndSend(eq("/topic/channel/" + CHANNEL_ID), eq(response));
        assertThat(response.getContent()).hasSize(5000);
    }

    @Test
    void sendMessage_validContent_savedUnchangedAndBroadcast() {
        String content = "  Hello there  ";
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(sender));
        when(channelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(channel));
        when(memberRepository.existsByChannelAndUser(channel, sender)).thenReturn(true);
        when(memberRepository.findByChannel(channel)).thenReturn(List.of());
        when(messageRepository.save(any(ChatMessage.class))).thenAnswer(inv -> inv.getArgument(0));

        ChatMessageResponse response = service.sendMessage(CHANNEL_ID, content, EMAIL);

        assertThat(response.getContent()).isEqualTo(content);
        verify(messagingTemplate).convertAndSend(eq("/topic/channel/" + CHANNEL_ID), eq(response));
    }
}
