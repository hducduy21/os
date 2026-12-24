package com.orivo.OS.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Body of the admin project status actions with a reason (US-124: pause, resume). Required and not blank (Bean
 * Validation); the length (<= 1000 code points after trimming) is checked by the service, so surrounding whitespace
 * never counts.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ProjectStatusReasonRequest {

    /** Why the status changes; shown to the customer, never logged or put in the activity text. */
    @NotBlank(message = ValidationRules.REQUIRED)
    private String reason;
}
