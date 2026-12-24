package com.orivo.OS.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Body of {@code POST /api/admin/invoices/{id}/void} (US-140). The length (<= 1000 code points after trimming) is
 * checked by the service, so surrounding whitespace never counts.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class VoidInvoiceRequest {

    /** Why the invoice is voided; shown to the customer, never logged or put in the activity text. */
    @NotBlank(message = ValidationRules.REQUIRED)
    private String reason;
}
