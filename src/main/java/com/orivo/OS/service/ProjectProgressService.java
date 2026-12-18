package com.orivo.OS.service;

import com.orivo.OS.dto.response.ProjectProgressResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

/**
 * Admin-uploaded progress data of a project (US-62, SD-epic-6 §5).
 *
 * @author Claude Code
 */
public interface ProjectProgressService {

    /**
     * Validates an uploaded progress file and replaces the project's progress data with its normalized form.
     *
     * @param projectId the project
     * @param file      the uploaded JSON file (multipart part {@code file})
     * @param adminId   the uploading admin
     * @return the stored progress data
     */
    ProjectProgressResponse upload(UUID projectId, MultipartFile file, UUID adminId);

    /**
     * Returns the project's progress data.
     *
     * @param projectId the project
     * @return the progress data, or null when nothing was uploaded yet
     */
    ProjectProgressResponse get(UUID projectId);

    /**
     * Exports the stored (normalized) progress document as a JSON file named {@code {projectCode}-progress.json}.
     *
     * @param projectId the project
     * @return the file
     */
    ProgressFile export(UUID projectId);

    /**
     * Returns the sample progress file {@code progress-sample.json} (valid v1, no {@code crCode}).
     *
     * @return the file
     */
    ProgressFile sample();

    /**
     * A downloadable progress JSON file.
     *
     * @param fileName the attachment file name
     * @param content  the UTF-8 JSON bytes
     */
    record ProgressFile(String fileName, byte[] content) {
    }
}
