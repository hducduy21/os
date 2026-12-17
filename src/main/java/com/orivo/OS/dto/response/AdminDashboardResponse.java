package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.ProjectStage;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Aggregated statistics and feeds shown on the admin dashboard overview screen.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminDashboardResponse {

    /** Deprecated (US-32): VND projects only (null currency = VND); use {@code byCurrency}. */
    private BigDecimal collectedAmount;

    /** Deprecated (US-32): VND projects only, sum of {@code price} of quoted projects; use {@code byCurrency}. */
    private BigDecimal totalValue;

    /** Deprecated (US-32): VND only, {@code totalValue} minus {@code collectedAmount}; use {@code byCurrency}. */
    private BigDecimal outstandingAmount;

    /**
     * Money totals per project currency (US-32): keys only for currencies present, a null project currency
     * counts as VND; amounts of different currencies are never summed.
     */
    private Map<BudgetCurrency, DashboardCurrencyTotalsResponse> byCurrency;

    /** Number of projects with status ACTIVE. */
    private int activeProjectCount;

    /** Total number of projects regardless of status. */
    private int totalProjectCount;

    /** Number of projects carrying any attention flag (overdue, unpaid, or pending review). */
    private int attentionCount;

    /** Number of projects flagged as in stage CONFIRM awaiting review (flag REVIEW). */
    private int reviewCount;

    /** Total number of customer accounts. */
    private int clientCount;

    /** Number of customer accounts with an ACTIVE status. */
    private int activeClientCount;

    /** Count of projects currently in each lifecycle stage. */
    private Map<ProjectStage, Long> pipelineCounts;

    /** Projects currently carrying an attention flag, for the "needs attention" panel. */
    private List<ProjectSummaryResponse> needsAttention;

    /** The 10 most recent activity entries across all projects. */
    private List<AdminActivityResponse> recentActivity;
}
