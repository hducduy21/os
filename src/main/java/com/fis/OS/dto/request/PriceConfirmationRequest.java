package com.fis.OS.dto.request;

import com.fis.OS.entity.enums.PriceConfirmationStatus;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request payload for a customer confirming the admin's price estimate or asking for a re-estimate.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class PriceConfirmationRequest {

    /** CONFIRMED or RE_ESTIMATE. */
    private PriceConfirmationStatus status;
}
