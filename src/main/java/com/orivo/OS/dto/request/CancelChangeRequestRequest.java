package com.orivo.OS.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Body of {@code POST /api/admin/change-requests/{crId}/cancel} (US-65). The reason is required and not blank
 * (Bean Validation, 400 {@code VALIDATION_ERROR}); its length (<= 1000 code points after trimming) is checked by
 * the service ({@code ChangeRequestLifecycleServiceImpl}) so surrounding whitespace never counts.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CancelChangeRequestRequest {

    /** Why Orivo cancels the CR; shown to the customer, never logged or put in activity/notification text. */
    @NotBlank(message = ValidationRules.REQUIRED)
    private String reason;
}
