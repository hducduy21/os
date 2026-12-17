package com.orivo.OS.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.orivo.OS.dto.response.ProgressError;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Pure, strict validator of a progress document, schema v1 (US-62, SD-epic-6 §5.1). Collects every error (at most
 * {@value #MAX_ERRORS}) with its JSON path, e.g. {@code sprint.tasks[3].status}; messages never echo values.
 * Unknown properties are rejected. String rules apply to the trimmed value. {@code crCode} (US-66) must be the code
 * ({@code CR-NN}) of a Change Request of the project when the caller passes the project's codes
 * ({@link #validate(JsonNode, Set)}). No I/O, no Spring dependencies at runtime.
 *
 * @author Claude Code
 */
@Component
public class ProgressDocumentValidator {

    /** Maximum number of errors reported. */
    public static final int MAX_ERRORS = 100;
    /** Maximum number of tasks (sprint + backlog). */
    public static final int MAX_TASKS = 500;
    /** Maximum number of epics. */
    public static final int MAX_EPICS = 50;
    /** The only supported schema version. */
    public static final int SCHEMA_VERSION = 1;

    static final Set<String> ROOT_KEYS = Set.of("schemaVersion", "sprint", "backlog", "epics");
    static final Set<String> SPRINT_KEYS = Set.of("name", "goal", "startDate", "endDate", "tasks");
    static final Set<String> TASK_KEYS = Set.of("id", "title", "status", "description", "epicId", "priority",
            "points", "assignee", "blockedReason", "crCode");
    static final Set<String> EPIC_KEYS = Set.of("id", "title", "summary", "content", "status");
    static final Set<String> TASK_STATUSES = Set.of("TODO", "IN_PROGRESS", "BLOCKED", "DONE");
    static final Set<String> EPIC_STATUSES = Set.of("TODO", "IN_PROGRESS", "DONE");
    static final Set<String> PRIORITIES = Set.of("HIGH", "MEDIUM", "LOW");

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd")
            .withResolverStyle(ResolverStyle.STRICT);

    /**
     * Validates a parsed progress document.
     *
     * @param root the parsed JSON root (may be null)
     * @return the errors in document order (empty when valid), at most {@value #MAX_ERRORS}
     */
    public List<ProgressError> validate(JsonNode root) {
        return validate(root, null);
    }

    /**
     * Validates a parsed progress document, including the task {@code crCode} references (US-66): every non-blank
     * {@code crCode} must be one of {@code projectCrCodes} (codes of the project's CRs, any status), else an error
     * on the task path ({@code sprint.tasks[2].crCode}).
     *
     * @param root           the parsed JSON root (may be null)
     * @param projectCrCodes the codes of the project's Change Requests; null skips the check
     * @return the errors in document order (empty when valid), at most {@value #MAX_ERRORS}
     */
    public List<ProgressError> validate(JsonNode root, Set<String> projectCrCodes) {
        Context ctx = new Context();
        if (root == null || !root.isObject()) {
            ctx.add("$", "The document must be a JSON object");
            return ctx.errors;
        }
        checkKeys(ctx, root, "", ROOT_KEYS);
        JsonNode version = root.get("schemaVersion");
        if (isAbsent(version)) {
            ctx.add("schemaVersion", "is required");
        } else if (!version.isIntegralNumber() || !version.canConvertToInt() || version.intValue() != SCHEMA_VERSION) {
            ctx.add("schemaVersion", "must be " + SCHEMA_VERSION);
        }
        validateSprint(ctx, root.get("sprint"));
        validateTasks(ctx, root.get("backlog"), "backlog");
        validateEpics(ctx, root.get("epics"));
        if (ctx.taskCount > MAX_TASKS) {
            ctx.add("$", "at most " + MAX_TASKS + " tasks are allowed (sprint and backlog together)");
        }
        for (String[] ref : ctx.epicsInvalid ? List.<String[]>of() : ctx.epicRefs) {
            if (!ctx.epicIds.contains(ref[1])) {
                ctx.add(ref[0], "must be the id of an epic in this document");
            }
        }
        if (projectCrCodes != null) {
            for (String[] ref : ctx.crRefs) {
                if (!projectCrCodes.contains(ref[1])) {
                    ctx.add(ref[0], "must be the code of a change request of this project");
                }
            }
        }
        return ctx.errors;
    }

    private void validateSprint(Context ctx, JsonNode sprint) {
        if (isAbsent(sprint)) {
            return;
        }
        if (!sprint.isObject()) {
            ctx.add("sprint", "must be an object or null");
            return;
        }
        checkKeys(ctx, sprint, "sprint", SPRINT_KEYS);
        requiredString(ctx, sprint, "sprint", "name", 255);
        optionalString(ctx, sprint, "sprint", "goal", 5000);
        LocalDate start = optionalDate(ctx, sprint, "sprint", "startDate");
        LocalDate end = optionalDate(ctx, sprint, "sprint", "endDate");
        if (start != null && end != null && end.isBefore(start)) {
            ctx.add("sprint.endDate", "must not be before sprint.startDate");
        }
        validateTasks(ctx, sprint.get("tasks"), "sprint.tasks");
    }

    private void validateTasks(Context ctx, JsonNode tasks, String path) {
        if (isAbsent(tasks)) {
            return;
        }
        if (!tasks.isArray()) {
            ctx.add(path, "must be an array");
            return;
        }
        for (int i = 0; i < tasks.size(); i++) {
            ctx.taskCount++;
            validateTask(ctx, tasks.get(i), path + "[" + i + "]");
        }
    }

    private void validateTask(Context ctx, JsonNode task, String path) {
        if (task == null || !task.isObject()) {
            ctx.add(path, "must be an object");
            return;
        }
        checkKeys(ctx, task, path, TASK_KEYS);
        String id = requiredString(ctx, task, path, "id", 64);
        if (id != null && !ctx.taskIds.add(id)) {
            ctx.add(path + ".id", "must be unique across sprint and backlog tasks");
        }
        requiredString(ctx, task, path, "title", 255);
        requiredEnum(ctx, task, path, "status", TASK_STATUSES);
        optionalString(ctx, task, path, "description", 5000);
        String epicId = optionalString(ctx, task, path, "epicId", 64);
        if (epicId != null) {
            ctx.epicRefs.add(new String[]{path + ".epicId", epicId});
        }
        optionalEnum(ctx, task, path, "priority", PRIORITIES);
        JsonNode points = task.get("points");
        if (!isAbsent(points) && (!points.isIntegralNumber() || !points.canConvertToInt()
                || points.intValue() < 0 || points.intValue() > 100)) {
            ctx.add(path + ".points", "must be an integer between 0 and 100");
        }
        optionalString(ctx, task, path, "assignee", 255);
        optionalString(ctx, task, path, "blockedReason", 1000);
        String crCode = optionalString(ctx, task, path, "crCode", 64);
        if (crCode != null) {
            ctx.crRefs.add(new String[]{path + ".crCode", crCode});
        }
    }

    private void validateEpics(Context ctx, JsonNode epics) {
        if (isAbsent(epics)) {
            return;
        }
        if (!epics.isArray()) {
            ctx.add("epics", "must be an array");
            ctx.epicsInvalid = true;
            return;
        }
        if (epics.size() > MAX_EPICS) {
            ctx.add("epics", "at most " + MAX_EPICS + " epics are allowed");
        }
        for (int i = 0; i < epics.size(); i++) {
            String path = "epics[" + i + "]";
            JsonNode epic = epics.get(i);
            if (epic == null || !epic.isObject()) {
                ctx.add(path, "must be an object");
                continue;
            }
            checkKeys(ctx, epic, path, EPIC_KEYS);
            String id = requiredString(ctx, epic, path, "id", 64);
            if (id != null && !ctx.epicIds.add(id)) {
                ctx.add(path + ".id", "must be unique");
            }
            requiredString(ctx, epic, path, "title", 255);
            optionalString(ctx, epic, path, "summary", 5000);
            optionalString(ctx, epic, path, "content", 50000);
            optionalEnum(ctx, epic, path, "status", EPIC_STATUSES);
        }
    }

    // ── field helpers ─────────────────────────────────────────────────────────

    private static void checkKeys(Context ctx, JsonNode node, String path, Set<String> allowed) {
        Iterator<String> names = node.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            if (!allowed.contains(name)) {
                ctx.add(join(path, name), "unknown property");
            }
        }
    }

    /** Returns the trimmed value when valid, else null (error recorded). */
    private static String requiredString(Context ctx, JsonNode obj, String path, String key, int max) {
        JsonNode node = obj.get(key);
        String p = join(path, key);
        if (isAbsent(node)) {
            ctx.add(p, "is required");
            return null;
        }
        if (!node.isTextual()) {
            ctx.add(p, "must be a string");
            return null;
        }
        // checked on the raw text: any NUL is rejected, also one that trimming would drop
        if (containsNul(ctx, p, node.textValue())) {
            return null;
        }
        String value = node.textValue().trim();
        if (value.isEmpty()) {
            ctx.add(p, "must not be blank");
            return null;
        }
        if (length(value) > max) {
            ctx.add(p, "must be at most " + max + " characters");
            return null;
        }
        return value;
    }

    /** Returns the trimmed, non-blank value when valid, else null. */
    private static String optionalString(Context ctx, JsonNode obj, String path, String key, int max) {
        JsonNode node = obj.get(key);
        if (isAbsent(node)) {
            return null;
        }
        String p = join(path, key);
        if (!node.isTextual()) {
            ctx.add(p, "must be a string");
            return null;
        }
        // checked on the raw text: any NUL is rejected, also one that trimming would drop
        if (containsNul(ctx, p, node.textValue())) {
            return null;
        }
        String value = node.textValue().trim();
        if (length(value) > max) {
            ctx.add(p, "must be at most " + max + " characters");
            return null;
        }
        return value.isEmpty() ? null : value;
    }

    private static void requiredEnum(Context ctx, JsonNode obj, String path, String key, Set<String> allowed) {
        JsonNode node = obj.get(key);
        if (isAbsent(node)) {
            ctx.add(join(path, key), "is required");
            return;
        }
        optionalEnum(ctx, obj, path, key, allowed);
    }

    private static void optionalEnum(Context ctx, JsonNode obj, String path, String key, Set<String> allowed) {
        JsonNode node = obj.get(key);
        if (isAbsent(node)) {
            return;
        }
        if (!node.isTextual() || !allowed.contains(node.textValue().trim())) {
            ctx.add(join(path, key), "must be one of " + String.join(", ", sorted(allowed)));
        }
    }

    private static LocalDate optionalDate(Context ctx, JsonNode obj, String path, String key) {
        JsonNode node = obj.get(key);
        if (isAbsent(node)) {
            return null;
        }
        if (node.isTextual()) {
            String value = node.textValue().trim();
            if (value.isEmpty()) {
                return null;
            }
            try {
                return LocalDate.parse(value, DATE);
            } catch (DateTimeParseException e) {
                // reported below
            }
        }
        ctx.add(join(path, key), "must be a date in the format YYYY-MM-DD");
        return null;
    }

    /**
     * Records an error when the value holds a NUL character (U+0000): Postgres JSONB rejects it, so it
     * would otherwise fail at save time with a 500 instead of a 400 {@code INVALID_PROGRESS_DATA}.
     */
    private static boolean containsNul(Context ctx, String path, String value) {
        if (value.indexOf('\0') >= 0) {
            ctx.add(path, "must not contain the NUL character (\\u0000)");
            return true;
        }
        return false;
    }

    static boolean isAbsent(JsonNode node) {
        return node == null || node.isNull() || node.isMissingNode();
    }

    private static int length(String value) {
        return value.codePointCount(0, value.length());
    }

    private static String join(String path, String key) {
        return path.isEmpty() ? key : path + "." + key;
    }

    private static List<String> sorted(Set<String> values) {
        List<String> list = new ArrayList<>(values);
        list.sort(null);
        return list;
    }

    /** Mutable state of one validation run. */
    private static final class Context {
        private final List<ProgressError> errors = new ArrayList<>();
        private final Set<String> taskIds = new HashSet<>();
        private final Set<String> epicIds = new HashSet<>();
        private final List<String[]> epicRefs = new ArrayList<>();
        /** {@code [path, crCode]} of every task with a non-blank crCode (US-66). */
        private final List<String[]> crRefs = new ArrayList<>();
        private int taskCount;
        /** epics is not an array: epicId references are not checked (no noise). */
        private boolean epicsInvalid;

        void add(String path, String message) {
            if (errors.size() < MAX_ERRORS) {
                errors.add(new ProgressError(path, message));
            }
        }
    }
}
