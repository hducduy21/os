package com.orivo.OS.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.orivo.OS.entity.progress.ProgressDocument;
import com.orivo.OS.entity.progress.ProgressEpic;
import com.orivo.OS.entity.progress.ProgressSprint;
import com.orivo.OS.entity.progress.ProgressTask;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns a progress document that passed {@link ProgressDocumentValidator} into the stored
 * {@link ProgressDocument} (US-62, SD-epic-6 §5.1): strings trimmed, blank optional strings null, missing or null
 * arrays empty. Pure; the input must be valid.
 *
 * @author Claude Code
 */
@Component
public class ProgressDocumentNormalizer {

    /**
     * Normalizes a validated document.
     *
     * @param root the validated JSON root object
     * @return the normalized document
     */
    public ProgressDocument normalize(JsonNode root) {
        return new ProgressDocument(
                ProgressDocumentValidator.SCHEMA_VERSION,
                sprint(root.get("sprint")),
                tasks(root.get("backlog")),
                epics(root.get("epics")));
    }

    private static ProgressSprint sprint(JsonNode node) {
        if (ProgressDocumentValidator.isAbsent(node)) {
            return null;
        }
        return new ProgressSprint(text(node, "name"), text(node, "goal"), text(node, "startDate"),
                text(node, "endDate"), tasks(node.get("tasks")));
    }

    private static List<ProgressTask> tasks(JsonNode array) {
        List<ProgressTask> result = new ArrayList<>();
        if (ProgressDocumentValidator.isAbsent(array)) {
            return result;
        }
        for (JsonNode t : array) {
            JsonNode points = t.get("points");
            result.add(new ProgressTask(text(t, "id"), text(t, "title"), text(t, "status"), text(t, "description"),
                    text(t, "epicId"), text(t, "priority"),
                    ProgressDocumentValidator.isAbsent(points) ? null : points.intValue(),
                    text(t, "assignee"), text(t, "blockedReason"), text(t, "crCode")));
        }
        return result;
    }

    private static List<ProgressEpic> epics(JsonNode array) {
        List<ProgressEpic> result = new ArrayList<>();
        if (ProgressDocumentValidator.isAbsent(array)) {
            return result;
        }
        for (JsonNode e : array) {
            result.add(new ProgressEpic(text(e, "id"), text(e, "title"), text(e, "summary"), text(e, "content"),
                    text(e, "status")));
        }
        return result;
    }

    /** Trimmed text of a field; null when absent, null or blank. */
    private static String text(JsonNode obj, String key) {
        JsonNode node = obj.get(key);
        if (ProgressDocumentValidator.isAbsent(node) || !node.isTextual()) {
            return null;
        }
        String value = node.textValue().trim();
        return value.isEmpty() ? null : value;
    }
}
