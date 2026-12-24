package com.orivo.OS.service;

import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ProjectRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link ProjectRegistrar} (US-105).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ProjectRegistrarTest {

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ProjectCodeAllocator projectCodeAllocator;
    @Mock
    private ProjectActivityService projectActivityService;
    @Mock
    private ChatService chatService;
    @InjectMocks
    private ProjectRegistrar registrar;

    @Test
    void register_setsStartStateAndRecordsSideEffects() {
        User customer = User.builder().build();
        Project project = Project.builder().name("Shop").build();
        when(projectCodeAllocator.next()).thenReturn("ORV-2026-001");
        when(projectRepository.save(project)).thenReturn(project);

        Project saved = registrar.register(project, customer);

        assertThat(saved.getCustomer()).isSameAs(customer);
        assertThat(saved.getCode()).isEqualTo("ORV-2026-001");
        assertThat(saved.getStatus()).isEqualTo(ProjectStatus.ACTIVE);
        assertThat(saved.getStep()).isEqualTo(ProjectStep.REQUIREMENT_ANALYSIS);
        assertThat(saved.getPaid()).isEqualByComparingTo(BigDecimal.ZERO);
        InOrder order = inOrder(projectRepository, projectActivityService, chatService);
        order.verify(projectRepository).save(project);
        order.verify(projectActivityService).record(project, customer, "Project created");
        order.verify(chatService).createProjectChannel(project);
    }

    @Test
    void register_countryNotConfirmed_rejectedAndNothingSaved() {
        User customer = User.builder().countryConfirmed(false).build();
        Project project = Project.builder().name("Shop").build();

        assertThatThrownBy(() -> registrar.register(project, customer))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.COUNTRY_NOT_CONFIRMED));
        verifyNoInteractions(projectRepository, projectCodeAllocator, projectActivityService, chatService);
    }

    @Test
    void register_requiresTheCallersTransaction() throws Exception {
        Transactional tx = ProjectRegistrar.class.getMethod("register", Project.class, User.class)
                .getAnnotation(Transactional.class);

        assertThat(tx.propagation()).isEqualTo(Propagation.MANDATORY);
    }

    @Test
    void register_copiesTheOwnersCountry_asASnapshot() {
        User customer = User.builder().country(CustomerCountry.GLOBAL).build();
        Project project = Project.builder().name("Shop").build();
        when(projectRepository.save(project)).thenReturn(project);

        Project saved = registrar.register(project, customer);
        customer.setCountry(CustomerCountry.VIETNAM);

        assertThat(saved.getCountry()).isEqualTo(CustomerCountry.GLOBAL);
    }
}
