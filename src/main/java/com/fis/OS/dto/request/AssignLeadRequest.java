package com.fis.OS.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request payload for assigning or changing the project lead on a project.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class AssignLeadRequest {

    /** ID of the user to assign as the project lead. */
    private java.util.UUID leadId;
}
