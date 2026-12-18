package com.orivo.OS.entity.progress;

import java.util.List;

/**
 * Current sprint of a progress document (SD-epic-6 §5.1). Dates are kept as validated {@code YYYY-MM-DD} text.
 *
 * @param name      sprint name (required, <= 255)
 * @param goal      sprint goal (<= 5000) or null
 * @param startDate start date {@code YYYY-MM-DD} or null
 * @param endDate   end date {@code YYYY-MM-DD} or null (>= startDate when both are set)
 * @param tasks     sprint tasks (never null)
 * @author Claude Code
 */
public record ProgressSprint(String name, String goal, String startDate, String endDate, List<ProgressTask> tasks) {
}
