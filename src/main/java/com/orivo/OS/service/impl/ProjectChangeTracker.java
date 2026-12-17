package com.orivo.OS.service.impl;

import com.orivo.OS.entity.ActivityFieldChange;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectEntityInfo;
import com.orivo.OS.entity.ProjectLinks;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Captures the fields editable through the admin project update ({@code PATCH /api/admin/projects/{id}})
 * as strings so two snapshots can be compared and turned into {@link ActivityFieldChange}s.
 * Take a snapshot before mutating the project and compare it with a snapshot taken afterwards.
 *
 * @author Claude Code
 */
public final class ProjectChangeTracker {

    private ProjectChangeTracker() {
    }

    /**
     * Returns the tracked fields of the project in a stable order, as display strings.
     *
     * @param project the project to capture
     * @return field name to value (value may be null)
     */
    public static Map<String, String> snapshot(Project project) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("name", project.getName());
        values.put("type", str(project.getType()));
        values.put("description", project.getDescription());
        values.put("features", project.getFeatures() == null || project.getFeatures().isEmpty()
                ? null : String.join(", ", project.getFeatures()));
        values.put("currentWebsiteUrl", project.getCurrentWebsiteUrl());
        putEntity(values, project.getEntity());
        values.put("timeline", str(project.getTimeline()));
        values.put("budget", str(project.getBudget()));
        values.put("budgetCurrency", str(project.getBudgetCurrency()));
        values.put("styleDescription", project.getStyleDescription());
        values.put("styleReferenceUrl", project.getStyleReferenceUrl());
        values.put("expectedUsers", project.getExpectedUsers());
        values.put("contractType", str(project.getContractType()));
        values.put("nda", str(project.getNda()));
        putLinks(values, project.getLinks());
        values.put("status", str(project.getStatus()));
        values.put("dueDate", str(project.getDueDate()));
        return values;
    }

    /**
     * Returns the fields whose value differs between two snapshots, in snapshot order.
     *
     * @param before snapshot taken before the change
     * @param after  snapshot taken after the change
     * @return the changed fields; empty when nothing changed
     */
    public static List<ActivityFieldChange> diff(Map<String, String> before, Map<String, String> after) {
        List<ActivityFieldChange> changes = new ArrayList<>();
        after.forEach((field, newValue) -> {
            String oldValue = before.get(field);
            if (!Objects.equals(oldValue, newValue)) {
                changes.add(new ActivityFieldChange(field, oldValue, newValue));
            }
        });
        return changes;
    }

    /**
     * Shorthand for {@code diff(before, snapshot(project))}.
     *
     * @param before  snapshot taken before the change
     * @param project the project after the change
     * @return the changed fields; empty when nothing changed
     */
    public static List<ActivityFieldChange> changesSince(Map<String, String> before, Project project) {
        return diff(before, snapshot(project));
    }

    private static void putEntity(Map<String, String> values, ProjectEntityInfo entity) {
        ProjectEntityInfo e = entity != null ? entity : new ProjectEntityInfo();
        values.put("entity.type", str(e.getType()));
        values.put("entity.name", e.getName());
        values.put("entity.phone", e.getPhone());
        values.put("entity.email", e.getEmail());
        values.put("entity.address", e.getAddress());
        values.put("entity.taxId", e.getTaxId());
        values.put("entity.timezone", e.getTimezone());
        values.put("entity.userPosition", e.getUserPosition());
    }

    private static void putLinks(Map<String, String> values, ProjectLinks links) {
        ProjectLinks l = links != null ? links : new ProjectLinks();
        values.put("links.designLink", l.getDesignLink());
        values.put("links.documentsLink", l.getDocumentsLink());
        values.put("links.repoLink", l.getRepoLink());
        values.put("links.meetingLink", l.getMeetingLink());
        values.put("links.boardLink", l.getBoardLink());
    }

    /** Formats a value for display; numbers drop trailing zeros so 100.00 and 100 compare equal. */
    private static String str(Object value) {
        if (value == null) return null;
        if (value instanceof BigDecimal number) return number.stripTrailingZeros().toPlainString();
        return value.toString();
    }
}
