package com.orivo.OS.service;

import com.orivo.OS.dto.request.ValidationRules;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Pure validation rules of Change Request creation (US-24, SD-epic-4-change-request §4.1, §9). No dependencies;
 * nothing is loaded or stored here. Order used by the service: {@link #normalizeText} -> {@link #validateFiles}
 * -> {@link #requireCreatable} (project).
 *
 * @author Claude Code
 */
public final class ChangeRequestInput {

    /** Maximum title length (code points, after trimming). */
    public static final int TITLE_MAX = 255;
    /** Maximum description length (code points, after line-ending normalization and trimming). */
    public static final int DESCRIPTION_MAX = 10_000;
    /** Maximum number of attachments per CR. */
    public static final int MAX_FILES = 10;
    /** Maximum size of one attachment in bytes (20 MB). */
    public static final long MAX_FILE_SIZE = 20L * 1024 * 1024;

    private static final Set<FileTypeSniffer.DetectedType> ALLOWED_TYPES = EnumSet.of(
            FileTypeSniffer.DetectedType.PNG, FileTypeSniffer.DetectedType.JPEG, FileTypeSniffer.DetectedType.PDF);
    /** Project steps at which a CR may be created (US-67: was stage BUILD/HANDOVER). */
    private static final Set<ProjectStep> CREATABLE_STEPS = EnumSet.of(ProjectStep.BUILD, ProjectStep.HANDOVER);
    private static final Set<ProjectStatus> CREATABLE_STATUSES =
            EnumSet.of(ProjectStatus.ACTIVE, ProjectStatus.COMPLETED);

    private ChangeRequestInput() {
    }

    /** Trimmed title and description that passed {@link #normalizeText}. */
    public record Text(String title, String description) {
    }

    /** An uploaded part that passed {@link #validateFiles}, with its detected type. */
    public record ValidatedFile(MultipartFile file, FileTypeSniffer.DetectedType type) {

        /**
         * Returns the stored kind of the file.
         *
         * @return {@code pdf} or {@code image}
         */
        public String kind() {
            return type == FileTypeSniffer.DetectedType.PDF ? "pdf" : "image";
        }
    }

    /**
     * Normalizes line endings ({@link #normalizeLineEndings}), trims ({@link String#strip()}) and checks the title and
     * description; all field errors are reported at once. A line break counts as one character, whatever the client
     * sent (multipart form fields carry CRLF), and is stored as {@code \n} (BUG-091).
     *
     * @param title       the raw title, may be null
     * @param description the raw description, may be null
     * @return the trimmed values
     * @throws FieldValidationException {@code VALIDATION_ERROR} with {@code fieldErrors.title|description}
     */
    public static Text normalizeText(String title, String description) {
        String t = title == null ? null : normalizeLineEndings(title).strip();
        String d = description == null ? null : normalizeLineEndings(description).strip();
        Map<String, String> errors = new LinkedHashMap<>();
        check(errors, "title", t, TITLE_MAX, ValidationRules.MAX_255);
        check(errors, "description", d, DESCRIPTION_MAX, ValidationRules.MAX_10000);
        if (!errors.isEmpty()) {
            throw new FieldValidationException(errors);
        }
        return new Text(t, d);
    }

    /**
     * Validates the attachments before anything is uploaded. Null list = no attachments; null entries are skipped.
     * Order: any empty (0-byte) part -> {@code NO_FILES_PROVIDED}; more than {@link #MAX_FILES} -> {@code TOO_MANY_FILES};
     * then per part: size over {@link #MAX_FILE_SIZE} -> {@code FILE_TOO_LARGE}; detected type not PNG/JPEG/PDF or
     * different from the declared type -> {@code INVALID_FILE_TYPE}; unreadable part -> {@code FILE_UPLOAD_FAILED}.
     *
     * @param files the uploaded parts, may be null
     * @return the validated parts in request order, possibly empty
     * @throws AppException on the first failing rule
     */
    public static List<ValidatedFile> validateFiles(List<MultipartFile> files) {
        if (files == null) {
            return List.of();
        }
        List<MultipartFile> parts = files.stream().filter(Objects::nonNull).toList();
        if (parts.stream().anyMatch(MultipartFile::isEmpty)) {
            throw new AppException(ErrorCode.NO_FILES_PROVIDED);
        }
        if (parts.size() > MAX_FILES) {
            throw new AppException(ErrorCode.TOO_MANY_FILES);
        }
        List<ValidatedFile> validated = new ArrayList<>(parts.size());
        for (MultipartFile part : parts) {
            validated.add(validateFile(part));
        }
        return validated;
    }

    /**
     * Checks that a CR may be created on the project: {@code CANCELLED} -> {@code PROJECT_CANCELLED}; project step not
     * BUILD/HANDOVER (US-67) or status not ACTIVE/COMPLETED -> {@code CHANGE_REQUEST_NOT_ALLOWED}. No contract file is
     * required (migrated projects).
     *
     * @param project the project
     * @throws AppException when creation is not allowed
     */
    public static void requireCreatable(Project project) {
        if (project.getStatus() == ProjectStatus.CANCELLED) {
            throw new AppException(ErrorCode.PROJECT_CANCELLED);
        }
        if (!CREATABLE_STEPS.contains(project.getStep()) || !CREATABLE_STATUSES.contains(project.getStatus())) {
            throw new AppException(ErrorCode.CHANGE_REQUEST_NOT_ALLOWED);
        }
    }

    /**
     * Converts every CRLF and lone CR to LF so that one line break is one character (BUG-091).
     *
     * @param value the raw text, may be null
     * @return the text with {@code \n} line breaks only, or null
     */
    public static String normalizeLineEndings(String value) {
        if (value == null || value.indexOf('\r') < 0) {
            return value;
        }
        return value.replace("\r\n", "\n").replace('\r', '\n');
    }

    private static void check(Map<String, String> errors, String field, String value, int max, String tooLong) {
        if (value == null || value.isEmpty()) {
            errors.put(field, ValidationRules.NOT_BLANK);
        } else if (value.codePointCount(0, value.length()) > max) {
            errors.put(field, tooLong);
        }
    }

    private static ValidatedFile validateFile(MultipartFile file) {
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new AppException(ErrorCode.FILE_TOO_LARGE);
        }
        FileTypeSniffer.DetectedType detected;
        try {
            detected = FileTypeSniffer.detect(file).orElse(null);
        } catch (IOException e) {
            throw new AppException(ErrorCode.FILE_UPLOAD_FAILED);
        }
        if (detected == null || !ALLOWED_TYPES.contains(detected)
                || !FileTypeSniffer.matchesDeclared(file.getContentType(), detected)) {
            throw new AppException(ErrorCode.INVALID_FILE_TYPE);
        }
        return new ValidatedFile(file, detected);
    }
}
