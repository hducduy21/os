package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.ChangeRequestStatus;
import com.orivo.OS.entity.enums.ProjectStep;

import java.util.UUID;

/**
 * Change Request referenced by a {@code crCode} of the progress document, with its live status and step
 * (US-66, SD-epic-6 §5.3).
 *
 * @param code   display code, e.g. {@code CR-01}
 * @param id     the CR id
 * @param title  the CR title
 * @param status the current CR status
 * @param step   the current CR step
 * @author Claude Code
 */
public record ProgressChangeRequestRef(String code, UUID id, String title, ChangeRequestStatus status,
                                       ProjectStep step) {
}
