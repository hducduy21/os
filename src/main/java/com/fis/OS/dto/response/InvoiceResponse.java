package com.fis.OS.dto.response;

import com.fis.OS.entity.enums.BudgetCurrency;
import com.fis.OS.entity.enums.InvoiceKind;
import com.fis.OS.entity.enums.InvoiceStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Response payload for a single invoice.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InvoiceResponse {

    private java.util.UUID id;
    private String invoiceNumber;
    private String projectName;
    private String projectCode;

    /** Full name of the project's customer. */
    private String customerName;
    private InvoiceKind kind;
    private BigDecimal amount;

    /** Currency of the amount = the project currency (US-32); a null stored value is returned as VND. */
    private BudgetCurrency currency;
    private InvoiceStatus status;
    private String paymentMethod;
    private LocalDateTime paidAt;
    private LocalDateTime dueAt;
    private LocalDateTime createdAt;
}
