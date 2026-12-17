package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.ChangeRequestStatus;
import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.enums.ProjectStep;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A Change Request as listed on a project (SD-epic-4-change-request §7, schema {@code ChangeRequestSummary}).
 * Built by {@code ChangeRequestMapper}; never carries storage keys or admin ids.
 *
 * @author Claude Code
 */
@Getter
@SuperBuilder
@NoArgsConstructor
public class ChangeRequestSummary {
    private UUID id;
    private UUID projectId;
    /** {@code CR-01}, {@code CR-02}, ... ({@code CR-100} after {@code CR-99}). */
    private String code;
    private String title;
    private ProjectStage stage;
    private ProjectStep step;
    private ChangeRequestStatus status;
    private BudgetCurrency currency;
    /** Null until the first price is sent. */
    private BigDecimal price;
    private BigDecimal deposit;
    private Instant createdAt;
}
