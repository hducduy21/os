package com.orivo.OS.service.impl;

import com.orivo.OS.entity.ChatChannel;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ChannelType;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.repository.ChatChannelMemberRepository;
import com.orivo.OS.repository.ChatChannelRepository;
import com.orivo.OS.repository.ChatMessageRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ChatServiceImpl#createProjectChannel} channel naming (BUG-057).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ChatServiceImplCreateProjectChannelTest {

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

    private ChatChannel createFor(String projectName) {
        Project project = Project.builder().name(projectName).customer(User.builder().role(Role.CUSTOMER).build())
                .build();
        when(channelRepository.save(any(ChatChannel.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findByRole(Role.ADMIN)).thenReturn(List.of());

        service.createProjectChannel(project);

        ArgumentCaptor<ChatChannel> cap = ArgumentCaptor.forClass(ChatChannel.class);
        verify(channelRepository).save(cap.capture());
        assertThat(cap.getValue().getType()).isEqualTo(ChannelType.PROJECT);
        assertThat(cap.getValue().getProject()).isSameAs(project);
        return cap.getValue();
    }

    @Test
    void createProjectChannel_255CharProjectName_savesNameWithin255() {
        ChatChannel channel = createFor("n".repeat(255));

        assertThat(channel.getName()).hasSize(255).startsWith("Project: n").endsWith("…");
    }

    @Test
    void createProjectChannel_shortName_keepsPrefixedName() {
        assertThat(createFor("Shop").getName()).isEqualTo("Project: Shop");
    }
}
