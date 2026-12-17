package com.orivo.OS.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request payload for updating a customer's billing / company information.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class UpdateBillingRequest {

    private String companyName;
    private String taxId;
    private String addressLine1;
    private String city;
}
