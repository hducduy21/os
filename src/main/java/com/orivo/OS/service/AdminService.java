package com.orivo.OS.service;

import com.orivo.OS.dto.response.AdminDashboardResponse;
import com.orivo.OS.dto.response.ClientSummaryResponse;

import java.util.List;

/**
 * Service interface for admin-only aggregated views (dashboard overview and client roster).
 *
 * @author Claude Code
 */
public interface AdminService {

    /**
     * Returns aggregated statistics and feeds for the admin dashboard overview screen:
     * revenue KPIs, pipeline counts by stage, projects needing attention, and the most
     * recent activity across all projects.
     *
     * @return the admin dashboard response
     */
    AdminDashboardResponse getDashboard();

    /**
     * Returns every customer account with aggregated project and spend statistics, for the
     * admin clients screen.
     *
     * @return list of client summaries
     */
    List<ClientSummaryResponse> getAllClients();
}
