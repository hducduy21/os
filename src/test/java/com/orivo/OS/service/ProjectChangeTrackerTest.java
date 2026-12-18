package com.orivo.OS.service;

import com.orivo.OS.entity.ActivityFieldChange;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectEntityInfo;
import com.orivo.OS.entity.ProjectLinks;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.service.impl.ProjectChangeTracker;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ProjectChangeTracker}.
 *
 * @author Claude Code
 */
class ProjectChangeTrackerTest {

    @Test
    void changesSince_noChange_returnsEmpty() {
        Project project = buildProject();
        Map<String, String> before = ProjectChangeTracker.snapshot(project);

        assertThat(ProjectChangeTracker.changesSince(before, project)).isEmpty();
    }

    @Test
    void changesSince_scaleOnlyNumberChange_isNotAChange() {
        Project project = buildProject();
        Map<String, String> before = ProjectChangeTracker.snapshot(project);
        project.setBudget(new BigDecimal("1000.00"));

        assertThat(ProjectChangeTracker.changesSince(before, project)).isEmpty();
    }

    @Test
    void changesSince_nestedJsonFields_reportsDottedPaths() {
        Project project = buildProject();
        Map<String, String> before = ProjectChangeTracker.snapshot(project);
        project.setEntity(project.getEntity().merge(ProjectEntityInfo.builder().phone("+84999").build()));
        project.setLinks(ProjectLinks.builder().repoLink("https://github.com/x").build());

        assertThat(ProjectChangeTracker.changesSince(before, project)).containsExactly(
                new ActivityFieldChange("entity.phone", null, "+84999"),
                new ActivityFieldChange("links.repoLink", null, "https://github.com/x"));
    }

    @Test
    void changesSince_scalarFields_reportsOldAndNewValues() {
        Project project = buildProject();
        Map<String, String> before = ProjectChangeTracker.snapshot(project);
        project.setName("Renamed");
        project.setFeatures(new ArrayList<>(List.of("Blog", "Shop")));
        project.setStatus(ProjectStatus.CANCELLED);
        project.setDueDate(LocalDate.of(2026, 12, 31));

        assertThat(ProjectChangeTracker.changesSince(before, project)).containsExactly(
                new ActivityFieldChange("name", "Project", "Renamed"),
                new ActivityFieldChange("features", null, "Blog, Shop"),
                new ActivityFieldChange("status", "ACTIVE", "CANCELLED"),
                new ActivityFieldChange("dueDate", null, "2026-12-31"));
    }

    @Test
    void changesSince_fieldsOutsideAdminUpdate_areNotTracked() {
        Project project = buildProject();
        Map<String, String> before = ProjectChangeTracker.snapshot(project);
        project.setStep(ProjectStep.CONFIRM_PRICE_ESTIMATING);
        project.setPrice(new BigDecimal("500"));
        project.setPaid(new BigDecimal("500"));
        project.setLead(User.builder().fullName("Lead Person").build());

        assertThat(ProjectChangeTracker.changesSince(before, project)).isEmpty();
    }

    @Test
    void changesSince_userPosition_isReported() {
        Project project = buildProject();
        Map<String, String> before = ProjectChangeTracker.snapshot(project);
        project.setEntity(project.getEntity().merge(ProjectEntityInfo.builder().userPosition("Director").build()));

        assertThat(ProjectChangeTracker.changesSince(before, project))
                .containsExactly(new ActivityFieldChange("entity.userPosition", null, "Director"));
    }

    private Project buildProject() {
        return Project.builder()
                .name("Project")
                .entity(ProjectEntityInfo.builder().name("Company").build())
                .budget(new BigDecimal("1000"))
                .step(ProjectStep.REQUIREMENT_ANALYSIS)
                .status(ProjectStatus.ACTIVE)
                .paid(BigDecimal.ZERO)
                .features(new ArrayList<>())
                .build();
    }
}
