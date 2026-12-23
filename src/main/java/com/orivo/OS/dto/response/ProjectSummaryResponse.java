package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.enums.ProjectFlag;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Instant;

/**
 * Lightweight project summary used in list views.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectSummaryResponse {

    private java.util.UUID id;
    private String code;
    private String name;
    private ProjectType type;
    private ProjectStatus status;

    /** Lifecycle step, never null; the stage is its prefix (US-67). */
    private ProjectStep step;

    /** Overall progress percentage derived from the step's stage. */
    private int progress;

    /** Customer's stated budget. */
    private BigDecimal budget;

    /** Project currency (US-32) used by budget, price, paid and invoices; a null stored value is returned as VND. */
    private BudgetCurrency currency;

    /** Owner's country when the project was created (US-127). */
    private CustomerCountry country;

    /** Cooperation model (US-137); null on older projects = Fixed Price. */
    private ProjectContractType contractType;

    /** Admin-quoted price; null until admin reviews and sets it, and always on a continuous project. */
    private BigDecimal price;

    /** Rate per story point (US-137); null for Fixed Price and before the first rate. */
    private BigDecimal pointRate;

    /** Totals of the period invoices (US-141); null for Fixed Price. */
    private ProjectBillingResponse billing;
    private BigDecimal paid;

    /**
     * Share of {@code paid} from paid Change Request deposit invoices (US-30); the project's own paid amount is
     * {@code paid - crPaid}. Never null.
     */
    private BigDecimal crPaid;
    private LocalDate dueDate;
    private Instant createdAt;

    /** Full name of the assigned lead, or null if unassigned. */
    private String leadName;

    /** Full name of the project's customer. */
    private String customerName;

    /** HSL hue (0-359) for the customer's avatar colour. */
    private int customerAvatarHue;

    /** Computed attention flag (e.g. overdue, unpaid, pending review), or null if none applies. */
    private ProjectFlag flag;
}
