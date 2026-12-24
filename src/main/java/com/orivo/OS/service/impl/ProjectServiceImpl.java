package com.orivo.OS.service.impl;

import com.orivo.OS.service.ActivityText;
import com.orivo.OS.service.AppTime;
import java.time.Clock;
import com.orivo.OS.config.PaymentProperties;
import com.orivo.OS.dto.event.ContractGenerationRequestedEvent;
import com.orivo.OS.dto.request.AssignLeadRequest;
import com.orivo.OS.dto.request.CreateProjectRequest;
import com.orivo.OS.dto.request.PriceConfirmationRequest;
import com.orivo.OS.dto.request.SetPriceRequest;
import com.orivo.OS.dto.request.UpdateProjectRequest;
import com.orivo.OS.dto.response.ProjectActivityResponse;
import com.orivo.OS.dto.response.ContractInfoResponse;
import com.orivo.OS.dto.response.IdentityVerificationResponse;
import com.orivo.OS.dto.response.ProjectBalanceResponse;
import com.orivo.OS.dto.response.ProjectBillingResponse;
import com.orivo.OS.dto.response.ProjectCompletionResponse;
import com.orivo.OS.dto.response.ProjectDetailResponse;
import com.orivo.OS.dto.response.ProjectReferenceResponse;
import com.orivo.OS.dto.response.ProjectStatusInfoResponse;
import com.orivo.OS.dto.response.ProjectSummaryResponse;
import com.orivo.OS.entity.*;
import com.orivo.OS.entity.enums.*;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.*;
import com.orivo.OS.service.CallerRole;
import com.orivo.OS.service.ClearableText;
import com.orivo.OS.service.ContractDataLock;
import com.orivo.OS.service.ContractModelRules;
import com.orivo.OS.service.DevelopmentDays;
import com.orivo.OS.service.FileNames;
import com.orivo.OS.service.FileTypeSniffer;
import com.orivo.OS.service.NotificationEvents;
import com.orivo.OS.service.PaymentConversion;
import com.orivo.OS.service.PeriodInvoiceTotals;
import com.orivo.OS.service.PointRates;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectBalance;
import com.orivo.OS.service.ProjectBalanceInvoiceService;
import com.orivo.OS.service.ProjectBilling;
import com.orivo.OS.service.ProjectEntityFields;
import com.orivo.OS.service.ProjectMoney;
import com.orivo.OS.service.InvoiceNumberAllocator;
import com.orivo.OS.service.InvoiceTerms;
import com.orivo.OS.service.ProjectRegistrar;
import com.orivo.OS.service.ProjectService;
import com.orivo.OS.service.ProjectSpecs;
import com.orivo.OS.service.ProjectStateMachine;
import com.orivo.OS.service.ProjectStatusPolicy;
import com.orivo.OS.service.StorageKeys;
import com.orivo.OS.service.StorageService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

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
    /** Reference types accepted by content (US-12): detected from magic bytes, must equal the declared type. */
    private static final Set<FileTypeSniffer.DetectedType> ALLOWED_REFERENCE_TYPES = EnumSet.of(
            FileTypeSniffer.DetectedType.PNG, FileTypeSniffer.DetectedType.JPEG, FileTypeSniffer.DetectedType.PDF);

    /** Largest value of {@code projects.price DECIMAL(12,2)}. */
    private static final BigDecimal MAX_PRICE = new BigDecimal("9999999999.99");
    /** Days until the deposit invoice is due; shared with the CR deposit ({@link InvoiceTerms}, US-30). */
    static final int DEPOSIT_DUE_DAYS = InvoiceTerms.DEPOSIT_DUE_DAYS;

    /** Steps at which the admin may set or revise the price, or the point rate (US-137). */
    static final Set<ProjectStep> PRICE_EDITABLE_STEPS = EnumSet.of(
            ProjectStep.CONFIRM_PRICE_ESTIMATING,
            ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION,
            ProjectStep.CONFIRM_PRICE_RE_ESTIMATE);

    private final ProjectRepository projectRepository;
    private final ProjectReferenceRepository projectReferenceRepository;
    private final ProjectActivityRepository projectActivityRepository;
    private final InvoiceRepository invoiceRepository;
    private final UserRepository userRepository;
    private final StorageService storageService;
    private final ProjectActivityService projectActivityService;
    private final ProjectStateMachine projectStateMachine;
    private final ApplicationEventPublisher eventPublisher;
    private final EntityManager entityManager;
    private final ContractRepository contractRepository;
    private final InvoiceNumberAllocator invoiceNumberAllocator;
    private final ProjectRegistrar projectRegistrar;
    private final ProjectBalanceInvoiceService projectBalanceInvoiceService;
    private final ProjectStatusChangeRepository projectStatusChangeRepository;
    private final PaymentProperties paymentProperties;
    private final Clock clock;

    /**
     * Returns a list of projects belonging to the currently authenticated customer.
     *
     * @return list of project summaries
     */
    @Override
    public List<ProjectSummaryResponse> getMyProjects() {
        log.info("getMyProjects - start");
        User user = getCurrentUser();
        List<ProjectSummaryResponse> result = toSummaries(
                projectRepository.findByCustomerOrderByCreatedAtDesc(user));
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
    public ProjectDetailResponse getProjectById(UUID id) {
        log.info("getProjectById - start");
        Project project = findProjectById(id);
        List<ProjectReferenceResponse> references = projectReferenceRepository
                .findByProject(project)
                .stream()
                .map(ref -> toReferenceLinkResponse(project, ref))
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
        ContractModelRules.requireAvailable(request.getContractType());
        Optional<ProjectCurrency> requestedCurrency = ProjectMoney.parseCreateCurrency(request.getBudgetCurrency());
        String userPosition = ProjectEntityFields.positionForType(request.getEntityType(),
                ProjectEntityFields.normalizeUserPosition(request.getEntityUserPosition()));
        ProjectEntityFields.requireAddressForType(request.getEntityType(), request.getEntityAddress());
        // US-12: every reference is checked by content before the insert, so a bad file stores nothing
        List<ValidatedReference> references = validateReferences(files);
        User customer = getCurrentUser();
        ProjectCurrency currency = requestedCurrency.orElse(customer.getCountry().defaultCurrency());
        Project project = Project.builder()
                .name(request.getName() != null ? request.getName().trim() : null)
                .type(request.getType())
                .description(request.getDescription())
                .features(ProjectSpecs.normalizeFeatures(request.getFeatures()))
                .currentWebsiteUrl(request.getCurrentWebsiteUrl())
                .entity(toEntityInfo(ProjectEntityInfo.builder()
                        .type(request.getEntityType())
                        .name(request.getEntityName())
                        .phone(ProjectEntityFields.blankToNull(request.getEntityPhone()))
                        .email(request.getEntityEmail())
                        .address(request.getEntityAddress())
                        .taxId(request.getEntityTaxId())
                        .timezone(request.getEntityTimezone())
                        .userPosition(userPosition)
                        .build()))
                .timeline(request.getTimeline())
                .budget(request.getBudget())
                .budgetCurrency(currency.toBudgetCurrency())
                .styleDescription(request.getStyleDescription())
                .styleReferenceUrl(request.getStyleReferenceUrl())
                .expectedUsers(request.getExpectedUsers())
                .contractType(request.getContractType())
                .nda(request.isNda())
                .build();
        Project saved = projectRegistrar.register(project, customer);

        // Upload and persist reference files (already validated)
        uploadReferences(saved, references);

        // delivered to ACTIVE admins after commit (US-47)
        eventPublisher.publishEvent(NotificationEvents.projectCreated(saved, customer.getId()));

        log.info("createProject - end");
        return toSummary(saved);
    }

    /**
     * Sets or revises the estimated price on a project (admin only). The estimate is then
     * waiting for the customer's confirmation; no invoice is issued until the customer confirms.
     *
     * @param projectId the project ID
     * @param request   the price to set
     * @return updated project summary
     */
    @Override
    @Transactional
    public ProjectSummaryResponse setPrice(UUID projectId, SetPriceRequest request) {
        log.info("setPrice - start");
        // US-40: days first, then the existing price checks and step guards; nothing is saved on error
        int developmentDays = DevelopmentDays.parse(request.getDevelopmentDays());
        validatePriceRange(request.getPrice());
        User admin = getCurrentUser();
        // BUG-025: lock + reload before the step guards, so a concurrent customer confirmation is either
        // seen here (-> PRICE_ALREADY_CONFIRMED) or waits and then confirms the new price; never both
        Project project = findProjectForUpdate(projectId);
        ProjectStatusPolicy.requireActive(project);
        ContractModelRules.requireFixedPrice(project);
        BudgetCurrency currency = ProjectMoney.currencyOf(project);
        // whole VND only (US-32): checked on the raw value, before it is rounded to the column scale
        ProjectMoney.requireAllowedDecimals(request.getPrice(), currency);
        if (project.getStep() != null && project.getStep().isPriceLocked()) {
            throw new AppException(ErrorCode.PRICE_ALREADY_CONFIRMED);
        }
        ProjectStep previousStep = project.getStep();
        BigDecimal previousPrice = project.getPrice();
        Integer previousDays = project.getDevelopmentDays();
        projectStateMachine.transition(project, PRICE_EDITABLE_STEPS, ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        boolean isRevision = previousPrice != null;
        BigDecimal price = request.getPrice().setScale(2, RoundingMode.HALF_UP);
        boolean unchangedReSave = isUnchangedPriceReSave(previousStep, previousPrice, previousDays, price,
                developmentDays);
        project.setPrice(price);
        // saved with the price in the same tx; a re-estimate overwrites the previous value
        project.setDevelopmentDays(developmentDays);
        Project saved = projectRepository.save(project);
        projectActivityService.record(saved, admin,
                (isRevision ? "Revised the project cost estimate to " : "Estimated the project cost at ")
                + ActivityText.money(price, currency)
                + " with " + developmentDays + " development days");
        // delivered to the owner after commit; waits for the customer's confirmation (US-46). A no-op re-save
        // (already waiting for confirmation, same price and days) notifies nobody (SD-epic-5 §3 C1 rule)
        if (unchangedReSave) {
            log.info("setPrice - unchanged re-save, no PRICE_ESTIMATED event: projectId={}", saved.getId());
        } else {
            eventPublisher.publishEvent(NotificationEvents.priceEstimated(saved, price, developmentDays, isRevision,
                    admin.getId()));
        }
        log.info("setPrice - end");
        return toSummary(saved);
    }

    /**
     * Whether a price save repeats the estimate the customer is already looking at: the project was already
     * {@code CONFIRM_PRICE_WAITING_CONFIRMATION} and both the price (compared by value) and the development days
     * are unchanged (SD-epic-5 §3, C1 no-op re-save rule).
     *
     * @param previousStep    the step before this save
     * @param previousPrice   the price before this save; null when never priced
     * @param previousDays    the development days before this save; may be null
     * @param newPrice        the new price (scale 2)
     * @param newDays         the new development days
     * @return true when no {@code PRICE_ESTIMATED} event must be published
     * @author Claude Code
     */
    static boolean isUnchangedPriceReSave(ProjectStep previousStep, BigDecimal previousPrice, Integer previousDays,
                                          BigDecimal newPrice, int newDays) {
        return previousStep == ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION
                && previousPrice != null
                && previousPrice.compareTo(newPrice) == 0
                && previousDays != null
                && previousDays == newDays;
    }

    /**
     * Records the customer's response to the admin's price estimate (customer only).
     * {@code CONFIRMED} locks the price, issues the 50% deposit invoice and moves the project to
     * {@code CONFIRM_CONTRACT_GENERATING}; the contract is generated right after commit (the returned
     * detail therefore still shows {@code CONFIRM_CONTRACT_GENERATING}). {@code RE_ESTIMATE}
     * sends it back to the admin for revision. A continuous project (US-137) confirms its rate per story point instead:
     * the request must carry the stored rate, and no deposit invoice is issued.
     *
     * @param projectId the project ID
     * @param request   the new status (CONFIRMED or RE_ESTIMATE)
     * @return updated project detail response
     */
    @Override
    @Transactional
    public ProjectDetailResponse submitPriceDecision(UUID projectId, PriceConfirmationRequest request) {
        log.info("submitPriceDecision - start");
        PriceDecision decision = request.getStatus();
        if (decision == null) {
            throw new AppException(ErrorCode.INVALID_PRICE_CONFIRMATION_STATUS);
        }
        User customer = getCurrentUser();
        // The loser of a race (customer double click, admin re-price) sees the new step -> 409.
        Project project = findProjectForUpdate(projectId);
        ProjectStatusPolicy.requireActive(project);
        if (project.getStep() != ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION) {
            throw new AppException(ErrorCode.PRICE_NOT_AWAITING_CONFIRMATION);
        }
        boolean confirmed = decision == PriceDecision.CONFIRMED;
        boolean continuous = project.isContinuous();
        if (confirmed && continuous) {
            PointRates.requireCurrent(project, request.getPointRate());
        }
        projectStateMachine.transition(project, ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION,
                confirmed ? ProjectStep.CONFIRM_PRICE_CONFIRMED : ProjectStep.CONFIRM_PRICE_RE_ESTIMATE);
        if (confirmed) {
            // CONFIRM_PRICE_CONFIRMED is transient: commit straight to CONTRACT_GENERATING (SD-epic-3 §5.1)
            projectStateMachine.transition(project, ProjectStep.CONFIRM_PRICE_CONFIRMED,
                    ProjectStep.CONFIRM_CONTRACT_GENERATING);
        }
        Project saved = projectRepository.save(project);
        if (confirmed) {
            if (!continuous) {
                createDepositInvoice(saved, saved.getPrice());
            }
            // generated after commit by ContractGenerationListener; a failure never rolls back this confirmation
            eventPublisher.publishEvent(new ContractGenerationRequestedEvent(saved.getId()));
        }
        projectActivityService.record(saved, customer, priceDecisionActivity(saved, confirmed));
        // delivered to ACTIVE admins after commit (US-47)
        eventPublisher.publishEvent(continuous
                ? NotificationEvents.pointRateDecision(saved, confirmed, customer.getId())
                : NotificationEvents.priceDecision(saved, confirmed, customer.getId()));
        ProjectDetailResponse response = buildDetail(saved);
        log.info("submitPriceDecision - end");
        return response;
    }

    /** Activity text of the customer's answer to the price, or to the rate per story point (US-137). */
    private static String priceDecisionActivity(Project project, boolean confirmed) {
        if (project.isContinuous()) {
            return (confirmed ? "Confirmed the rate of " : "Requested a re-estimate of the rate of ")
                    + ActivityText.money(project.getPointRate(), project.getBudgetCurrency())
                    + " per story point";
        }
        return (confirmed ? "Confirmed the price estimate of " : "Requested a re-estimate of the price ")
                + ActivityText.money(project.getPrice(), project.getBudgetCurrency());
    }

    /**
     * Advances an ACTIVE project to the next stage (admin only). BUILD -> HANDOVER also issues the final balance
     * invoice in the same transaction when a balance is due (US-122).
     *
     * @param projectId the project ID
     * @return updated project summary
     */
    @Override
    @Transactional
    public ProjectSummaryResponse advanceStage(UUID projectId) {
        log.info("advanceStage - start");
        User admin = getCurrentUser();
        Project project = findProjectForUpdate(projectId);
        ProjectStatusPolicy.requireActive(project);
        ProjectStep next = projectStateMachine.advanceStage(project);
        Project saved = projectRepository.save(project);
        // readable stage name, not the enum (BUG-157); rows stored before keep "Stage advanced to HANDOVER"
        projectActivityService.record(saved, admin, "Stage advanced to " + ActivityText.stage(next.getStage()));
        // only HANDOVER is notified; BUILD is covered by the Orivo-signed event (US-46)
        if (next == ProjectStep.HANDOVER) {
            eventPublisher.publishEvent(NotificationEvents.stageAdvanced(saved, next, admin.getId()));
            projectBalanceInvoiceService.issueAtHandover(saved);
        }
        log.info("advanceStage - end");
        return toSummary(saved);
    }

    /**
     * Assigns a new lead to the project (admin only). The lead must have role ADMIN,
     * otherwise {@code INVALID_LEAD} (400) and the project is unchanged.
     *
     * @param projectId the project ID
     * @param request   the assign lead request containing the lead's user ID
     * @return updated project summary
     */
    @Override
    @Transactional
    public ProjectSummaryResponse assignLead(UUID projectId, AssignLeadRequest request) {
        log.info("assignLead - start");
        User admin = getCurrentUser();
        // every row write rewrites step/price too: lock + reload so a stale copy never overwrites them (BUG-025)
        Project project = findProjectForUpdate(projectId);
        // allowed while paused (US-124)
        ProjectStatusPolicy.requireNotCancelled(project);
        User lead = userRepository.findById(request.getLeadId())
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        // US-14: only admins may be assigned; checked on assignment only, existing non-admin leads stay as-is
        if (lead.getRole() != Role.ADMIN) {
            log.warn("assignLead - rejected non-admin lead userId={} projectId={}", lead.getId(), projectId);
            throw new AppException(ErrorCode.INVALID_LEAD);
        }
        project.setLead(lead);
        Project saved = projectRepository.save(project);
        projectActivityService.record(saved, admin, "Lead assigned: " + lead.getFullName());
        log.info("assignLead - end");
        return toSummary(saved);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ProjectReferenceResponse> getProjectReferences(UUID projectId) {
        log.info("getProjectReferences - start");
        Project project = findProjectById(projectId);
        List<ProjectReferenceResponse> result = projectReferenceRepository
                .findByProject(project)
                .stream()
                .map(ref -> toReferenceLinkResponse(project, ref))
                .toList();
        log.info("getProjectReferences - end");
        return result;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ProjectReferenceResponse getProjectReference(UUID projectId, UUID referenceId) {
        log.info("getProjectReference - start");
        Project project = findProjectById(projectId);
        ProjectReference ref = projectReferenceRepository
                .findByIdAndProject(referenceId, project)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_REFERENCE_NOT_FOUND));
        ProjectReferenceResponse result = toReferenceContentResponse(ref);
        log.info("getProjectReference - end");
        return result;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public List<ProjectReferenceResponse> addProjectReferences(UUID projectId, List<MultipartFile> files) {
        log.info("addProjectReferences - start");
        if (!hasNonEmptyFile(files)) {
            throw new AppException(ErrorCode.NO_FILES_PROVIDED);
        }
        // BUG-078: an empty part next to real files is rejected too, before anything is loaded or stored
        rejectEmptyParts(files);
        User user = getCurrentUser();
        Project project = findProjectById(projectId);
        // the project row is not written: a shared lock is enough to make a pause or cancel wait (US-124)
        entityManager.refresh(project, LockModeType.PESSIMISTIC_READ);
        ProjectStatusPolicy.requireEditable(project);
        List<ProjectReference> saved = uploadReferences(project, validateReferences(files));
        projectActivityService.record(project, user, saved.size() + " reference file(s) added");
        List<ProjectReferenceResponse> result = saved.stream()
                .map(ref -> toReferenceLinkResponse(project, ref))
                .toList();
        log.info("addProjectReferences - end");
        return result;
    }

    /**
     * Returns all projects in the system (admin only).
     *
     * @return list of all project summaries
     */
    @Override
    public List<ProjectSummaryResponse> getAllProjects() {
        return getAllProjects(null);
    }

    /**
     * Returns the projects in the given stage, or all projects when {@code stage} is null (US-31).
     * Ordering and mapping are the same as the unfiltered list.
     *
     * @param stage optional stage filter; null means no filter
     * @return list of matching project summaries
     */
    @Override
    public List<ProjectSummaryResponse> getAllProjects(ProjectStage stage) {
        log.info("getAllProjects - start, stage={}", stage);
        List<Project> projects = stage == null
                ? projectRepository.findAll()
                : projectRepository.findAllByStepIn(stage.steps());
        List<ProjectSummaryResponse> result = toSummaries(projects);
        log.info("getAllProjects - end, count={}", result.size());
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
    public ProjectDetailResponse updateProjectLinks(UUID projectId, ProjectLinks request) {
        log.info("updateProjectLinks - start");
        User user = getCurrentUser();
        // every row write rewrites step/price too: lock + reload so a stale copy never overwrites them (BUG-025)
        Project project = findProjectForUpdate(projectId);
        ProjectStatusPolicy.requireEditable(project);
        applyLinks(project, request);
        Project saved = projectRepository.save(project);
        projectActivityService.record(saved, user, "Project links updated");
        List<ProjectReferenceResponse> references = projectReferenceRepository
                .findByProject(saved)
                .stream()
                .map(ref -> toReferenceLinkResponse(saved, ref))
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

    /**
     * Partially updates a project's data (admin only). Null fields in the request are ignored; an explicit
     * blank value clears an optional field (BUG-021, see {@link UpdateProjectRequest}).
     * Once the contract data is locked (US-40) a differing contract field rejects the whole request with
     * {@code CONTRACT_DATA_LOCKED}; values equal to the stored ones and non-contract fields are accepted.
     * The status is not changed here (US-123): a different value rejects the request with
     * {@code STATUS_NOT_CHANGEABLE}.
     *
     * @param projectId the project ID
     * @param request   the fields to change
     * @return updated project detail response
     */
    @Override
    @Transactional
    public ProjectDetailResponse updateProject(UUID projectId, UpdateProjectRequest request) {
        log.info("updateProject - start");
        ContractModelRules.requireAvailable(request.getContractType());
        String userPosition = ProjectEntityFields.normalizeUserPosition(request.getEntityUserPosition());
        // Validate the spec lists before anything is loaded or changed: on error nothing is saved (US-34)
        ProjectSpecs.Normalized specs = ProjectSpecs.normalize(request.getFeatureSpecs(), request.getNonFunctional());
        List<String> features = request.getFeatures() != null ? ProjectSpecs.normalizeFeatures(request.getFeatures()) : null;
        User admin = getCurrentUser();
        // Lock the row and reload it so the contract-data lock below sees the current step even when the
        // customer confirms the price concurrently (same pattern as submitPriceDecision).
        Project project = findProjectForUpdate(projectId);
        ProjectStatusPolicy.requireEditable(project);
        // the currency is fixed at creation (US-32): reject a different value before anything changes
        ProjectMoney.requireUnchangedCurrency(project, request.getBudgetCurrency());
        // only ProjectLifecycleService changes the status (US-123); the stored value may be sent back
        if (request.getStatus() != null && request.getStatus() != project.getStatus()) {
            log.warn("updateProject - rejected status change: project={}", projectId);
            throw new AppException(ErrorCode.STATUS_NOT_CHANGEABLE);
        }
        // the model decides pricing, billing and the contract: fixed after requirement analysis (US-137)
        ContractModelRules.requireChangeable(project, request.getContractType());
        // contract data is frozen once the price is confirmed (US-40): any differing value rejects the request
        ContractDataLock.requireUnchanged(project, request, userPosition, features, specs);
        Map<String, String> before = ProjectChangeTracker.snapshot(project);
        applyEntityInfo(project, request, userPosition);
        applyProjectInfo(project, request, features);
        applyLinksAndDueDate(project, request);
        List<ActivityFieldChange> specChanges = applySpecs(project, specs);
        Project saved = projectRepository.save(project);
        List<ActivityFieldChange> changes = new ArrayList<>(ProjectChangeTracker.changesSince(before, saved));
        changes.addAll(specChanges);
        if (!changes.isEmpty()) {
            projectActivityService.record(saved, admin, "Project details updated", changes);
        }
        ProjectDetailResponse response = buildDetail(saved);
        log.info("updateProject - end");
        return response;
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    /**
     * Applies the entity fields of {@code request} to the project's entity JSON. Null = keep; a blank text value
     * or {@code entityType: ""} clears the stored value (BUG-021). {@code userPosition} is the already-normalised
     * position (a blank request value was normalised to null and clears it). The position is dropped when the
     * resulting type is {@code individual}; when the request touches the type or address, a non-individual type
     * requires an address (400 {@code VALIDATION_ERROR}, field {@code entityAddress}).
     */
    private void applyEntityInfo(Project project, UpdateProjectRequest request, String userPosition) {
        if (!hasEntityChanges(request)) return;
        ProjectEntityInfo current = project.getEntity() != null ? project.getEntity() : new ProjectEntityInfo();
        // merge(empty) returns a fresh copy, so Hibernate detects the JSON column as dirty
        ProjectEntityInfo merged = current.merge(new ProjectEntityInfo());
        if (request.isEntityTypeCleared()) {
            merged.setType(null);
        } else if (request.getEntityType() != null) {
            merged.setType(request.getEntityType());
        }
        merged.setName(ClearableText.apply(request.getEntityName(), merged.getName()));
        merged.setPhone(ClearableText.apply(request.getEntityPhone(), merged.getPhone()));
        merged.setEmail(ClearableText.apply(request.getEntityEmail(), merged.getEmail()));
        merged.setAddress(ClearableText.apply(request.getEntityAddress(), merged.getAddress()));
        merged.setTaxId(ClearableText.apply(request.getEntityTaxId(), merged.getTaxId()));
        merged.setTimezone(ClearableText.apply(request.getEntityTimezone(), merged.getTimezone()));
        if (request.getEntityUserPosition() != null) merged.setUserPosition(userPosition);
        // an individual has no representative position (bug fix 2026-12-19); only when type/position is sent
        if (request.getEntityType() != null || request.getEntityUserPosition() != null) {
            merged.setUserPosition(ProjectEntityFields.positionForType(merged.getType(), merged.getUserPosition()));
        }
        // a non-individual entity needs an address; checked only when the request touches the type or address,
        // so editing other fields of an older project without an address still works
        if (request.isEntityTypeCleared() || request.getEntityType() != null || request.getEntityAddress() != null) {
            ProjectEntityFields.requireAddressForType(merged.getType(), merged.getAddress());
        }
        project.setEntity(toEntityInfo(merged));
    }

    /** True when the request sends (or clears) at least one entity field. */
    private static boolean hasEntityChanges(UpdateProjectRequest request) {
        return request.isEntityTypeCleared() || request.getEntityType() != null
                || request.getEntityName() != null || request.getEntityPhone() != null
                || request.getEntityEmail() != null || request.getEntityAddress() != null
                || request.getEntityTaxId() != null || request.getEntityTimezone() != null
                || request.getEntityUserPosition() != null;
    }

    /**
     * Replaces the feature specifications / non-functional requirements that were sent (a null list keeps the
     * stored one). Always assigns a new list instance so Hibernate detects the JSON column as dirty.
     *
     * @return one activity change per list whose content changed (old/new entry counts)
     */
    private List<ActivityFieldChange> applySpecs(Project project, ProjectSpecs.Normalized specs) {
        List<ActivityFieldChange> changes = new ArrayList<>();
        if (specs.featureSpecs() != null) {
            List<FeatureSpec> current = project.getFeatureSpecs();
            if (!specs.featureSpecs().equals(current)) {
                changes.add(new ActivityFieldChange(ProjectSpecs.FEATURE_SPECS_FIELD,
                        entryCount(current), entryCount(specs.featureSpecs())));
            }
            project.setFeatureSpecs(new ArrayList<>(specs.featureSpecs()));
        }
        if (specs.nonFunctional() != null) {
            List<NonFunctionalRequirement> current = project.getNonFunctional();
            if (!specs.nonFunctional().equals(current)) {
                changes.add(new ActivityFieldChange(ProjectSpecs.NON_FUNCTIONAL_FIELD,
                        entryCount(current), entryCount(specs.nonFunctional())));
            }
            project.setNonFunctional(new ArrayList<>(specs.nonFunctional()));
        }
        return changes;
    }

    /** Display value of a spec list in the activity feed, e.g. "3 entries". */
    private static String entryCount(List<?> list) {
        int size = list == null ? 0 : list.size();
        return size + (size == 1 ? " entry" : " entries");
    }

    /** Returns a never-null copy of a stored spec list (legacy/in-memory projects may hold null). */
    private static <T> List<T> listOrEmpty(List<T> list) {
        return list != null ? list : new ArrayList<>();
    }

    /** Returns {@code info}, or null when it holds no value so the JSON column stays null. */
    private ProjectEntityInfo toEntityInfo(ProjectEntityInfo info) {
        return info.isEmpty() ? null : info;
    }

    /** Applies the general/detail fields; {@code features} is the already-normalised list (null = not sent). */
    private void applyProjectInfo(Project project, UpdateProjectRequest request, List<String> features) {
        if (request.getName() != null) project.setName(request.getName().trim());
        if (request.getType() != null) project.setType(request.getType());
        // optional fields: null keeps, blank text / "" clears (BUG-021)
        project.setDescription(ClearableText.apply(request.getDescription(), project.getDescription()));
        if (request.isTimelineCleared()) {
            project.setTimeline(null);
        } else if (request.getTimeline() != null) {
            project.setTimeline(request.getTimeline());
        }
        if (request.isBudgetCleared()) {
            project.setBudget(null);
        } else if (request.getBudget() != null) {
            project.setBudget(request.getBudget());
        }
        project.setCurrentWebsiteUrl(ClearableText.apply(request.getCurrentWebsiteUrl(), project.getCurrentWebsiteUrl()));
        project.setStyleDescription(ClearableText.apply(request.getStyleDescription(), project.getStyleDescription()));
        project.setStyleReferenceUrl(ClearableText.apply(request.getStyleReferenceUrl(), project.getStyleReferenceUrl()));
        project.setExpectedUsers(ClearableText.apply(request.getExpectedUsers(), project.getExpectedUsers()));
        if (request.getContractType() != null) project.setContractType(request.getContractType());
        if (request.getNda() != null) project.setNda(request.getNda());
        if (features != null) project.setFeatures(features);
    }

    private void applyLinks(Project project, ProjectLinks changes) {
        if (changes == null) return;
        ProjectLinks current = project.getLinks() != null ? project.getLinks() : new ProjectLinks();
        // Assign a new instance so Hibernate detects the JSON column as dirty
        project.setLinks(current.merge(changes));
    }

    private void applyLinksAndDueDate(Project project, UpdateProjectRequest request) {
        applyLinks(project, request.getLinks());
        if (request.isDueDateCleared()) {
            project.setDueDate(null);
        } else if (request.getDueDate() != null) {
            project.setDueDate(request.getDueDate());
        }
    }

    /**
     * Validates every non-empty part (size, then content type by magic bytes) before anything is stored
     * (US-12). Any empty (0-byte) part -> {@code NO_FILES_PROVIDED} (BUG-078); null entries are skipped.
     */
    private List<ValidatedReference> validateReferences(List<MultipartFile> files) {
        if (files == null) {
            return List.of();
        }
        rejectEmptyParts(files);
        return files.stream()
                .filter(Objects::nonNull)
                .map(this::validateFile)
                .toList();
    }

    /**
     * Rejects a request carrying an empty (0-byte) uploaded part with {@code NO_FILES_PROVIDED} (BUG-078,
     * same rule as avatars). Null entries are ignored; a null list passes (references are optional on create).
     */
    static void rejectEmptyParts(List<MultipartFile> files) {
        if (files != null && files.stream().anyMatch(file -> file != null && file.isEmpty())) {
            log.warn("rejectEmptyParts - rejected an empty uploaded part");
            throw new AppException(ErrorCode.NO_FILES_PROVIDED);
        }
    }

    private List<ProjectReference> uploadReferences(Project project, List<ValidatedReference> references) {
        List<ProjectReference> saved = new ArrayList<>();
        for (ValidatedReference reference : references) {
            MultipartFile file = reference.file();
            FileTypeSniffer.DetectedType type = reference.type();
            try {
                // key extension and stored content type come from the detected type, never from the client
                String key = storageService.uploadWithKey(file,
                        StorageKeys.projectReference(project.getId(), type.extension()), type.mimeType());
                ProjectReference ref = ProjectReference.builder()
                        .project(project)
                        .name(FileNames.sanitize(file.getOriginalFilename()))
                        .kind(resolveKind(type))
                        .fileSize(formatFileSize(file.getSize()))
                        .url(key)
                        .build();
                saved.add(projectReferenceRepository.save(ref));
            } catch (IOException e) {
                log.error("uploadReferences - failed to upload a reference file of project {}", project.getId(), e);
                throw new AppException(ErrorCode.FILE_UPLOAD_FAILED);
            }
        }
        return saved;
    }

    /**
     * True if at least one part carries content; a request with only empty parts (0 bytes,
     * e.g. an empty file input) counts as "no files" (BUG-019).
     */
    static boolean hasNonEmptyFile(List<MultipartFile> files) {
        return files != null && files.stream().anyMatch(file -> file != null && !file.isEmpty());
    }

    /**
     * Size first ({@code FILE_TOO_LARGE}), then content (US-12): the type detected from the magic bytes must be
     * PNG/JPEG/PDF and equal the declared {@code Content-Type} ({@code image/jpg} = {@code image/jpeg}); a
     * mismatch in either direction (e.g. JPEG bytes declared {@code image/png}, TC-US12-015) is rejected with
     * {@code INVALID_FILE_TYPE}.
     */
    private ValidatedReference validateFile(MultipartFile file) {
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new AppException(ErrorCode.FILE_TOO_LARGE);
        }
        FileTypeSniffer.DetectedType detected = detectType(file);
        if (detected == null || !ALLOWED_REFERENCE_TYPES.contains(detected)
                || !FileTypeSniffer.matchesDeclared(file.getContentType(), detected)) {
            log.warn("validateFile - rejected reference: detected={}", detected);
            throw new AppException(ErrorCode.INVALID_FILE_TYPE);
        }
        return new ValidatedReference(file, detected);
    }

    private FileTypeSniffer.DetectedType detectType(MultipartFile file) {
        try {
            return FileTypeSniffer.detect(file).orElse(null);
        } catch (IOException e) {
            log.error("detectType - failed to read an uploaded part", e);
            throw new AppException(ErrorCode.FILE_UPLOAD_FAILED);
        }
    }

    private String resolveKind(FileTypeSniffer.DetectedType type) {
        return type == FileTypeSniffer.DetectedType.PDF ? "pdf" : "image";
    }

    /** An uploaded part that passed {@link #validateFile} together with its detected type. */
    private record ValidatedReference(MultipartFile file, FileTypeSniffer.DetectedType type) {
    }

    private String formatFileSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024));
    }

    /**
     * Issues the 50% deposit invoice in the project currency: whole VND (HALF_UP) or 2 decimals for USD;
     * the balance is {@code price - deposit} ({@link ProjectMoney#balanceOf}).
     */
    private void createDepositInvoice(Project project, BigDecimal price) {
        // at most one deposit per project (BUG-025); the caller holds the project row lock, so this check
        // cannot race with another confirmation of the same project. CR deposit invoices (US-30) do not count.
        if (invoiceRepository.existsByProjectIdAndKindAndChangeRequestIsNull(project.getId(), InvoiceKind.DEPOSIT)) {
            log.warn("createDepositInvoice - project {} already has a DEPOSIT invoice, none created", project.getId());
            return;
        }
        BigDecimal depositAmount = ProjectMoney.depositOf(price, project.getBudgetCurrency());
        // atomic per-year counter, never count()+1: concurrent confirmations must not collide (BUG-020)
        String invoiceNumber = invoiceNumberAllocator.next();
        Invoice invoice = Invoice.builder()
                .invoiceNumber(invoiceNumber)
                .project(project)
                .kind(InvoiceKind.DEPOSIT)
                .amount(depositAmount)
                .status(InvoiceStatus.PENDING)
                .dueAt(AppTime.nowUtc(clock).plusDays(DEPOSIT_DUE_DAYS))
                .build();
        invoiceRepository.save(invoice);
        // delivered to the owner after commit, only when an invoice was really created (US-46); persist assigns
        // the id on this instance
        eventPublisher.publishEvent(NotificationEvents.invoiceCreated(invoice, project));
    }

    /**
     * Validates a price before it is stored in {@code projects.price DECIMAL(12,2)}: the value is
     * rounded to 2 decimals (HALF_UP, as stored) and must be greater than 0 (BUG-006) and not exceed
     * {@code 9999999999.99}.
     *
     * @param price the requested price
     * @throws AppException {@code PRICE_NOT_POSITIVE} if the price is null or rounds to 0.00 or less;
     *                      {@code PRICE_OUT_OF_RANGE} if it exceeds the column range
     */
    void validatePriceRange(BigDecimal price) {
        if (price == null) {
            throw new AppException(ErrorCode.PRICE_NOT_POSITIVE);
        }
        BigDecimal rounded = price.setScale(2, RoundingMode.HALF_UP);
        if (rounded.signum() <= 0) {
            throw new AppException(ErrorCode.PRICE_NOT_POSITIVE);
        }
        if (rounded.compareTo(MAX_PRICE) > 0) {
            throw new AppException(ErrorCode.PRICE_OUT_OF_RANGE);
        }
    }

    private Project findProjectById(UUID id) {
        return projectRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_NOT_FOUND));
    }

    /**
     * Loads the project, takes its row lock and reloads its state. Use it in every method that writes the
     * project row: the entity may already be cached (open-in-view, {@code @PreAuthorize}), where a plain
     * {@code SELECT ... FOR UPDATE} would keep stale state, and Hibernate writes all columns, so a stale copy
     * would overwrite a concurrent step/price change (BUG-025).
     *
     * @param id the project ID
     * @return the locked, fresh project
     * @throws AppException {@code PROJECT_NOT_FOUND} if the project does not exist
     */
    private Project findProjectForUpdate(UUID id) {
        Project project = findProjectById(id);
        entityManager.refresh(project, LockModeType.PESSIMISTIC_WRITE);
        return project;
    }

    private ProjectSummaryResponse toSummary(Project project) {
        return toSummaries(List.of(project)).getFirst();
    }

    /** Maps projects in order; the billing of all continuous ones comes from one grouped query (US-141). */
    private List<ProjectSummaryResponse> toSummaries(List<Project> projects) {
        List<UUID> continuousIds = projects.stream().filter(Project::isContinuous).map(Project::getId).toList();
        Map<UUID, PeriodInvoiceTotals> totals = continuousIds.isEmpty() ? Map.of()
                : invoiceRepository.sumPeriodInvoicesByProject(continuousIds).stream()
                .collect(Collectors.toMap(PeriodInvoiceTotals::projectId, Function.identity()));
        return projects.stream()
                .map(project -> toSummary(project,
                        project.isContinuous() ? ProjectBilling.ofTotals(totals.get(project.getId())) : null))
                .toList();
    }

    private ProjectSummaryResponse toSummary(Project project, ProjectBillingResponse billing) {
        return ProjectSummaryResponse.builder()
                .id(project.getId())
                .code(project.getCode())
                .name(project.getName())
                .type(project.getType())
                .status(project.getStatus())
                .step(project.getStep())
                .progress(project.getStep().getStage().getProgress())
                .budget(project.getBudget())
                .currency(ProjectMoney.currencyOf(project))
                .country(project.getCountry())
                .contractType(project.getContractType())
                .price(project.getPrice())
                .pointRate(project.getPointRate())
                .billing(billing)
                .paid(project.getPaid())
                .crPaid(crPaidOf(project))
                .dueDate(project.getDueDate())
                .createdAt(AppTime.toInstant(project.getCreatedAt()))
                .leadName(project.getLead() != null ? project.getLead().getFullName() : null)
                .customerName(project.getCustomer().getFullName())
                .customerAvatarHue(project.getCustomer().getAvatarHue() != null ? project.getCustomer().getAvatarHue() : 0)
                .flag(resolveFlag(project, billing))
                .build();
    }

    /**
     * Computes the attention flag for a project, in priority order: overdue, then unpaid,
     * then REVIEW while at a {@code CONFIRM_*} step. Returns null if no completed/cancelled exclusion applies
     * and none of the conditions match.
     *
     * @param billing period invoice totals of a continuous project; null for Fixed Price
     */
    private ProjectFlag resolveFlag(Project project, ProjectBillingResponse billing) {
        if (project.getStatus() != ProjectStatus.ACTIVE) {
            return null;
        }
        if (project.getDueDate() != null && project.getDueDate().isBefore(AppTime.businessToday(clock))) {
            return ProjectFlag.OVERDUE;
        }
        // a continuous project owes only what was invoiced (US-141); Fixed Price looks at its own payments only: a paid
        // CR deposit (US-30) never clears UNPAID
        boolean unpaid = billing != null ? billing.outstandingAmount().signum() > 0
                : isPriceConfirmed(project) && ownPaidOf(project).signum() == 0;
        if (unpaid) {
            return ProjectFlag.UNPAID;
        }
        if (project.getStep().getStage() == ProjectStage.CONFIRM) {
            return ProjectFlag.REVIEW;
        }
        return null;
    }

    /**
     * CR share of {@code paid} (US-30), null read as 0.
     */
    private static BigDecimal crPaidOf(Project project) {
        return project.getCrPaid() != null ? project.getCrPaid() : BigDecimal.ZERO;
    }

    /**
     * The project's own paid amount = {@code paid - crPaid} (US-30, SD-epic-4 §2.1), null {@code paid} read as 0.
     */
    private static BigDecimal ownPaidOf(Project project) {
        BigDecimal paid = project.getPaid() != null ? project.getPaid() : BigDecimal.ZERO;
        return paid.subtract(crPaidOf(project));
    }

    /**
     * Price counts as confirmed from {@code CONFIRM_PRICE_CONFIRMED} onwards, incl. BUILD/HANDOVER (US-67).
     */
    private boolean isPriceConfirmed(Project project) {
        return project.getStep() != null && project.getStep().isPriceLocked();
    }

    private ProjectDetailResponse buildDetail(Project project) {
        List<ProjectReferenceResponse> references = projectReferenceRepository
                .findByProject(project)
                .stream()
                .map(ref -> toReferenceLinkResponse(project, ref))
                .toList();
        List<ProjectActivityResponse> activities = projectActivityRepository
                .findByProjectOrderByCreatedAtDesc(project)
                .stream()
                .limit(10)
                .map(this::toActivityResponse)
                .toList();
        return toDetail(project, references, activities);
    }

    private ProjectDetailResponse toDetail(Project project,
                                           List<ProjectReferenceResponse> references,
                                           List<ProjectActivityResponse> activities) {
        ProjectEntityInfo entity = project.getEntity() != null ? project.getEntity() : new ProjectEntityInfo();
        Contract contract = project.getId() != null
                ? contractRepository.findByProjectId(project.getId()).orElse(null) : null;
        boolean contractAvailable = contract != null && contract.getFileKey() != null
                && !contract.getFileKey().isBlank();
        // completion and balance are for admins (US-122, US-123), billing is for both (US-140); others cost no query
        boolean admin = CallerRole.isAdmin();
        List<Invoice> ownInvoices = admin || project.isContinuous()
                ? invoiceRepository.findByProjectIdAndChangeRequestIsNull(project.getId()) : null;
        ProjectBillingResponse billing = project.isContinuous() ? ProjectBilling.of(ownInvoices) : null;
        return ProjectDetailResponse.builder()
                .id(project.getId())
                .code(project.getCode())
                .name(project.getName())
                .type(project.getType())
                .status(project.getStatus())
                .statusInfo(toStatusInfo(project))
                .progress(project.getStep().getStage().getProgress())
                .budget(project.getBudget())
                .price(project.getPrice())
                .pointRate(project.getPointRate())
                .defaultPointRate(admin ? defaultPointRate(project) : null)
                .developmentDays(project.getDevelopmentDays())
                .paid(project.getPaid())
                .crPaid(crPaidOf(project))
                .dueDate(project.getDueDate())
                .createdAt(AppTime.toInstant(project.getCreatedAt()))
                .leadName(project.getLead() != null ? project.getLead().getFullName() : null)
                .customerName(project.getCustomer().getFullName())
                .customerAvatarHue(project.getCustomer().getAvatarHue() != null ? project.getCustomer().getAvatarHue() : 0)
                .flag(resolveFlag(project, billing))
                .description(project.getDescription())
                .features(project.getFeatures())
                .featureSpecs(listOrEmpty(project.getFeatureSpecs()))
                .nonFunctional(listOrEmpty(project.getNonFunctional()))
                .currentWebsiteUrl(project.getCurrentWebsiteUrl())
                .entityType(entity.getType())
                .entityName(entity.getName())
                .entityPhone(entity.getPhone())
                .entityEmail(entity.getEmail())
                .entityAddress(entity.getAddress())
                .entityTaxId(entity.getTaxId())
                .entityUserPosition(entity.getUserPosition())
                .entityTimezone(entity.getTimezone())
                .timeline(project.getTimeline())
                .budgetCurrency(project.getBudgetCurrency())
                .currency(ProjectMoney.currencyOf(project))
                .country(project.getCountry())
                .step(project.getStep())
                .contractAvailable(contractAvailable)
                .contractDataLocked(project.isContractDataLocked())
                .identityVerifiedAt(AppTime.toInstant(project.getIdentityVerifiedAt()))
                .identityVerification(admin ? toIdentityVerification(project) : null)
                .contract(ContractInfoResponse.from(contract))
                .completion(admin ? toCompletion(project, ownInvoices) : null)
                .projectBalance(admin && !project.isContinuous() ? toBalance(project, ownInvoices) : null)
                .billing(billing)
                .styleDescription(project.getStyleDescription())
                .styleReferenceUrl(project.getStyleReferenceUrl())
                .expectedUsers(project.getExpectedUsers())
                .contractType(project.getContractType())
                .nda(project.getNda())
                .links(project.getLinks())
                .references(references)
                .recentActivity(activities)
                .build();
    }

    /** Suggested first rate of a continuous project in its currency; null once a rate was sent. */
    private BigDecimal defaultPointRate(Project project) {
        if (!project.isContinuous() || project.getPointRate() != null) {
            return null;
        }
        return PaymentConversion.fromUsd(project.getBudgetCurrency(), paymentProperties.defaultPointRateUsd(),
                paymentProperties.usdVndRate()).orElse(null);
    }

    /** Admins only: the note must never reach a customer. */
    private static IdentityVerificationResponse toIdentityVerification(Project project) {
        return IdentityVerificationResponse.of(project.getIdentityVerificationMethod(),
                project.getIdentityVerificationNote(), project.getIdentityVerifiedBy(),
                project.getIdentityVerifiedAt());
    }

    private ProjectStatusInfoResponse toStatusInfo(Project project) {
        return projectStatusChangeRepository
                .findFirstByProjectIdAndToStatusOrderByChangedAtDesc(project.getId(), project.getStatus())
                .map(change -> new ProjectStatusInfoResponse(change.getReason(),
                        AppTime.toInstant(change.getChangedAt())))
                .orElse(null);
    }

    private static ProjectCompletionResponse toCompletion(Project project, List<Invoice> ownInvoices) {
        ProjectCompletionBlocker blocker = ProjectStatusPolicy.completionBlocker(project, ownInvoices).orElse(null);
        return new ProjectCompletionResponse(blocker == null, blocker);
    }

    private static ProjectBalanceResponse toBalance(Project project, List<Invoice> ownInvoices) {
        ProjectBalance balance = ProjectBalance.of(project.getPrice(), ownInvoices);
        return new ProjectBalanceResponse(balance.amount(), balance.issued());
    }

    private ProjectReferenceResponse toReferenceContentResponse(ProjectReference ref) {
        // url column stores the R2 object key; return the file content inline instead of an R2 URL
        String content = storageService.getObjectAsBase64(ref.getUrl());
        return ProjectReferenceResponse.builder()
                .id(ref.getId())
                .name(ref.getName())
                .kind(ref.getKind())
                .fileSize(ref.getFileSize())
                .content(content)
                .build();
    }

    private ProjectReferenceResponse toReferenceLinkResponse(Project project, ProjectReference ref) {
        // avoid leaking the R2 host; clients fetch the actual file content via the single-reference endpoint
        String url = "/api/projects/" + project.getId() + "/references/" + ref.getId();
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
                .changes(activity.getChanges())
                .createdAt(AppTime.toInstant(activity.getCreatedAt()))
                .build();
    }

    private User getCurrentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
    }
}
