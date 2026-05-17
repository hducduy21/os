package com.fis.OS.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request payload for initiating payment of an invoice.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class PayInvoiceRequest {

    /** Payment method description, e.g. "bank_transfer", "credit_card". */
    private String paymentMethod;
}
