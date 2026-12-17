package com.orivo.OS.service;

import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.repository.ProjectRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link NotificationSubjectLoader}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class NotificationSubjectLoaderTest {

    private final UUID projectId = UUID.randomUUID();
    @Mock
    private ProjectRepository projectRepository;
    @InjectMocks
    private NotificationSubjectLoader loader;

    @Test
    void load_snapshotsProjectAndOwner() {
        User customer = User.builder().email("c@example.com").fullName("An").build();
        customer.setId(UUID.randomUUID());
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(Project.builder().id(projectId)
                .name("Shop").code("ORV-2026-0001").customer(customer).budgetCurrency(BudgetCurrency.USD).build()));

        NotificationSubject subject = loader.load(event(projectId));

        assertThat(subject.projectId()).isEqualTo(projectId);
        assertThat(subject.projectCode()).isEqualTo("ORV-2026-0001");
        assertThat(subject.projectName()).isEqualTo("Shop");
        assertThat(subject.currency()).isEqualTo(BudgetCurrency.USD);
        assertThat(subject.owner().userId()).isEqualTo(customer.getId());
        assertThat(subject.customerName()).isEqualTo("An");
    }

    @Test
    void load_projectWithoutCustomer_hasNoOwner() {
        when(projectRepository.findById(projectId))
                .thenReturn(Optional.of(Project.builder().id(projectId).name("Shop").build()));

        NotificationSubject subject = loader.load(event(projectId));

        assertThat(subject.owner()).isNull();
        assertThat(subject.customerName()).isNull();
    }

    @Test
    void load_noProjectIdOrMissingProject_isEmpty() {
        assertThat(loader.load(event(null))).isSameAs(NotificationSubject.EMPTY);
        verifyNoInteractions(projectRepository);
        when(projectRepository.findById(projectId)).thenReturn(Optional.empty());
        assertThat(loader.load(event(projectId))).isSameAs(NotificationSubject.EMPTY);
    }

    private static NotificationEvent event(UUID projectId) {
        return new NotificationEvent(UUID.randomUUID(), null, projectId, null, null, "x", null, null);
    }
}
