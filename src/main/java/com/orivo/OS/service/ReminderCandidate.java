package com.orivo.OS.service;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * An invoice the reminder job looks at (US-54, SD-epic-5 §4.3): PENDING, with a due date, on an ACTIVE project.
 *
 * @param invoiceId the invoice id
 * @param dueAt     the due date as stored (UTC wall time)
 * @author Claude Code
 */
public record ReminderCandidate(UUID invoiceId, LocalDateTime dueAt) {
}
