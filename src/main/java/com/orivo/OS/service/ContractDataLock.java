package com.orivo.OS.service;

import com.orivo.OS.dto.request.UpdateProjectRequest;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectEntityInfo;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Contract data lock of the admin project update (US-40, SD-epic-3 §3). Once
 * {@link Project#isContractDataLocked()} is true, a request that would change any contract field (entity incl.
 * {@code entityUserPosition}, name, type, description, currentWebsiteUrl, styleDescription, expectedUsers, nda,
 * features, featureSpecs, nonFunctional) is rejected as a whole. A field sent with the stored value is not a change.
 * Clearing a field (blank text, {@code entityType: ""}, BUG-021) is a change unless the stored value is already
 * empty. Price and development days are not part of the admin PATCH; {@code PATCH .../price} keeps its own guard.
 * Non-contract fields (links, status, dueDate, timeline, budget, styleReferenceUrl, ...) are not checked;
 * contractType has its own rule ({@link ContractModelRules#requireChangeable}).
 *
 * @author Claude Code
 */
public final class ContractDataLock {

    private ContractDataLock() {
    }

    /**
     * Throws when the project's contract data is locked and the request changes a contract field.
     * Values must be compared in the form they would be stored, so the caller passes the normalised ones.
     *
     * @param project      the stored project
     * @param request      the admin update request
     * @param userPosition normalised {@code entityUserPosition} (null when absent or blank)
     * @param features     normalised features list, or null when not sent
     * @param specs        normalised feature specs / non-functional lists (null list = not sent)
     * @throws AppException {@code CONTRACT_DATA_LOCKED} when a locked field would change
     */
    public static void requireUnchanged(Project project, UpdateProjectRequest request, String userPosition,
                                        List<String> features, ProjectSpecs.Normalized specs) {
        if (!project.isContractDataLocked()) {
            return;
        }
        List<String> changed = changedFields(project, request, userPosition, features, specs);
        if (!changed.isEmpty()) {
            throw new AppException(ErrorCode.CONTRACT_DATA_LOCKED);
        }
    }

    /**
     * Lists the contract fields the request would change (independent of the lock state).
     *
     * @param project      the stored project
     * @param request      the admin update request
     * @param userPosition normalised {@code entityUserPosition} (null when absent or blank)
     * @param features     normalised features list, or null when not sent
     * @param specs        normalised feature specs / non-functional lists (null list = not sent)
     * @return request field names whose value differs from the stored one; empty when none
     */
    public static List<String> changedFields(Project project, UpdateProjectRequest request, String userPosition,
                                             List<String> features, ProjectSpecs.Normalized specs) {
        List<String> changed = new ArrayList<>();
        ProjectEntityInfo entity = project.getEntity() != null ? project.getEntity() : new ProjectEntityInfo();
        if (request.isEntityTypeCleared() ? entity.getType() != null
                : request.getEntityType() != null && request.getEntityType() != entity.getType()) {
            changed.add("entityType");
        }
        // optional texts: null = not sent; blank = clear; a blank stored value counts as empty (BUG-021)
        text(changed, "entityName", request.getEntityName(), entity.getName());
        text(changed, "entityPhone", request.getEntityPhone(), entity.getPhone());
        text(changed, "entityEmail", request.getEntityEmail(), entity.getEmail());
        text(changed, "entityAddress", request.getEntityAddress(), entity.getAddress());
        text(changed, "entityTaxId", request.getEntityTaxId(), entity.getTaxId());
        text(changed, "entityTimezone", request.getEntityTimezone(), entity.getTimezone());
        // null = not sent; blank was normalised to null and means "clear"
        if (request.getEntityUserPosition() != null && !Objects.equals(userPosition, entity.getUserPosition())) {
            changed.add("entityUserPosition");
        }
        check(changed, "name", request.getName(), project.getName());
        check(changed, "type", request.getType(), project.getType());
        text(changed, "description", request.getDescription(), project.getDescription());
        text(changed, "currentWebsiteUrl", request.getCurrentWebsiteUrl(), project.getCurrentWebsiteUrl());
        text(changed, "styleDescription", request.getStyleDescription(), project.getStyleDescription());
        text(changed, "expectedUsers", request.getExpectedUsers(), project.getExpectedUsers());
        check(changed, "nda", request.getNda(), project.getNda());
        check(changed, "features", features, orEmpty(project.getFeatures()));
        if (specs != null) {
            check(changed, "featureSpecs", specs.featureSpecs(), orEmpty(project.getFeatureSpecs()));
            check(changed, "nonFunctional", specs.nonFunctional(), orEmpty(project.getNonFunctional()));
        }
        return changed;
    }

    /** Adds {@code field} when an optional text was sent and its stored form differs ({@link ClearableText}). */
    private static void text(List<String> changed, String field, String sent, String stored) {
        if (ClearableText.changes(sent, stored)) {
            changed.add(field);
        }
    }

    /** Adds {@code field} when a value was sent (non-null) and differs from the stored one. */
    private static void check(List<String> changed, String field, Object sent, Object stored) {
        if (sent != null && !Objects.equals(sent, stored)) {
            changed.add(field);
        }
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list != null ? list : List.of();
    }
}
