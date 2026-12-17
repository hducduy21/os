package com.orivo.OS.service.impl;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.orivo.OS.dto.response.ProgressChangeRequestRef;
import com.orivo.OS.dto.response.ProgressError;
import com.orivo.OS.dto.response.ProjectProgressResponse;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectProgress;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.progress.ProgressDocument;
import com.orivo.OS.entity.progress.ProgressTask;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.ProgressValidationException;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.ProjectProgressRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.ChangeRequestMapper;
import com.orivo.OS.service.ProgressDocumentNormalizer;
import com.orivo.OS.service.ProgressDocumentValidator;
import com.orivo.OS.service.ProgressJsonReader;
import com.orivo.OS.service.ProjectProgressService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * {@link ProjectProgressService} implementation (US-62, SD-epic-6 §5.4). The file is checked (present, <= 2 MB),
 * parsed and validated before the project row lock; nothing is written when it is invalid. The project lock
 * serializes concurrent uploads (last one wins). Logs ids and counts only, never the content.
 *
 * @author Claude Code
 */
@Slf4j
@Service
public class ProjectProgressServiceImpl implements ProjectProgressService {

    /** Maximum progress file size: 2 MB. */
    static final long MAX_FILE_BYTES = 2L * 1024 * 1024;
    /** Classpath location of the sample file. */
    static final String SAMPLE_RESOURCE = "progress/progress-sample.json";
    /** Attachment name of the sample file. */
    static final String SAMPLE_FILE_NAME = "progress-sample.json";
    /** Activity text of a successful upload. */
    static final String ACTIVITY_UPLOADED = "Progress data uploaded";

    /** Export writer: pretty printed, null fields omitted (the export re-passes validation). */
    private static final ObjectMapper EXPORT_MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .setSerializationInclusion(JsonInclude.Include.NON_NULL);

    private final ProjectRepository projectRepository;
    private final ProjectProgressRepository progressRepository;
    private final UserRepository userRepository;
    private final ProjectActivityService projectActivityService;
    private final ProgressJsonReader jsonReader;
    private final ProgressDocumentValidator validator;
    private final ProgressDocumentNormalizer normalizer;
    /** CRs of the project for the {@code crCode} check and the live CR labels (US-66); null = no CR support. */
    private final ChangeRequestRepository changeRequestRepository;

    /**
     * Creates the service.
     *
     * @param projectRepository       projects
     * @param progressRepository      progress rows
     * @param userRepository          users (activity actor)
     * @param projectActivityService  activity log
     * @param jsonReader              strict JSON reader
     * @param validator               schema validator
     * @param normalizer              document normalizer
     * @param changeRequestRepository CRs of the project (US-66)
     */
    @Autowired
    public ProjectProgressServiceImpl(ProjectRepository projectRepository,
                                      ProjectProgressRepository progressRepository,
                                      UserRepository userRepository,
                                      ProjectActivityService projectActivityService,
                                      ProgressJsonReader jsonReader,
                                      ProgressDocumentValidator validator,
                                      ProgressDocumentNormalizer normalizer,
                                      ChangeRequestRepository changeRequestRepository) {
        this.projectRepository = projectRepository;
        this.progressRepository = progressRepository;
        this.userRepository = userRepository;
        this.projectActivityService = projectActivityService;
        this.jsonReader = jsonReader;
        this.validator = validator;
        this.normalizer = normalizer;
        this.changeRequestRepository = changeRequestRepository;
    }

