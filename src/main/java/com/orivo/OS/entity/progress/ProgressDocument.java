package com.orivo.OS.entity.progress;

import java.util.List;

/**
 * Normalized project progress document, schema v1 (US-62, SD-epic-6 §5.1), stored as JSONB in
 * {@code project_progress.data}. Built only by {@code ProgressDocumentNormalizer} from a validated upload: arrays are
 * never null, strings are trimmed, blank optional strings are null.
 *
 * @param schemaVersion always 1
 * @param sprint        the current sprint, or null when there is none
 * @param backlog       backlog tasks (never null)
 * @param epics         epics (never null)
 * @author Claude Code
 */
public record ProgressDocument(Integer schemaVersion, ProgressSprint sprint, List<ProgressTask> backlog,
                               List<ProgressEpic> epics) {
}
