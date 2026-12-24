package com.orivo.OS.service.impl;

import com.orivo.OS.service.AppTime;
import com.orivo.OS.dto.response.AdminActivityResponse;
import com.orivo.OS.dto.response.AdminDashboardResponse;
import com.orivo.OS.dto.response.ClientCurrencyTotalsResponse;
import com.orivo.OS.dto.response.ClientProjectResponse;
import com.orivo.OS.dto.response.ClientSummaryResponse;
import com.orivo.OS.dto.response.DashboardCurrencyTotalsResponse;
import com.orivo.OS.dto.response.ProjectSummaryResponse;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectActivity;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.repository.ProjectActivityRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.AdminService;
import com.orivo.OS.service.CurrencyTotals;
import com.orivo.OS.service.ProjectAmount;
import com.orivo.OS.service.ProjectService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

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
    private final InvoiceRepository invoiceRepository;

    /**
     * {@inheritDoc}
     */
    @Override
    public AdminDashboardResponse getDashboard() {
        log.info("getDashboard - start");
        List<ProjectSummaryResponse> projects = projectService.getAllProjects();
        // issued CR invoices per project (deposit + balance, US-30 Q4 / US-65): added to totalValue so outstanding
        // includes unpaid CR invoices; CANCELLED invoices are not in the sums (US-125)
        Map<UUID, BigDecimal> crInvoiced = crInvoicedByProject();

        Map<BudgetCurrency, DashboardCurrencyTotalsResponse> byCurrency = CurrencyTotals.mapGroups(
                CurrencyTotals.groupByCurrency(projects, ProjectSummaryResponse::getCurrency),
                group -> toDashboardTotals(group, crInvoiced));
        DashboardCurrencyTotalsResponse vnd = byCurrency.getOrDefault(BudgetCurrency.VND,
                toDashboardTotals(List.of(), crInvoiced));

        int activeProjectCount = (int) projects.stream()
                .filter(p -> p.getStatus() == ProjectStatus.ACTIVE)
                .count();
        List<ProjectSummaryResponse> needsAttention = projects.stream()
                .filter(p -> p.getFlag() != null)
                .toList();
        int reviewCount = (int) needsAttention.stream()
                .filter(p -> p.getFlag() == com.orivo.OS.entity.enums.ProjectFlag.REVIEW)
                .count();

        Map<ProjectStage, Long> pipelineCounts = new EnumMap<>(ProjectStage.class);
        for (ProjectStage stage : ProjectStage.values()) {
            pipelineCounts.put(stage, 0L);
        }
        for (ProjectSummaryResponse p : projects) {
            // stage derived from the step (US-67); keys unchanged
            pipelineCounts.merge(p.getStep().getStage(), 1L, Long::sum);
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
                        .step(p.getStep())
                        .build())
                .toList();

        return ClientSummaryResponse.builder()
                .id(customer.getId())
                .fullName(customer.getFullName())
                .companyName(customer.getCompanyName())
                .email(customer.getEmail())
                .country(customer.getCountry())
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
     * Money totals of projects that all share one currency (US-32); never called with mixed currencies. A CR
     * invoice is in its project's currency (CR currency = project currency snapshot), so per-project sums can be
     * added to the group. {@code collected} includes paid CR deposits ({@code paid}); {@code totalValue} = Σ price +
     * Σ issued CR invoices (US-30, SD-epic-4 §2.1 Q4); {@code outstanding = totalValue - collected}. A CANCELLED
     * project counts only what was collected, so it adds nothing to {@code outstanding} (US-125, SD-epic-13 §3.6). A
     * continuous project counts what was billed in every status: its period invoices stay payable after a cancel
     * (US-141, SD-epic-17 §6).
     */
    private DashboardCurrencyTotalsResponse toDashboardTotals(List<ProjectSummaryResponse> projects,
                                                              Map<UUID, BigDecimal> crInvoicedByProject) {
        BigDecimal collected = CurrencyTotals.sum(projects, ProjectSummaryResponse::getPaid);
        // billing is set exactly for continuous projects; they have no price and no CR invoices
        Map<Boolean, List<ProjectSummaryResponse>> byContinuous = projects.stream()
                .collect(Collectors.partitioningBy(p -> p.getBilling() != null));
        List<ProjectSummaryResponse> fixedPrice = byContinuous.get(false);
        List<ProjectSummaryResponse> cancelled = fixedPrice.stream()
                .filter(p -> p.getStatus() == ProjectStatus.CANCELLED)
                .toList();
        List<ProjectSummaryResponse> billable = fixedPrice.stream()
                .filter(p -> p.getStatus() != ProjectStatus.CANCELLED)
                .toList();
        BigDecimal totalValue = CurrencyTotals.sum(billable, ProjectSummaryResponse::getPrice)
                .add(CurrencyTotals.sum(billable, p -> crInvoicedByProject.get(p.getId())))
                .add(CurrencyTotals.sum(cancelled, ProjectSummaryResponse::getPaid))
                .add(CurrencyTotals.sum(byContinuous.get(true), p -> p.getBilling().billedAmount()));
        return DashboardCurrencyTotalsResponse.builder()
                .collectedAmount(collected)
                .totalValue(totalValue)
                .outstandingAmount(totalValue.subtract(collected))
                .build();
    }

    /**
     * Issued CR invoice amounts per project (deposit + balance, not CANCELLED; US-65, US-125), from one grouped query.
     */
    private Map<UUID, BigDecimal> crInvoicedByProject() {
        Map<UUID, BigDecimal> result = new HashMap<>();
        for (ProjectAmount row : invoiceRepository.sumChangeRequestInvoicesByProject()) {
            if (row != null && row.projectId() != null && row.amount() != null) {
                result.put(row.projectId(), row.amount());
            }
        }
        return result;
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