    /**
     * Creates the service without Change Request support (US-62 behaviour: no {@code crCode} project check, empty
     * {@code changeRequests}). Kept for existing callers/tests.
     *
     * @param projectRepository      projects
     * @param progressRepository     progress rows
     * @param userRepository         users (activity actor)
     * @param projectActivityService activity log
     * @param jsonReader             strict JSON reader
     * @param validator              schema validator
     * @param normalizer             document normalizer
     * @deprecated use the constructor with the {@link ChangeRequestRepository}
     */
    @Deprecated
    public ProjectProgressServiceImpl(ProjectRepository projectRepository,
                                      ProjectProgressRepository progressRepository,
                                      UserRepository userRepository,
                                      ProjectActivityService projectActivityService,
                                      ProgressJsonReader jsonReader,
                                      ProgressDocumentValidator validator,
                                      ProgressDocumentNormalizer normalizer) {
        this(projectRepository, progressRepository, userRepository, projectActivityService, jsonReader, validator,
                normalizer, null);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public ProjectProgressResponse upload(UUID projectId, MultipartFile file, UUID adminId) {
        log.info("upload - start: project={}", projectId);
        byte[] bytes = readFile(file);
        JsonNode root = jsonReader.read(bytes);
        // US-66: crCode must name a CR of this project (any status); CRs are never deleted, so a read without the
        // project lock is enough. Unknown project -> no codes; the 404 below still applies to a document without CRs.
        List<ProgressError> errors = validator.validate(root, projectCrCodes(projectId));
        if (!errors.isEmpty()) {
            log.info("upload - end: project={} rejected with {} error(s)", projectId, errors.size());
            throw new ProgressValidationException(errors);
        }
        ProgressDocument document = normalizer.normalize(root);

        Project project = projectRepository.findByIdForUpdate(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_NOT_FOUND));
        if (project.getStatus() == ProjectStatus.CANCELLED) {
            throw new AppException(ErrorCode.PROJECT_CANCELLED);
        }

        LocalDateTime now = AppTime.nowUtc();
        ProjectProgress progress = progressRepository.findById(projectId)
                .orElseGet(() -> ProjectProgress.builder().projectId(projectId).createdAt(now).build());
        progress.setSchemaVersion(document.schemaVersion());
        progress.setData(document);
        progress.setSizeBytes(bytes.length);
        progress.setUploadedBy(adminId);
        progress.setUploadedAt(now);
        ProjectProgress saved = progressRepository.save(progress);
        projectActivityService.record(project, userRepository.getReferenceById(adminId), ACTIVITY_UPLOADED);

        log.info("upload - end: project={} tasks={} epics={} bytes={}", projectId, taskCount(document),
                document.epics().size(), bytes.length);
        return toResponse(saved, referencedChangeRequests(projectId, document));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public ProjectProgressResponse get(UUID projectId) {
        log.info("get - start: project={}", projectId);
        if (!projectRepository.existsById(projectId)) {
            throw new AppException(ErrorCode.PROJECT_NOT_FOUND);
        }
        ProjectProgressResponse response = progressRepository.findById(projectId)
                .map(progress -> toResponse(progress, referencedChangeRequests(projectId, progress.getData())))
                .orElse(null);
        log.info("get - end: project={} hasData={}", projectId, response != null);
        return response;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public ProgressFile export(UUID projectId) {
        log.info("export - start: project={}", projectId);
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_NOT_FOUND));
        ProjectProgress progress = progressRepository.findById(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.PROGRESS_NOT_FOUND));
        byte[] content;
        try {
            content = EXPORT_MAPPER.writeValueAsBytes(progress.getData());
        } catch (JsonProcessingException e) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, e);
        }
        String code = project.getCode() != null ? project.getCode() : project.getId().toString();
        log.info("export - end: project={} bytes={}", projectId, content.length);
        return new ProgressFile(code + "-progress.json", content);
    }

    /** {@inheritDoc} */
    @Override
    public ProgressFile sample() {
        log.info("sample - start");
        try (InputStream in = new ClassPathResource(SAMPLE_RESOURCE).getInputStream()) {
            byte[] content = in.readAllBytes();
            log.info("sample - end: bytes={}", content.length);
            return new ProgressFile(SAMPLE_FILE_NAME, content);
        } catch (IOException e) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, e);
        }
    }

    // -------------------------------------------------------------------------

    private static byte[] readFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new AppException(ErrorCode.NO_FILES_PROVIDED);
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new AppException(ErrorCode.FILE_TOO_LARGE, "The progress file must not exceed 2 MB");
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new AppException(ErrorCode.FILE_UPLOAD_FAILED, e);
        }
    }

    private static int taskCount(ProgressDocument document) {
        int sprintTasks = document.sprint() != null ? document.sprint().tasks().size() : 0;
        return sprintTasks + document.backlog().size();
    }

    /**
     * Codes ({@code CR-NN}) of every CR of the project, or null when CR support is off.
     */
    private Set<String> projectCrCodes(UUID projectId) {
        if (changeRequestRepository == null) {
            return null;
        }
        Set<String> codes = new HashSet<>();
        for (ChangeRequest cr : changeRequestRepository.findByProjectIdOrderBySeqAsc(projectId)) {
            codes.add(ChangeRequestMapper.code(cr.getSeq()));
        }
        return codes;
    }

    /**
     * The project's CRs referenced by a task {@code crCode} of the document, by CR number, with live status/step.
     */
    private List<ProgressChangeRequestRef> referencedChangeRequests(UUID projectId, ProgressDocument document) {
        Set<String> referenced = referencedCrCodes(document);
        if (changeRequestRepository == null || referenced.isEmpty()) {
            return List.of();
        }
        return changeRequestRepository.findByProjectIdOrderBySeqAsc(projectId).stream()
                .filter(cr -> referenced.contains(ChangeRequestMapper.code(cr.getSeq())))
                .map(cr -> new ProgressChangeRequestRef(ChangeRequestMapper.code(cr.getSeq()), cr.getId(),
                        cr.getTitle(), cr.getStatus(), cr.getStep()))
                .toList();
    }

    /**
     * Distinct non-null {@code crCode} values of the sprint and backlog tasks.
     */
    static Set<String> referencedCrCodes(ProgressDocument document) {
        Set<String> codes = new LinkedHashSet<>();
        if (document == null) {
            return codes;
        }
        if (document.sprint() != null && document.sprint().tasks() != null) {
            addCrCodes(codes, document.sprint().tasks());
        }
        if (document.backlog() != null) {
            addCrCodes(codes, document.backlog());
        }
        return codes;
    }

    private static void addCrCodes(Set<String> codes, List<ProgressTask> tasks) {
        for (ProgressTask task : tasks) {
            if (task != null && task.crCode() != null) {
                codes.add(task.crCode());
            }
        }
    }

    static ProjectProgressResponse toResponse(ProjectProgress progress) {
        return toResponse(progress, List.of());
    }

    static ProjectProgressResponse toResponse(ProjectProgress progress, List<ProgressChangeRequestRef> changeRequests) {
        ProgressDocument doc = progress.getData();
        return new ProjectProgressResponse(
                progress.getSchemaVersion(),
                AppTime.toInstant(progress.getUploadedAt()),
                doc.sprint(),
                doc.backlog() != null ? doc.backlog() : List.of(),
                doc.epics() != null ? doc.epics() : List.of(),
                changeRequests);
    }
}
