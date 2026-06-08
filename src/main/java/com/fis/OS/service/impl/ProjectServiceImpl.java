package com.fis.OS.service.impl;

import com.fis.OS.dto.request.AssignLeadRequest;
import com.fis.OS.dto.request.CreateProjectRequest;
import com.fis.OS.dto.request.SetPriceRequest;
import com.fis.OS.dto.request.UpdateProjectLinksRequest;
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
import com.fis.OS.service.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.Year;
import java.util.List;
import java.util.Set;

/**
 * Implementation of {@link ProjectService} for project lifecycle management.
 *
 * @author Claude Code
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ProjectServiceImpl implements ProjectService {

    private static final long MAX_FILE_SIZE = 20 * 1024 * 1024L; // 20 MB
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "image/png", "image/jpeg", "application/pdf"
    );
    private static final Duration PRESIGNED_URL_TTL = Duration.ofHours(1);

    private final ProjectRepository projectRepository;
    private final ProjectReferenceRepository projectReferenceRepository;
    private final ProjectActivityRepository projectActivityRepository;
    private final InvoiceRepository invoiceRepository;
    private final UserRepository userRepository;
    private final StorageService storageService;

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
        checkAccess(user, project);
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
     * Creates a new project for the currently authenticated customer and uploads any reference files to R2.
     * No invoice is generated at this point — admin reviews the submission and sets the price separately.
     *
     * @param request project creation details including optional budget
     * @param files   optional reference files (PNG, JPG, PDF — max 20 MB each)
     * @return summary of the created project
     */
    @Override
    @Transactional
    public ProjectSummaryResponse createProject(CreateProjectRequest request, List<MultipartFile> files) {
        log.info("createProject - start");
        if (request.getContractType() != null && request.getContractType() != ProjectContractType.FIXED_PRICE) {
            throw new AppException(ErrorCode.INVALID_CONTRACT_TYPE);
        }
        User customer = getCurrentUser();
        Project project = Project.builder()
                .name(request.getName())
                .type(request.getType())
                .description(request.getDescription())
                .features(request.getFeatures() != null ? request.getFeatures() : new java.util.HashSet<>())
                .currentWebsiteUrl(request.getCurrentWebsiteUrl())
                .entityType(request.getEntityType())
                .entityName(request.getEntityName())
                .entityPhone(request.getEntityPhone())
                .entityEmail(request.getEntityEmail())
                .entityAddress(request.getEntityAddress())
                .entityTaxId(request.getEntityTaxId())
                .entityTimezone(request.getEntityTimezone())
                .timeline(request.getTimeline())
                .budget(request.getBudget())
                .budgetCurrency(request.getBudgetCurrency() != null ? request.getBudgetCurrency() : BudgetCurrency.VND)
                .styleDescription(request.getStyleDescription())
                .styleReferenceUrl(request.getStyleReferenceUrl())
                .expectedUsers(request.getExpectedUsers())
                .contractType(request.getContractType())
                .nda(request.isNda())
                .stage(ProjectStage.REQUIREMENTS)
                .status(ProjectStatus.ACTIVE)
                .paid(BigDecimal.ZERO)
                .customer(customer)
                .build();
        Project saved = projectRepository.save(project);
        // Generate project code after save (ID is now available)
        saved.setCode(generateProjectCode(saved.getId()));
        saved = projectRepository.save(saved);

        // Upload and persist reference files
        if (files != null && !files.isEmpty()) {
            uploadReferences(saved, files);
        }

        logActivity(saved, customer, "Project created");

        log.info("createProject - end");
        return toSummary(saved);
    }

    /**
     * Sets the quoted price on a project and auto-creates a 50% deposit invoice (admin only).
     *
     * @param projectId the project ID
     * @param request   the price to set
     * @return updated project summary
     */
    @Override
    @Transactional
    public ProjectSummaryResponse setPrice(Long projectId, SetPriceRequest request) {
        log.info("setPrice - start");
        User admin = getCurrentUser();
        Project project = findProjectById(projectId);
        project.setPrice(request.getPrice());
        Project saved = projectRepository.save(project);
        createDepositInvoice(saved, request.getPrice());
        logActivity(saved, admin, "Price set to " + request.getPrice());
        log.info("setPrice - end");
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
     * {@inheritDoc}
     */
    @Override
    public List<ProjectReferenceResponse> getProjectReferences(Long projectId) {
        log.info("getProjectReferences - start");
        User user = getCurrentUser();
        Project project = findProjectById(projectId);
        checkAccess(user, project);
        List<ProjectReferenceResponse> result = projectReferenceRepository
                .findByProject(project)
                .stream()
                .map(this::toReferenceResponse)
                .toList();
        log.info("getProjectReferences - end");
        return result;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ProjectReferenceResponse getProjectReference(Long projectId, Long referenceId) {
        log.info("getProjectReference - start");
        User user = getCurrentUser();
        Project project = findProjectById(projectId);
        checkAccess(user, project);
        ProjectReference ref = projectReferenceRepository
                .findByIdAndProject(referenceId, project)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_REFERENCE_NOT_FOUND));
        ProjectReferenceResponse result = toReferenceResponse(ref);
        log.info("getProjectReference - end");
        return result;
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

    /**
     * Updates the design and/or documentation links for a project.
     * Both the project's customer and any admin may call this.
     *
     * @param projectId the project ID
     * @param request   the new link values (null fields are ignored)
     * @return updated project detail response
     */
    @Override
    @Transactional
    public ProjectDetailResponse updateProjectLinks(Long projectId, UpdateProjectLinksRequest request) {
        log.info("updateProjectLinks - start");
        User user = getCurrentUser();
        Project project = findProjectById(projectId);
        checkAccess(user, project);
        if (request.getDesignLink() != null) {
            project.setDesignLink(request.getDesignLink());
        }
        if (request.getDocumentsLink() != null) {
            project.setDocumentsLink(request.getDocumentsLink());
        }
        if (request.getRepoLink() != null) {
            project.setRepoLink(request.getRepoLink());
        }
        if (request.getMeetingLink() != null) {
            project.setMeetingLink(request.getMeetingLink());
        }
        Project saved = projectRepository.save(project);
        logActivity(saved, user, "Project links updated");
        List<ProjectReferenceResponse> references = projectReferenceRepository
                .findByProject(saved)
                .stream()
                .map(this::toReferenceResponse)
                .toList();
        List<ProjectActivityResponse> activities = projectActivityRepository
                .findByProjectOrderByCreatedAtDesc(saved)
                .stream()
                .limit(10)
                .map(this::toActivityResponse)
                .toList();
        log.info("updateProjectLinks - end");
        return toDetail(saved, references, activities);
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    private void uploadReferences(Project project, List<MultipartFile> files) {
        for (MultipartFile file : files) {
            if (file.isEmpty()) continue;
            validateFile(file);
            try {
                String key = storageService.upload(file, "fis/" + project.getId() + "/reference");
                ProjectReference ref = ProjectReference.builder()
                        .project(project)
                        .name(file.getOriginalFilename() != null ? file.getOriginalFilename() : key)
                        .kind(resolveKind(file.getContentType()))
                        .fileSize(formatFileSize(file.getSize()))
                        .url(key)
                        .build();
                projectReferenceRepository.save(ref);
            } catch (IOException e) {
                log.error("uploadReferences - failed to upload file: {}", file.getOriginalFilename(), e);
                throw new AppException(ErrorCode.FILE_UPLOAD_FAILED);
            }
        }
    }

    private void validateFile(MultipartFile file) {
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new AppException(ErrorCode.FILE_TOO_LARGE);
        }
        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType)) {
            throw new AppException(ErrorCode.INVALID_FILE_TYPE);
        }
    }

    private String resolveKind(String contentType) {
        if (contentType == null) return "file";
        if (contentType.startsWith("image/")) return "image";
        if (contentType.equals("application/pdf")) return "pdf";
        return "file";
    }

    private String formatFileSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024));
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

    private void checkAccess(User user, Project project) {
        boolean isAdmin = user.getRole() == Role.ADMIN;
        boolean isCustomer = project.getCustomer().getId().equals(user.getId());
        if (!isAdmin && !isCustomer) {
            throw new AppException(ErrorCode.FORBIDDEN_ACCESS);
        }
    }

    private ProjectSummaryResponse toSummary(Project project) {
        return ProjectSummaryResponse.builder()
                .id(project.getId())
                .code(project.getCode())
                .name(project.getName())
                .type(project.getType())
                .stage(project.getStage())
                .status(project.getStatus())
                .progress(project.getStage().getProgress())
                .budget(project.getBudget())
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
                .stage(project.getStage())
                .status(project.getStatus())
                .progress(project.getStage().getProgress())
                .budget(project.getBudget())
                .price(project.getPrice())
                .paid(project.getPaid())
                .dueDate(project.getDueDate())
                .createdAt(project.getCreatedAt())
                .leadName(project.getLead() != null ? project.getLead().getFullName() : null)
                .customerName(project.getCustomer().getFullName())
                .description(project.getDescription())
                .features(project.getFeatures())
                .currentWebsiteUrl(project.getCurrentWebsiteUrl())
                .entityType(project.getEntityType())
                .entityName(project.getEntityName())
                .entityPhone(project.getEntityPhone())
                .entityEmail(project.getEntityEmail())
                .entityAddress(project.getEntityAddress())
                .entityTaxId(project.getEntityTaxId())
                .entityTimezone(project.getEntityTimezone())
                .timeline(project.getTimeline())
                .budgetCurrency(project.getBudgetCurrency())
                .styleDescription(project.getStyleDescription())
                .styleReferenceUrl(project.getStyleReferenceUrl())
                .expectedUsers(project.getExpectedUsers())
                .contractType(project.getContractType())
                .nda(project.getNda())
                .designLink(project.getDesignLink())
                .documentsLink(project.getDocumentsLink())
                .repoLink(project.getRepoLink())
                .meetingLink(project.getMeetingLink())
                .references(references)
                .recentActivity(activities)
                .build();
    }

    private ProjectReferenceResponse toReferenceResponse(ProjectReference ref) {
        // url column stores the R2 object key; generate a short-lived presigned URL for the client
        String url = storageService.getPresignedUrl(ref.getUrl(), PRESIGNED_URL_TTL);
        return ProjectReferenceResponse.builder()
                .id(ref.getId())
                .name(ref.getName())
                .kind(ref.getKind())
                .fileSize(ref.getFileSize())
                .url(url)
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
