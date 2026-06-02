package com.fis.OS.service.impl;

import com.fis.OS.dto.request.AssignLeadRequest;
import com.fis.OS.dto.request.CreateProjectRequest;
import com.fis.OS.dto.response.ProjectActivityResponse;
import com.fis.OS.dto.response.ProjectDetailResponse;
import com.fis.OS.dto.response.ProjectReferenceResponse;
import com.fis.OS.dto.response.ProjectSummaryResponse;
import com.fis.OS.entity.*;
import com.fis.OS.entity.enums.*;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.*;
import com.fis.OS.service.ProjectService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Year;
import java.util.List;

/**
 * Implementation of {@link ProjectService} for project lifecycle management.
 *
 * @author Claude Code
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ProjectServiceImpl implements ProjectService {

    private static final BigDecimal PRICE_STARTER = new BigDecimal("990");
    private static final BigDecimal PRICE_STANDARD = new BigDecimal("1490");
    private static final BigDecimal PRICE_PREMIUM = new BigDecimal("4900");

    private final ProjectRepository projectRepository;
    private final ProjectReferenceRepository projectReferenceRepository;
    private final ProjectActivityRepository projectActivityRepository;
    private final InvoiceRepository invoiceRepository;
    private final UserRepository userRepository;

    /**
     * Returns a list of projects belonging to the currently authenticated customer.
     *
     * @return list of project summaries
     */
    @Override
    public List<ProjectSummaryResponse> getMyProjects() {
        log.info("getMyProjects - start");
        User user = getCurrentUser();
        List<ProjectSummaryResponse> result = projectRepository
                .findByCustomerOrderByCreatedAtDesc(user)
                .stream()
                .map(this::toSummary)
                .toList();
        log.info("getMyProjects - end");
        return result;
    }

    /**
     * Returns detailed information for a specific project.
     *
     * @param id the project ID
     * @return full project detail response
     */
    @Override
    public ProjectDetailResponse getProjectById(Long id) {
        log.info("getProjectById - start");
        User user = getCurrentUser();
        Project project = findProjectById(id);
        boolean isAdmin = user.getRole() == Role.ADMIN;
        boolean isCustomer = project.getCustomer().getId().equals(user.getId());
        if (!isAdmin && !isCustomer) {
            throw new AppException(ErrorCode.FORBIDDEN_ACCESS);
        }
        List<ProjectReferenceResponse> references = projectReferenceRepository
                .findByProject(project)
                .stream()
                .map(this::toReferenceResponse)
                .toList();
        List<ProjectActivityResponse> activities = projectActivityRepository
                .findByProjectOrderByCreatedAtDesc(project)
                .stream()
                .limit(10)
                .map(this::toActivityResponse)
                .toList();
        ProjectDetailResponse response = toDetail(project, references, activities);
        log.info("getProjectById - end");
        return response;
    }

    /**
     * Creates a new project for the currently authenticated customer and auto-creates a deposit invoice.
     *
     * @param request project creation details
     * @return summary of the created project
     */
    @Override
    @Transactional
    public ProjectSummaryResponse createProject(CreateProjectRequest request) {
        log.info("createProject - start");
        User customer = getCurrentUser();
        BigDecimal price = resolvePrice(request.getPackageType());
        Project project = Project.builder()
                .name(request.getName())
                .type(request.getType())
                .domain(request.getDomain())
                .market(request.getMarket())
                .packageType(request.getPackageType())
                .description(request.getDescription())
                .targetLaunch(request.getTargetLaunch())
                .audience(request.getAudience())
                .features(request.getFeatures() != null ? request.getFeatures() : new java.util.HashSet<>())
                .targetCountries(request.getTargetCountries() != null ? request.getTargetCountries() : new java.util.HashSet<>())
                .inspirationUrl(request.getInspirationUrl())
                .stage(ProjectStage.REQUIREMENTS)
                .status(ProjectStatus.ACTIVE)
                .price(price)
                .paid(BigDecimal.ZERO)
                .customer(customer)
                .build();
        Project saved = projectRepository.save(project);
        // Generate project code after save (ID is now available)
        saved.setCode(generateProjectCode(saved.getId()));
        saved = projectRepository.save(saved);

        // Auto-create deposit invoice (50% of package price)
        createDepositInvoice(saved, price);

        // Log initial activity
        logActivity(saved, customer, "Project created");

        log.info("createProject - end");
        return toSummary(saved);
    }

    /**
     * Advances the project to the next stage (admin only).
     *
     * @param projectId the project ID
     * @return updated project summary
     */
    @Override
    @Transactional
    public ProjectSummaryResponse advanceStage(Long projectId) {
        log.info("advanceStage - start");
        User admin = getCurrentUser();
        Project project = findProjectById(projectId);
        ProjectStage current = project.getStage();
        ProjectStage[] stages = ProjectStage.values();
        if (current.getOrder() >= stages.length - 1) {
            throw new AppException(ErrorCode.INVALID_STAGE_TRANSITION);
        }
        ProjectStage next = stages[current.getOrder() + 1];
        project.setStage(next);
        Project saved = projectRepository.save(project);
        logActivity(saved, admin, "Stage advanced to " + next.name());
        log.info("advanceStage - end");
        return toSummary(saved);
    }

    /**
     * Assigns a new lead to the project (admin only).
     *
     * @param projectId the project ID
     * @param request   the assign lead request containing the lead's user ID
     * @return updated project summary
     */
    @Override
    @Transactional
    public ProjectSummaryResponse assignLead(Long projectId, AssignLeadRequest request) {
        log.info("assignLead - start");
        User admin = getCurrentUser();
        Project project = findProjectById(projectId);
        User lead = userRepository.findById(request.getLeadId())
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        project.setLead(lead);
        Project saved = projectRepository.save(project);
        logActivity(saved, admin, "Lead assigned: " + lead.getFullName());
        log.info("assignLead - end");
        return toSummary(saved);
    }

    /**
     * Returns all projects in the system (admin only).
     *
     * @return list of all project summaries
     */
    @Override
    public List<ProjectSummaryResponse> getAllProjects() {
        log.info("getAllProjects - start");
        List<ProjectSummaryResponse> result = projectRepository
                .findAll()
                .stream()
                .map(this::toSummary)
                .toList();
        log.info("getAllProjects - end");
        return result;
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    private BigDecimal resolvePrice(PackageType packageType) {
        return switch (packageType) {
            case STARTER -> PRICE_STARTER;
            case STANDARD -> PRICE_STANDARD;
            case PREMIUM -> PRICE_PREMIUM;
        };
    }

    private String generateProjectCode(Long id) {
        int year = Year.now().getValue();
        return String.format("FIS-%d-%04d", year, id);
    }

    private void createDepositInvoice(Project project, BigDecimal price) {
        BigDecimal depositAmount = price.divide(new BigDecimal("2"));
        String invoiceNumber = generateInvoiceNumber();
        Invoice invoice = Invoice.builder()
                .invoiceNumber(invoiceNumber)
                .project(project)
                .kind(InvoiceKind.DEPOSIT)
                .amount(depositAmount)
                .status(InvoiceStatus.PENDING)
                .dueAt(LocalDateTime.now().plusDays(14))
                .build();
        invoiceRepository.save(invoice);
    }

    private String generateInvoiceNumber() {
        int year = Year.now().getValue();
        long count = invoiceRepository.count() + 1;
        return String.format("INV-%d-%04d", year, count);
    }

    private void logActivity(Project project, User actor, String action) {
        ProjectActivity activity = ProjectActivity.builder()
                .project(project)
                .actor(actor)
                .action(action)
                .build();
        projectActivityRepository.save(activity);
    }

    private Project findProjectById(Long id) {
        return projectRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_NOT_FOUND));
    }

    private ProjectSummaryResponse toSummary(Project project) {
        return ProjectSummaryResponse.builder()
                .id(project.getId())
                .code(project.getCode())
                .name(project.getName())
                .type(project.getType())
                .domain(project.getDomain())
                .market(project.getMarket())
                .packageType(project.getPackageType())
                .stage(project.getStage())
                .status(project.getStatus())
                .progress(project.getStage().getProgress())
                .price(project.getPrice())
                .paid(project.getPaid())
                .dueDate(project.getDueDate())
                .createdAt(project.getCreatedAt())
                .leadName(project.getLead() != null ? project.getLead().getFullName() : null)
                .customerName(project.getCustomer().getFullName())
                .build();
    }

    private ProjectDetailResponse toDetail(Project project,
                                           List<ProjectReferenceResponse> references,
                                           List<ProjectActivityResponse> activities) {
        return ProjectDetailResponse.builder()
                .id(project.getId())
                .code(project.getCode())
                .name(project.getName())
                .type(project.getType())
                .domain(project.getDomain())
                .market(project.getMarket())
                .packageType(project.getPackageType())
                .stage(project.getStage())
                .status(project.getStatus())
                .progress(project.getStage().getProgress())
                .price(project.getPrice())
                .paid(project.getPaid())
                .dueDate(project.getDueDate())
                .createdAt(project.getCreatedAt())
                .leadName(project.getLead() != null ? project.getLead().getFullName() : null)
                .customerName(project.getCustomer().getFullName())
                .description(project.getDescription())
                .targetLaunch(project.getTargetLaunch())
                .audience(project.getAudience())
                .features(project.getFeatures())
                .targetCountries(project.getTargetCountries())
                .inspirationUrl(project.getInspirationUrl())
                .references(references)
                .recentActivity(activities)
                .build();
    }

    private ProjectReferenceResponse toReferenceResponse(ProjectReference ref) {
        return ProjectReferenceResponse.builder()
                .id(ref.getId())
                .name(ref.getName())
                .kind(ref.getKind())
                .fileSize(ref.getFileSize())
                .url(ref.getUrl())
                .build();
    }

    private ProjectActivityResponse toActivityResponse(ProjectActivity activity) {
        return ProjectActivityResponse.builder()
                .id(activity.getId())
                .actorName(activity.getActor().getFullName())
                .action(activity.getAction())
                .createdAt(activity.getCreatedAt())
                .build();
    }

    private User getCurrentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
    }
}
