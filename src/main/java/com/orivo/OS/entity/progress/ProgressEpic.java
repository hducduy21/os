package com.orivo.OS.entity.progress;

/**
 * Epic of a progress document (SD-epic-6 §5.1). {@code content} is Markdown, stored as is and rendered by the FE
 * without raw HTML.
 *
 * @param id      epic id (required, <= 64, unique)
 * @param title   title (required, <= 255)
 * @param summary summary (<= 5000) or null
 * @param content Markdown content (<= 50000) or null
 * @param status  {@code TODO | IN_PROGRESS | DONE} or null
 * @author Claude Code
 */
public record ProgressEpic(String id, String title, String summary, String content, String status) {
}
