package com.orivo.OS.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Body of {@code POST /api/admin/invoices/{id}/transfer-rejection} (US-133). Required and not blank (Bean Validation);
 * the length (<= 1000 code points after trimming) is checked by the service, so surrounding whitespace never counts.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class TransferRejectionRequest {

    /** Why the transfer counts as not received; shown to the customer, never logged or put in the activity text. */
    @NotBlank(message = ValidationRules.REQUIRED)
    private String reason;
}
