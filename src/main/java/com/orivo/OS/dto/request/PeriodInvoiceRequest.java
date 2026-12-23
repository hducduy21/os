package com.orivo.OS.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Body of {@code POST /api/admin/projects/{id}/period-invoices} (US-140). Rules are applied by
 * {@link com.orivo.OS.service.PeriodInvoiceInput}. No amount or rate: the server computes both.
 *
 * @author Claude Code
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PeriodInvoiceRequest {

    /** Client id of the opened form, reused on every retry: one id creates at most one invoice. */
    private UUID requestId;

    /** First day of the period, {@code YYYY-MM-DD}; a string so a wrong value is a field error. */
    private String periodStart;

    /** Last day of the period, inclusive, {@code YYYY-MM-DD}. */
    private String periodEnd;

    /** Delivered points, 1..10000; a decimal so that {@code 5.5} is refused instead of truncated. */
    private BigDecimal storyPoints;

    /** Optional, <= 1000 code points after trimming; shown to the customer, never logged. */
    private String note;

    /** True when the admin accepted the overlap with other period invoices; absent = false. */
    private Boolean acceptOverlap;
}
