package com.orivo.OS.dto.response;

import com.orivo.OS.entity.progress.ProgressEpic;
import com.orivo.OS.entity.progress.ProgressSprint;
import com.orivo.OS.entity.progress.ProgressTask;

import java.time.Instant;
import java.util.List;

/**
 * Progress data of a project as shown in the Progress tab (US-62, SD-epic-6 §5.3). The uploader is not exposed.
 *
 * @param schemaVersion  schema version of the stored document (1)
 * @param uploadedAt     when the current data was uploaded (UTC)
 * @param sprint         current sprint or null
 * @param backlog        backlog tasks
 * @param epics          epics
 * @param changeRequests CRs referenced by a task {@code crCode} (US-66), with live status/step
 * @author Claude Code
 */
public record ProjectProgressResponse(Integer schemaVersion, Instant uploadedAt, ProgressSprint sprint,
                                      List<ProgressTask> backlog, List<ProgressEpic> epics,
                                      List<ProgressChangeRequestRef> changeRequests) {
}
