package com.fis.OS.dto.response;

import com.fis.OS.entity.enums.UserStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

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

    /** HSL hue (0-359) for avatar colour generation. */
    private int avatarHue;

    private UserStatus status;
    private LocalDateTime createdAt;

    /** Total number of projects this client has ordered. */
    private int projectCount;

    /** Number of this client's projects with status ACTIVE. */
    private int activeProjectCount;

    /** Lifetime value — sum of {@code paid} across all of this client's projects. */
    private BigDecimal totalPaid;

    private List<ClientProjectResponse> projects;
}
