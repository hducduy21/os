package com.fis.OS.service;

import com.fis.OS.dto.response.ClientProjectResponse;
import com.fis.OS.dto.response.ClientSummaryResponse;
import com.fis.OS.entity.Project;
import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.ProjectStage;
import com.fis.OS.entity.enums.ProjectStatus;
import com.fis.OS.entity.enums.ProjectStep;
import com.fis.OS.entity.enums.Role;
import com.fis.OS.repository.ProjectRepository;
import com.fis.OS.repository.UserRepository;
import com.fis.OS.service.impl.AdminServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the client roster mapping of {@link AdminServiceImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class AdminServiceImplTest {

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private AdminServiceImpl adminService;

    @Test
    void getAllClients_mapsStageAndStepOfEachProject() {
        User customer = User.builder().id(UUID.randomUUID()).fullName("Customer Name").role(Role.CUSTOMER).build();
        List<Project> projects = List.of(
                project(ProjectStage.REQUIREMENTS, ProjectStep.REQUIREMENT_ANALYSIS),
                project(ProjectStage.CONFIRM, ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION),
                project(ProjectStage.BUILD, ProjectStep.CONFIRM_CONTRACT_SIGNED),
                project(ProjectStage.HANDOVER, null));
        when(userRepository.findByRole(Role.CUSTOMER)).thenReturn(List.of(customer));
        when(projectRepository.findByCustomerOrderByCreatedAtDesc(customer)).thenReturn(projects);

        ClientSummaryResponse client = adminService.getAllClients().get(0);

        assertThat(client.getProjects())
                .extracting(ClientProjectResponse::getId, ClientProjectResponse::getStage, ClientProjectResponse::getStep)
                .containsExactly(projects.stream()
                        .map(p -> tuple(p.getId(), p.getStage(), p.getStep()))
                        .toArray(org.assertj.core.groups.Tuple[]::new));
    }

    private Project project(ProjectStage stage, ProjectStep step) {
        return Project.builder()
                .id(UUID.randomUUID())
                .name("Test Project")
                .stage(stage)
                .step(step)
                .status(ProjectStatus.ACTIVE)
                .paid(BigDecimal.ZERO)
                .build();
    }
}
