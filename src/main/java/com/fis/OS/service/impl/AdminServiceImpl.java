package com.fis.OS.service.impl;

import com.fis.OS.service.AppTime;
import com.fis.OS.dto.response.AdminActivityResponse;
import com.fis.OS.dto.response.AdminDashboardResponse;
import com.fis.OS.dto.response.ClientCurrencyTotalsResponse;
import com.fis.OS.dto.response.ClientProjectResponse;
import com.fis.OS.dto.response.ClientSummaryResponse;
import com.fis.OS.dto.response.DashboardCurrencyTotalsResponse;
import com.fis.OS.dto.response.ProjectSummaryResponse;
import com.fis.OS.entity.Project;
import com.fis.OS.entity.ProjectActivity;
import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.BudgetCurrency;
import com.fis.OS.entity.enums.ProjectStage;
import com.fis.OS.entity.enums.ProjectStatus;
import com.fis.OS.entity.enums.Role;
import com.fis.OS.entity.enums.UserStatus;
import com.fis.OS.repository.ProjectActivityRepository;
import com.fis.OS.repository.ProjectRepository;
import com.fis.OS.repository.UserRepository;
import com.fis.OS.service.AdminService;
import com.fis.OS.service.CurrencyTotals;
import com.fis.OS.service.ProjectService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Implementation of {@link AdminService} for admin dashboard and client roster aggregation.
 *
 * @author Claude Code
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AdminServiceImpl implements AdminService {

    private static final int RECENT_ACTIVITY_LIMIT = 10;

    private final ProjectService projectService;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final ProjectActivityRepository projectActivityRepository;

    /**
     * {@inheritDoc}
     */
    @Override
    public AdminDashboardResponse getDashboard() {
        log.info("getDashboard - start");
        List<ProjectSummaryResponse> projects = projectService.getAllProjects();

        Map<BudgetCurrency, DashboardCurrencyTotalsResponse> byCurrency = CurrencyTotals.mapGroups(
                CurrencyTotals.groupByCurrency(projects, ProjectSummaryResponse::getCurrency),
                this::toDashboardTotals);
        DashboardCurrencyTotalsResponse vnd = byCurrency.getOrDefault(BudgetCurrency.VND, toDashboardTotals(List.of()));

        int activeProjectCount = (int) projects.stream()
                .filter(p -> p.getStatus() == ProjectStatus.ACTIVE)
                .count();
        List<ProjectSummaryResponse> needsAttention = projects.stream()
                .filter(p -> p.getFlag() != null)
                .toList();
        int reviewCount = (int) needsAttention.stream()
                .filter(p -> p.getFlag() == com.fis.OS.entity.enums.ProjectFlag.REVIEW)
                .count();

        Map<ProjectStage, Long> pipelineCounts = new EnumMap<>(ProjectStage.class);
        for (ProjectStage stage : ProjectStage.values()) {
            pipelineCounts.put(stage, 0L);
        }
        for (ProjectSummaryResponse p : projects) {
            pipelineCounts.merge(p.getStage(), 1L, Long::sum);
        }

        List<User> customers = userRepository.findByRole(Role.CUSTOMER);
        int activeClientCount = (int) customers.stream()
                .filter(c -> c.getStatus() == UserStatus.ACTIVE)
                .count();

        List<AdminActivityResponse> recentActivity = projectActivityRepository
                .findTop10ByOrderByCreatedAtDesc()
                .stream()
                .map(this::toActivityResponse)
                .toList();

        AdminDashboardResponse response = AdminDashboardResponse.builder()
                .collectedAmount(vnd.getCollectedAmount())
                .totalValue(vnd.getTotalValue())
                .outstandingAmount(vnd.getOutstandingAmount())
                .byCurrency(byCurrency)
                .activeProjectCount(activeProjectCount)
                .totalProjectCount(projects.size())
                .attentionCount(needsAttention.size())
                .reviewCount(reviewCount)
                .clientCount(customers.size())
                .activeClientCount(activeClientCount)
                .pipelineCounts(pipelineCounts)
                .needsAttention(needsAttention)
                .recentActivity(recentActivity)
                .build();
        log.info("getDashboard - end");
        return response;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ClientSummaryResponse> getAllClients() {
        log.info("getAllClients - start");
        List<User> customers = userRepository.findByRole(Role.CUSTOMER);
        List<ClientSummaryResponse> result = customers.stream()
                .map(this::toClientSummary)
                .toList();
        log.info("getAllClients - end");
        return result;
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    private ClientSummaryResponse toClientSummary(User customer) {
        List<Project> projects = projectRepository.findByCustomerOrderByCreatedAtDesc(customer);
        int activeProjectCount = (int) projects.stream()
                .filter(p -> p.getStatus() == ProjectStatus.ACTIVE)
                .count();
        Map<BudgetCurrency, ClientCurrencyTotalsResponse> byCurrency = CurrencyTotals.mapGroups(
                CurrencyTotals.groupByCurrency(projects, Project::getBudgetCurrency),
                group -> ClientCurrencyTotalsResponse.builder()
                        .totalPaid(CurrencyTotals.sum(group, Project::getPaid))
                        .build());
        BigDecimal totalPaid = byCurrency.containsKey(BudgetCurrency.VND)
                ? byCurrency.get(BudgetCurrency.VND).getTotalPaid()
                : BigDecimal.ZERO;
        List<ClientProjectResponse> projectRefs = projects.stream()
                .map(p -> ClientProjectResponse.builder()
                        .id(p.getId())
                        .name(p.getName())
                        .stage(p.getStage())
                        .step(p.getStep())
                        .build())
                .toList();

        return ClientSummaryResponse.builder()
                .id(customer.getId())
                .fullName(customer.getFullName())
                .companyName(customer.getCompanyName())
                .email(customer.getEmail())
                .avatarHue(customer.getAvatarHue() != null ? customer.getAvatarHue() : 0)
                .status(customer.getStatus())
                .createdAt(AppTime.toInstant(customer.getCreatedAt()))
                .projectCount(projects.size())
                .activeProjectCount(activeProjectCount)
                .totalPaid(totalPaid)
                .byCurrency(byCurrency)
                .projects(projectRefs)
                .build();
    }

    /**
     * Money totals of projects that all share one currency (US-32); never called with mixed currencies.
     */
    private DashboardCurrencyTotalsResponse toDashboardTotals(List<ProjectSummaryResponse> projects) {
        BigDecimal collected = CurrencyTotals.sum(projects, ProjectSummaryResponse::getPaid);
        BigDecimal totalValue = CurrencyTotals.sum(projects, ProjectSummaryResponse::getPrice);
        return DashboardCurrencyTotalsResponse.builder()
                .collectedAmount(collected)
                .totalValue(totalValue)
                .outstandingAmount(totalValue.subtract(collected))
                .build();
    }

    private AdminActivityResponse toActivityResponse(ProjectActivity activity) {
        return AdminActivityResponse.builder()
                .id(activity.getId())
                .actorName(activity.getActor().getFullName())
                .projectName(activity.getProject().getName())
                .action(activity.getAction())
                .changes(activity.getChanges())
                .createdAt(AppTime.toInstant(activity.getCreatedAt()))
                .build();
    }
}
