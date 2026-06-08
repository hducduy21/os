package com.fis.OS.dto.response;

import com.fis.OS.entity.enums.ProjectStage;
import com.fis.OS.entity.enums.ProjectStatus;
import com.fis.OS.entity.enums.ProjectType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Lightweight project summary used in list views.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectSummaryResponse {

    private Long id;
    private String code;
    private String name;
    private ProjectType type;
    private ProjectStage stage;
    private ProjectStatus status;

    /** Overall progress percentage derived from the current stage. */
    private int progress;

    /** Customer's stated budget. */
    private BigDecimal budget;

    /** Admin-quoted price; null until admin reviews and sets it. */
    private BigDecimal price;
    private BigDecimal paid;
    private LocalDate dueDate;
    private LocalDateTime createdAt;

    /** Full name of the assigned lead, or null if unassigned. */
    private String leadName;

    /** Full name of the project's customer. */
    private String customerName;
}
