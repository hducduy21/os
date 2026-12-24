package com.orivo.OS.service;

import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.ParameterizedTest;
import com.orivo.OS.dto.response.ProjectBillingResponse;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.dto.response.AdminDashboardResponse;
import com.orivo.OS.dto.response.ClientProjectResponse;
import com.orivo.OS.dto.response.ClientSummaryResponse;
import com.orivo.OS.dto.response.DashboardCurrencyTotalsResponse;
import com.orivo.OS.dto.response.ProjectSummaryResponse;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.repository.ProjectActivityRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.impl.AdminServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the dashboard and client roster aggregation of {@link AdminServiceImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class AdminServiceImplTest {

    @Mock
    private ProjectService projectService;
    @Mock
    private ProjectActivityRepository projectActivityRepository;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private InvoiceRepository invoiceRepository;

    @InjectMocks
    private AdminServiceImpl adminService;

    @Test
    void getAllClients_mapsStepOfEachProject() {
        User customer = User.builder().id(UUID.randomUUID()).fullName("Customer Name").role(Role.CUSTOMER).build();
        List<Project> projects = List.of(
                project(ProjectStep.REQUIREMENT_ANALYSIS),
                project(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION),
                project(ProjectStep.BUILD),
                project(ProjectStep.HANDOVER));
        when(userRepository.findByRole(Role.CUSTOMER)).thenReturn(List.of(customer));
        when(projectRepository.findByCustomerOrderByCreatedAtDesc(customer)).thenReturn(projects);

        ClientSummaryResponse client = adminService.getAllClients().get(0);

        assertThat(client.getProjects())
                .extracting(ClientProjectResponse::getId, ClientProjectResponse::getStep)
                .containsExactly(projects.stream()
                        .map(p -> tuple(p.getId(), p.getStep()))
                        .toArray(org.assertj.core.groups.Tuple[]::new));
    }

    @Test
    void getDashboard_mixedCurrencies_totalsPerCurrencyAndScalarsVndOnly() {
        when(projectService.getAllProjects()).thenReturn(List.of(
                summary(BudgetCurrency.VND, "1000", "400"),
                summary(null, "500", "100"),
                summary(BudgetCurrency.VND, null, "0"),
                summary(BudgetCurrency.USD, "20.50", "10.25"),
                summary(BudgetCurrency.EUR, "7", null)));

        AdminDashboardResponse dashboard = adminService.getDashboard();

        assertThat(dashboard.getByCurrency()).containsOnlyKeys(
                BudgetCurrency.VND, BudgetCurrency.USD, BudgetCurrency.EUR);
        assertTotals(dashboard.getByCurrency().get(BudgetCurrency.VND), "500", "1500", "1000");
        assertTotals(dashboard.getByCurrency().get(BudgetCurrency.USD), "10.25", "20.50", "10.25");
        assertTotals(dashboard.getByCurrency().get(BudgetCurrency.EUR), "0", "7", "7");
        assertThat(dashboard.getCollectedAmount()).isEqualByComparingTo("500");
        assertThat(dashboard.getTotalValue()).isEqualByComparingTo("1500");
        assertThat(dashboard.getOutstandingAmount()).isEqualByComparingTo("1000");
        assertThat(dashboard.getTotalProjectCount()).isEqualTo(5);
    }

    @Test
    void getDashboard_addsAllCrInvoicesToTotalValuePerCurrency() {
        ProjectSummaryResponse vnd = summary(BudgetCurrency.VND, "1000", "700");
        ReflectionTestUtils.setField(vnd, "id", UUID.randomUUID());
        ProjectSummaryResponse usd = summary(BudgetCurrency.USD, "20", "5");
        ReflectionTestUtils.setField(usd, "id", UUID.randomUUID());
        ProjectSummaryResponse noCr = summary(BudgetCurrency.VND, "100", "0");
        ReflectionTestUtils.setField(noCr, "id", UUID.randomUUID());
        when(projectService.getAllProjects()).thenReturn(List.of(vnd, usd, noCr));
        when(invoiceRepository.sumChangeRequestInvoicesByProject()).thenReturn(List.of(
                new ProjectAmount(vnd.getId(), new BigDecimal("300")),
                new ProjectAmount(usd.getId(), new BigDecimal("2.50")),
                new ProjectAmount(UUID.randomUUID(), new BigDecimal("999"))));

        AdminDashboardResponse dashboard = adminService.getDashboard();

        assertTotals(dashboard.getByCurrency().get(BudgetCurrency.VND), "700", "1400", "700");
        assertTotals(dashboard.getByCurrency().get(BudgetCurrency.USD), "5", "22.50", "17.50");
        assertThat(dashboard.getTotalValue()).isEqualByComparingTo("1400");
    }

    @Test
    void getDashboard_noVndProjects_noVndKeyAndScalarsZero() {
        when(projectService.getAllProjects()).thenReturn(List.of(summary(BudgetCurrency.USD, "20", "5")));

        AdminDashboardResponse dashboard = adminService.getDashboard();

        assertThat(dashboard.getByCurrency()).containsOnlyKeys(BudgetCurrency.USD);
        assertThat(dashboard.getCollectedAmount()).isEqualByComparingTo("0");
        assertThat(dashboard.getTotalValue()).isEqualByComparingTo("0");
        assertThat(dashboard.getOutstandingAmount()).isEqualByComparingTo("0");
    }

    @Test
    void getDashboard_noData_emptyMapAndZeros() {
        AdminDashboardResponse dashboard = adminService.getDashboard();

        assertThat(dashboard.getByCurrency()).isEmpty();
        assertThat(dashboard.getCollectedAmount()).isEqualByComparingTo("0");
        assertThat(dashboard.getTotalValue()).isEqualByComparingTo("0");
        assertThat(dashboard.getOutstandingAmount()).isEqualByComparingTo("0");
        assertThat(dashboard.getTotalProjectCount()).isZero();
        assertThat(dashboard.getRecentActivity()).isEmpty();
    }

    @Test
    void getAllClients_mixedCurrencies_paidPerCurrencyAndScalarVndOnly() {
        User customer = customer();
        when(userRepository.findByRole(Role.CUSTOMER)).thenReturn(List.of(customer));
        when(projectRepository.findByCustomerOrderByCreatedAtDesc(customer)).thenReturn(List.of(
                paidProject(BudgetCurrency.VND, "300"),
                paidProject(null, "200"),
                paidProject(null, null),
                paidProject(BudgetCurrency.USD, "10.50"),
                paidProject(BudgetCurrency.SGD, "9")));

        ClientSummaryResponse client = adminService.getAllClients().get(0);

        assertThat(client.getByCurrency()).containsOnlyKeys(
                BudgetCurrency.VND, BudgetCurrency.USD, BudgetCurrency.SGD);
        assertThat(client.getByCurrency().get(BudgetCurrency.VND).getTotalPaid()).isEqualByComparingTo("500");
        assertThat(client.getByCurrency().get(BudgetCurrency.USD).getTotalPaid()).isEqualByComparingTo("10.50");
        assertThat(client.getByCurrency().get(BudgetCurrency.SGD).getTotalPaid()).isEqualByComparingTo("9");
        assertThat(client.getTotalPaid()).isEqualByComparingTo("500");
    }

    @Test
    void getAllClients_onlyUsd_scalarTotalPaidZero() {
        User customer = customer();
        when(userRepository.findByRole(Role.CUSTOMER)).thenReturn(List.of(customer));
        when(projectRepository.findByCustomerOrderByCreatedAtDesc(customer))
                .thenReturn(List.of(paidProject(BudgetCurrency.USD, "10")));

        ClientSummaryResponse client = adminService.getAllClients().get(0);

        assertThat(client.getByCurrency()).containsOnlyKeys(BudgetCurrency.USD);
        assertThat(client.getTotalPaid()).isEqualByComparingTo("0");
    }

    @Test
    void getAllClients_clientWithoutProjects_emptyMapAndZero() {
        User customer = customer();
        when(userRepository.findByRole(Role.CUSTOMER)).thenReturn(List.of(customer));
        when(projectRepository.findByCustomerOrderByCreatedAtDesc(customer)).thenReturn(List.of());

        ClientSummaryResponse client = adminService.getAllClients().get(0);

        assertThat(client.getByCurrency()).isEmpty();
        assertThat(client.getTotalPaid()).isEqualByComparingTo("0");
        assertThat(client.getProjectCount()).isZero();
    }

    @Test
    void getAllClients_noCustomers_emptyList() {
        when(userRepository.findByRole(Role.CUSTOMER)).thenReturn(List.of());

        assertThat(adminService.getAllClients()).isEmpty();
    }

    @Test
    void getDashboard_pipelineCounts_groupStepsByDerivedStage() {
        List<ProjectSummaryResponse> projects = Arrays.stream(ProjectStep.values())
                .map(step -> ProjectSummaryResponse.builder().step(step).status(ProjectStatus.ACTIVE).build())
                .toList();
        when(projectService.getAllProjects()).thenReturn(projects);

        assertThat(adminService.getDashboard().getPipelineCounts()).containsExactly(
                entry(ProjectStage.REQUIREMENTS, 1L),
                entry(ProjectStage.CONFIRM, (long) ProjectStage.CONFIRM.steps().size()),
                entry(ProjectStage.BUILD, 1L),
                entry(ProjectStage.HANDOVER, 1L));
    }

    private User customer() {
        return User.builder().id(UUID.randomUUID()).fullName("Customer Name").role(Role.CUSTOMER).build();
    }

    private Project paidProject(BudgetCurrency currency, String paid) {
        Project project = project(ProjectStep.BUILD);
        project.setBudgetCurrency(currency);
        project.setPaid(paid == null ? null : new BigDecimal(paid));
        return project;
    }

    private ProjectSummaryResponse summary(BudgetCurrency currency, String price, String paid) {
        return ProjectSummaryResponse.builder()
                .currency(currency)
                .price(price == null ? null : new BigDecimal(price))
                .paid(paid == null ? null : new BigDecimal(paid))
                .step(ProjectStep.BUILD)
                .status(ProjectStatus.ACTIVE)
                .build();
    }

    private void assertTotals(DashboardCurrencyTotalsResponse totals,
                              String collected, String value, String outstanding) {
        assertThat(totals.getCollectedAmount()).isEqualByComparingTo(collected);
        assertThat(totals.getTotalValue()).isEqualByComparingTo(value);
        assertThat(totals.getOutstandingAmount()).isEqualByComparingTo(outstanding);
    }

    private Project project(ProjectStep step) {
        return Project.builder()
                .id(UUID.randomUUID())
                .name("Test Project")
                .step(step)
                .status(ProjectStatus.ACTIVE)
                .paid(BigDecimal.ZERO)
                .build();
    }

    @Test
    void getDashboard_cancelledProject_countsOnlyWhatWasCollected() {
        ProjectSummaryResponse active = summary(BudgetCurrency.VND, "1000", "400");
        ProjectSummaryResponse cancelled = summary(BudgetCurrency.VND, "5000", "1500");
        ReflectionTestUtils.setField(cancelled, "status", ProjectStatus.CANCELLED);
        ReflectionTestUtils.setField(cancelled, "id", UUID.randomUUID());
        when(projectService.getAllProjects()).thenReturn(List.of(active, cancelled));
        when(invoiceRepository.sumChangeRequestInvoicesByProject())
                .thenReturn(List.of(new ProjectAmount(cancelled.getId(), new BigDecimal("300"))));

        AdminDashboardResponse dashboard = adminService.getDashboard();

        assertTotals(dashboard.getByCurrency().get(BudgetCurrency.VND), "1900", "2500", "600");
    }

    @Test
    void getAllClients_mapsTheCustomersCountry() {
        User customer = User.builder().id(UUID.randomUUID()).fullName("Jane").role(Role.CUSTOMER)
                .country(CustomerCountry.GLOBAL).build();
        when(userRepository.findByRole(Role.CUSTOMER)).thenReturn(List.of(customer));

        assertThat(adminService.getAllClients().get(0).getCountry()).isEqualTo(CustomerCountry.GLOBAL);
    }

    @ParameterizedTest
    @EnumSource(ProjectStatus.class)
    void getDashboard_continuousProject_countsBilledInEveryStatus(ProjectStatus status) {
        ProjectSummaryResponse fixedPrice = summary(BudgetCurrency.USD, "1000", "400");
        ProjectSummaryResponse continuous = ProjectSummaryResponse.builder()
                .id(UUID.randomUUID())
                .currency(BudgetCurrency.USD)
                .paid(new BigDecimal("6"))
                .billing(new ProjectBillingResponse(2, 8, new BigDecimal("16"), new BigDecimal("6"),
                        new BigDecimal("10")))
                .step(ProjectStep.BUILD)
                .status(status)
                .build();
        when(projectService.getAllProjects()).thenReturn(List.of(fixedPrice, continuous));

        AdminDashboardResponse dashboard = adminService.getDashboard();

        assertTotals(dashboard.getByCurrency().get(BudgetCurrency.USD), "406", "1016", "610");
    }
}
