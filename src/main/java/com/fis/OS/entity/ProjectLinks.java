package com.fis.OS.entity;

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
    private String designLink;

    /** Link to the project documentation, e.g. a Notion or Confluence page URL. */
    private String documentsLink;

    /** Link to the source code repository, e.g. a GitHub or GitLab repo URL. */
    private String repoLink;

    /** Link to the meeting workspace, e.g. a Google Meet or Zoom room URL. */
    private String meetingLink;

    /** Link to the task board, e.g. a Jira or Trello board URL. */
    private String boardLink;

    /**
     * Returns a new instance with the non-null values of {@code changes} applied over this one.
     * Null values in {@code changes} leave the current value unchanged.
     *
     * @param changes the link values to apply; may be null
     * @return the merged links
     */
    public ProjectLinks merge(ProjectLinks changes) {
        if (changes == null) {
            return this;
        }
        return ProjectLinks.builder()
                .designLink(changes.designLink != null ? changes.designLink : designLink)
                .documentsLink(changes.documentsLink != null ? changes.documentsLink : documentsLink)
                .repoLink(changes.repoLink != null ? changes.repoLink : repoLink)
                .meetingLink(changes.meetingLink != null ? changes.meetingLink : meetingLink)
                .boardLink(changes.boardLink != null ? changes.boardLink : boardLink)
                .build();
    }
}
