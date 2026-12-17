package com.orivo.OS.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Body of {@code POST /api/admin/change-requests/{crId}/reject} (US-25). The reason is required and not blank
 * (Bean Validation, 400 {@code VALIDATION_ERROR}); its length (<= 1000 code points after trimming) is checked by
 * the service ({@code ChangeRequestWorkflowServiceImpl}) so surrounding whitespace never counts.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class RejectChangeRequestRequest {

    /** Why the CR is rejected; shown to the customer, never logged or put in activity/notification text. */
    @NotBlank(message = ValidationRules.REQUIRED)
    private String reason;
}
