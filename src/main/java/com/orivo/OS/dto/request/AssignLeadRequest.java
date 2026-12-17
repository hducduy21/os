package com.orivo.OS.dto.request;

import jakarta.validation.constraints.NotNull;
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

    /** Required: ID of the user to assign as the project lead (null -> 400 {@code VALIDATION_ERROR}, US-10). */
    @NotNull(message = ValidationRules.REQUIRED)
    private java.util.UUID leadId;
}
