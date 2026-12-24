package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.UserStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Response payload for a single customer account on the admin clients screen, including
 * aggregated project and spend statistics.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClientSummaryResponse {

    private java.util.UUID id;
    private String fullName;
    private String companyName;
    private String email;
    private CustomerCountry country;

    /** HSL hue (0-359) for avatar colour generation. */
    private int avatarHue;

    private UserStatus status;
    private Instant createdAt;

    /** Total number of projects this client has ordered. */
    private int projectCount;

    /** Number of this client's projects with status ACTIVE. */
    private int activeProjectCount;

    /** Deprecated (US-32): sum of {@code paid} of this client's VND projects only; use {@code byCurrency}. */
    private BigDecimal totalPaid;

    /**
     * {@code totalPaid} per project currency (US-32): keys only for currencies present, a null project
     * currency counts as VND; never summed across currencies.
     */
    private Map<BudgetCurrency, ClientCurrencyTotalsResponse> byCurrency;

    private List<ClientProjectResponse> projects;
}
