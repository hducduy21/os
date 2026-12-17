package com.orivo.OS.service.impl;

import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Shared data of the Change Request action service tests.
 *
 * @author Claude Code
 */
final class ChangeRequestActionFixture {

    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-16T03:00:00Z"), ZoneOffset.UTC);
    static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 16, 3, 0);

    private ChangeRequestActionFixture() {
    }

    static User user() {
        User user = User.builder().build();
        user.setId(UUID.randomUUID());
        return user;
    }

    static ChangeRequest changeRequest(User owner, ProjectStep step) {
        Project project = Project.builder().id(UUID.randomUUID()).customer(owner).stage(ProjectStage.BUILD)
                .status(ProjectStatus.ACTIVE).build();
        return ChangeRequest.builder().id(UUID.randomUUID()).seq(1).project(project).stage(ProjectStage.CONFIRM)
                .step(step).currency(BudgetCurrency.VND).build();
    }

    static void assertError(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call).isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(expected);
    }
}
