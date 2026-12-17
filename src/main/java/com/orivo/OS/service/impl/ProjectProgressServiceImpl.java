package com.orivo.OS.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.orivo.OS.dto.response.ProgressError;
import com.orivo.OS.dto.response.ProjectProgressResponse;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectProgress;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.progress.ProgressDocument;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.ProgressValidationException;
import com.orivo.OS.repository.ProjectProgressRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.ProgressDocumentNormalizer;
import com.orivo.OS.service.ProgressDocumentValidator;
import com.orivo.OS.service.ProgressJsonReader;
import com.orivo.OS.service.ProjectProgressService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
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
@RequiredArgsConstructor
public class ProjectProgressServiceImpl implements ProjectProgressService {

    /** Maximum progress file size: 2 MB. */
    static final long MAX_FILE_BYTES = 2L * 1024 * 1024;

    private final ProjectRepository projectRepository;
    private final ProjectProgressRepository progressRepository;
    private final ProgressJsonReader jsonReader;
    private final ProgressDocumentValidator validator;
    private final ProgressDocumentNormalizer normalizer;

    /** {@inheritDoc} */
    @Override
    @Transactional
    public ProjectProgressResponse upload(UUID projectId, MultipartFile file, UUID adminId) {
        log.info("upload - start: project={}", projectId);
        byte[] bytes = readFile(file);
        JsonNode root = jsonReader.read(bytes);
        List<ProgressError> errors = validator.validate(root);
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

        log.info("upload - end: project={} tasks={} epics={} bytes={}", projectId, taskCount(document),
                document.epics().size(), bytes.length);
        return toResponse(saved);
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
                .map(ProjectProgressServiceImpl::toResponse)
                .orElse(null);
        log.info("get - end: project={} hasData={}", projectId, response != null);
        return response;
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

    static ProjectProgressResponse toResponse(ProjectProgress progress) {
        ProgressDocument doc = progress.getData();
        return new ProjectProgressResponse(
                progress.getSchemaVersion(),
                AppTime.toInstant(progress.getUploadedAt()),
                doc.sprint(),
                doc.backlog() != null ? doc.backlog() : List.of(),
                doc.epics() != null ? doc.epics() : List.of(),
                List.of());
    }
}
