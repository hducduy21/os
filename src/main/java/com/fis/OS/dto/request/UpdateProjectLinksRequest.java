package com.fis.OS.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request body for updating a project's design and documentation links.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class UpdateProjectLinksRequest {

    /** URL of the design workspace (e.g. Figma). Null means no change. */
    private String designLink;

    /** URL of the project documentation (e.g. Notion, Confluence). Null means no change. */
    private String documentsLink;

    /** URL of the source code repository (e.g. GitHub, GitLab). Null means no change. */
    private String repoLink;

    /** URL of the meeting workspace (e.g. Google Meet, Zoom). Null means no change. */
    private String meetingLink;
}
