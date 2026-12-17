package com.orivo.OS.entity;

import com.orivo.OS.dto.request.ValidationRules;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

/**
 * Collaboration links of a project, stored as a single JSON column on {@link Project}.
 * Also used as the {@code links} object in project request/response payloads.
 * Bean Validation (US-10): each link at most 2048 characters, checked on {@code PATCH /api/projects/{id}/links}
 * and on the {@code links} object of the admin project PATCH.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
@Builder
public class ProjectLinks implements Serializable {

    /** Link to the design workspace, e.g. a Figma file URL. */
    @Size(max = ValidationRules.URL_MAX, message = ValidationRules.MAX_2048)
    private String designLink;

    /** Link to the project documentation, e.g. a Notion or Confluence page URL. */
    @Size(max = ValidationRules.URL_MAX, message = ValidationRules.MAX_2048)
    private String documentsLink;

    /** Link to the source code repository, e.g. a GitHub or GitLab repo URL. */
    @Size(max = ValidationRules.URL_MAX, message = ValidationRules.MAX_2048)
    private String repoLink;

    /** Link to the meeting workspace, e.g. a Google Meet or Zoom room URL. */
    @Size(max = ValidationRules.URL_MAX, message = ValidationRules.MAX_2048)
    private String meetingLink;

    /** Link to the task board, e.g. a Jira or Trello board URL. */
    @Size(max = ValidationRules.URL_MAX, message = ValidationRules.MAX_2048)
    private String boardLink;

    /**
     * Returns a new instance with the non-null values of {@code changes} applied over this one.
     * Null values in {@code changes} leave the current value unchanged; a blank value ({@code ""} or
     * whitespace) clears it to null (BUG-021).
     *
     * @param changes the link values to apply; may be null
     * @return the merged links
     */
    public ProjectLinks merge(ProjectLinks changes) {
        if (changes == null) {
            return this;
        }
        return ProjectLinks.builder()
                .designLink(patch(changes.designLink, designLink))
                .documentsLink(patch(changes.documentsLink, documentsLink))
                .repoLink(patch(changes.repoLink, repoLink))
                .meetingLink(patch(changes.meetingLink, meetingLink))
                .boardLink(patch(changes.boardLink, boardLink))
                .build();
    }

    /** null keeps {@code current}, blank clears, anything else replaces. */
    private static String patch(String sent, String current) {
        if (sent == null) {
            return current;
        }
        return sent.isBlank() ? null : sent;
    }
}
