package com.orivo.OS.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Response payload for a project reference attachment.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectReferenceResponse {

    private java.util.UUID id;
    private String name;
    private String kind;
    private String fileSize;
    private String url;
    private String content;
}
