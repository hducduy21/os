package com.orivo.OS.service;

import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests of the creation rules in {@link ChangeRequestInput} (SD-epic-4-change-request §4.1, §9).
 *
 * @author Claude Code
 */
class ChangeRequestInputTest {

    private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1};
    private static final byte[] PDF = "%PDF-1.7".getBytes();

    @Test
    void normalizeText_stripsAndAcceptsBoundaryLengthsInCodePoints() {
        String emoji = "😀";

        ChangeRequestInput.Text text = ChangeRequestInput.normalizeText(
                "  " + emoji.repeat(255) + " ", "d".repeat(10_000));

        assertThat(text.title()).isEqualTo(emoji.repeat(255));
        assertThat(text.description()).hasSize(10_000);
    }

    @Test
    void normalizeText_crlfCountsAsOneCharacterAndIsStoredAsLf() {
        // 5000 lines of "x" joined by CRLF: 9999 characters once line breaks are LF (BUG-091)
        String crlf = String.join("\r\n", Collections.nCopies(5000, "x")) + "y";

        ChangeRequestInput.Text text = ChangeRequestInput.normalizeText("a\r\nb", crlf);

        assertThat(text.title()).isEqualTo("a\nb");
        assertThat(text.description()).hasSize(10_000).doesNotContain("\r");
    }

    @Test
    void normalizeLineEndings_convertsCrlfAndLoneCr() {
        assertThat(ChangeRequestInput.normalizeLineEndings(null)).isNull();
        assertThat(ChangeRequestInput.normalizeLineEndings("a\nb")).isEqualTo("a\nb");
        assertThat(ChangeRequestInput.normalizeLineEndings("a\r\nb\rc\r\n\r\nd")).isEqualTo("a\nb\nc\n\nd");
    }

    @Test
    void normalizeText_overLimit_reportsBothFields() {
        assertFieldErrors(() -> ChangeRequestInput.normalizeText("t".repeat(256), "d".repeat(10_001)),
                "title", "description");
    }

    @Test
    void normalizeText_missingOrBlank_reportsBothFields() {
        assertFieldErrors(() -> ChangeRequestInput.normalizeText(null, "  "), "title", "description");
        assertFieldErrors(() -> ChangeRequestInput.normalizeText("ok", null), "description");
    }

    @Test
    void validateFiles_noneOrNullEntries_returnsEmpty() {
        assertThat(ChangeRequestInput.validateFiles(null)).isEmpty();
        assertThat(ChangeRequestInput.validateFiles(List.of())).isEmpty();
        assertThat(ChangeRequestInput.validateFiles(Collections.singletonList(null))).isEmpty();
    }

    @Test
    void validateFiles_allowedTypes_keepOrderAndKind() {
        List<ChangeRequestInput.ValidatedFile> result = ChangeRequestInput.validateFiles(Arrays.asList(
                file("image/png", PNG), null, file("image/jpg", JPEG), file("application/pdf", PDF)));

        assertThat(result).extracting(ChangeRequestInput.ValidatedFile::type).containsExactly(
                FileTypeSniffer.DetectedType.PNG, FileTypeSniffer.DetectedType.JPEG,
                FileTypeSniffer.DetectedType.PDF);
        assertThat(result).extracting(ChangeRequestInput.ValidatedFile::kind)
                .containsExactly("image", "image", "pdf");
    }

    @Test
    void validateFiles_emptyPart_winsOverCount() {
        List<MultipartFile> files = files(11);
        files.add(file("image/png", new byte[0]));

        assertError(() -> ChangeRequestInput.validateFiles(files), ErrorCode.NO_FILES_PROVIDED);
    }

    @Test
    void validateFiles_tenAccepted_elevenRejected() {
        assertThat(ChangeRequestInput.validateFiles(files(10))).hasSize(10);
        assertError(() -> ChangeRequestInput.validateFiles(files(11)), ErrorCode.TOO_MANY_FILES);
    }

    @Test
    void validateFiles_sizeBoundary() throws IOException {
        MultipartFile atLimit = sized(ChangeRequestInput.MAX_FILE_SIZE);
        MultipartFile over = sized(ChangeRequestInput.MAX_FILE_SIZE + 1);

        assertThat(ChangeRequestInput.validateFiles(List.of(atLimit))).hasSize(1);
        assertError(() -> ChangeRequestInput.validateFiles(List.of(over)), ErrorCode.FILE_TOO_LARGE);
    }

    @ParameterizedTest
    @CsvSource({"image/png,jpeg", "image/jpeg,png", "application/pdf,text", "text/plain,text", ",png"})
    void validateFiles_wrongOrMismatchedType_rejected(String declared, String content) {
        byte[] bytes = switch (content) {
            case "jpeg" -> JPEG;
            case "png" -> PNG;
            default -> "hello world".getBytes();
        };

        assertError(() -> ChangeRequestInput.validateFiles(List.of(file(declared, bytes))),
                ErrorCode.INVALID_FILE_TYPE);
    }

    @Test
    void validateFiles_unreadablePart_reportsUploadFailure() throws IOException {
        MultipartFile broken = mock(MultipartFile.class);
        when(broken.getSize()).thenReturn(10L);
        when(broken.getInputStream()).thenThrow(new IOException("gone"));

        assertError(() -> ChangeRequestInput.validateFiles(List.of(broken)), ErrorCode.FILE_UPLOAD_FAILED);
    }

    @ParameterizedTest
    @CsvSource({"BUILD,ACTIVE", "BUILD,COMPLETED", "HANDOVER,ACTIVE", "HANDOVER,COMPLETED"})
    void requireCreatable_allowedCombinations(ProjectStage stage, ProjectStatus status) {
        assertThatCode(() -> ChangeRequestInput.requireCreatable(project(stage, status))).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({"REQUIREMENTS,ACTIVE", "CONFIRM,ACTIVE", "CONFIRM,COMPLETED"})
    void requireCreatable_earlyStage_notAllowed(ProjectStage stage, ProjectStatus status) {
        assertError(() -> ChangeRequestInput.requireCreatable(project(stage, status)),
                ErrorCode.CHANGE_REQUEST_NOT_ALLOWED);
    }

    @ParameterizedTest
    @EnumSource(ProjectStage.class)
    void requireCreatable_cancelledProject_anyStage(ProjectStage stage) {
        assertError(() -> ChangeRequestInput.requireCreatable(project(stage, ProjectStatus.CANCELLED)),
                ErrorCode.PROJECT_CANCELLED);
    }

    @ParameterizedTest
    @EnumSource(ProjectStep.class)
    void requireCreatable_onlyAtBuildOrHandoverStep(ProjectStep step) {
        Project project = Project.builder().step(step).status(ProjectStatus.ACTIVE).build();

        if (step == ProjectStep.BUILD || step == ProjectStep.HANDOVER) {
            assertThatCode(() -> ChangeRequestInput.requireCreatable(project)).doesNotThrowAnyException();
        } else {
            assertError(() -> ChangeRequestInput.requireCreatable(project), ErrorCode.CHANGE_REQUEST_NOT_ALLOWED);
        }
    }

    private static Project project(ProjectStage stage, ProjectStatus status) {
        return Project.builder().step(stage.steps().iterator().next()).status(status).build();
    }

    private static MultipartFile file(String contentType, byte[] content) {
        return new MockMultipartFile("files", "f", contentType, content);
    }

    private static List<MultipartFile> files(int count) {
        List<MultipartFile> files = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            files.add(file("image/png", PNG));
        }
        return files;
    }

    private static MultipartFile sized(long size) throws IOException {
        MultipartFile file = mock(MultipartFile.class);
        when(file.getSize()).thenReturn(size);
        when(file.getContentType()).thenReturn("image/png");
        when(file.getInputStream()).thenAnswer(i -> new java.io.ByteArrayInputStream(PNG));
        return file;
    }

    private static void assertFieldErrors(ThrowingCallable call, String... fields) {
        assertThatThrownBy(call).isInstanceOfSatisfying(FieldValidationException.class, e -> {
            assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
            assertThat(e.getFieldErrors()).containsOnlyKeys(fields);
        });
    }

    private static void assertError(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call).isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(expected);
    }

    @ParameterizedTest
    @EnumSource(ProjectStage.class)
    void requireCreatable_pausedProject_anyStage(ProjectStage stage) {
        assertError(() -> ChangeRequestInput.requireCreatable(project(stage, ProjectStatus.PAUSED)),
                ErrorCode.PROJECT_PAUSED);
    }

    @ParameterizedTest
    @EnumSource(ProjectStep.class)
    void requireCreatable_continuousProject_notAllowedAtAnyStep(ProjectStep step) {
        Project project = Project.builder().step(step).status(ProjectStatus.ACTIVE)
                .contractType(ProjectContractType.CONTINUOUS).build();

        assertError(() -> ChangeRequestInput.requireCreatable(project), ErrorCode.CHANGE_REQUEST_NOT_ALLOWED);
    }
}
