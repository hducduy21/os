package com.orivo.OS.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orivo.OS.dto.response.ProgressChangeRequestRef;
import com.orivo.OS.dto.response.ProjectProgressResponse;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.enums.ChangeRequestStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectProgress;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.progress.ProgressDocument;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.ProgressValidationException;
import com.orivo.OS.repository.ProjectProgressRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.ProgressDocumentNormalizer;
import com.orivo.OS.service.ProgressDocumentValidator;
import com.orivo.OS.service.ProgressJsonReader;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectProgressService.ProgressFile;
import com.orivo.OS.support.JvmZone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ProjectProgressServiceImpl} (US-62); the reader, validator and normalizer are real.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ProjectProgressServiceImplTest {

    private static final String VALID = "{\"schemaVersion\":1,\"backlog\":[{\"id\":\"T\",\"title\":\"t\","
            + "\"status\":\"TODO\"}]}";

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ProjectProgressRepository progressRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ProjectActivityService activityService;
    @Mock
    private ChangeRequestRepository changeRequestRepository;

    private ProjectProgressServiceImpl service;

    private final UUID projectId = UUID.randomUUID();
    private final UUID adminId = UUID.randomUUID();
    private Project project;

    @BeforeEach
    void setUp() {
        service = new ProjectProgressServiceImpl(projectRepository, progressRepository, userRepository,
                activityService, new ProgressJsonReader(), new ProgressDocumentValidator(),
                new ProgressDocumentNormalizer(), changeRequestRepository);
        project = Project.builder().id(projectId).code("ORV-2026-0007").status(ProjectStatus.ACTIVE).build();
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, names = {"ACTIVE", "COMPLETED"})
    void upload_newData_locksSavesAndRecordsActivity(ProjectStatus status) {
        project.setStatus(status);
        User admin = User.builder().id(adminId).build();
        when(projectRepository.findByIdForUpdate(projectId)).thenReturn(Optional.of(project));
        when(progressRepository.findById(projectId)).thenReturn(Optional.empty());
        when(progressRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(userRepository.getReferenceById(adminId)).thenReturn(admin);
        LocalDateTime before = JvmZone.utcNow().minusSeconds(1);

        ProjectProgressResponse response = service.upload(projectId, file(VALID), adminId);

        ArgumentCaptor<ProjectProgress> saved = ArgumentCaptor.forClass(ProjectProgress.class);
        InOrder order = inOrder(projectRepository, progressRepository, activityService);
        order.verify(projectRepository).findByIdForUpdate(projectId);
        order.verify(progressRepository).save(saved.capture());
        order.verify(activityService).record(project, admin, "Progress data uploaded");
        assertThat(saved.getValue().getProjectId()).isEqualTo(projectId);
        assertThat(saved.getValue().getUploadedBy()).isEqualTo(adminId);
        assertThat(saved.getValue().getSizeBytes()).isEqualTo(VALID.length());
        assertThat(saved.getValue().getUploadedAt()).isAfter(before);
        assertThat(saved.getValue().getCreatedAt()).isEqualTo(saved.getValue().getUploadedAt());
        assertThat(response.schemaVersion()).isEqualTo(1);
        assertThat(response.sprint()).isNull();
        assertThat(response.backlog()).hasSize(1);
        assertThat(response.epics()).isEmpty();
        assertThat(response.changeRequests()).isEmpty();
        assertThat(response.uploadedAt())
                .isEqualTo(saved.getValue().getUploadedAt().toInstant(ZoneOffset.UTC));
    }

    @ParameterizedTest
    @EnumSource(ChangeRequestStatus.class)
    void upload_crCodeOfAnyStatus_isAcceptedAndReturnsOnlyReferencedCrsLive(ChangeRequestStatus status) {
        ChangeRequest referenced = cr(2, status);
        when(changeRequestRepository.findByProjectIdOrderBySeqAsc(projectId))
                .thenReturn(List.of(cr(1, ChangeRequestStatus.ACTIVE), referenced));
        when(projectRepository.findByIdForUpdate(projectId)).thenReturn(Optional.of(project));
        when(progressRepository.findById(projectId)).thenReturn(Optional.empty());
        when(progressRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        ProjectProgressResponse response = service.upload(projectId, file(withCrCode("CR-02")), adminId);

        assertThat(response.changeRequests()).containsExactly(new ProgressChangeRequestRef(
                "CR-02", referenced.getId(), "Title 2", status, ProjectStep.BUILD));
    }

    @Test
    void upload_unknownOrForeignCrCode_isRejectedOnTheTaskPathAndWritesNothing() {
        // only the CRs of this project are looked up, so a CR of another project is unknown here
        when(changeRequestRepository.findByProjectIdOrderBySeqAsc(projectId))
                .thenReturn(List.of(cr(1, ChangeRequestStatus.ACTIVE)));

        assertThatThrownBy(() -> service.upload(projectId, file(withCrCode("CR-09")), adminId))
                .isInstanceOfSatisfying(ProgressValidationException.class,
                        e -> assertThat(e.getErrors()).singleElement()
                                .satisfies(err -> assertThat(err.path()).isEqualTo("backlog[0].crCode")));

        verifyNothingWritten();
    }

    @Test
    void get_returnsTheCurrentStatusAndStepOfReferencedCrs() {
        when(projectRepository.existsById(projectId)).thenReturn(true);
        ChangeRequest cr = cr(1, ChangeRequestStatus.ACTIVE);
        when(changeRequestRepository.findByProjectIdOrderBySeqAsc(projectId)).thenReturn(List.of(cr));
        ProjectProgress progress = stored(LocalDateTime.of(2026, 1, 1, 0, 0));
        progress.setData(document(withCrCode("CR-01")));
        when(progressRepository.findById(projectId)).thenReturn(Optional.of(progress));
        cr.setStatus(ChangeRequestStatus.CANCELLED);
        cr.setStep(ProjectStep.HANDOVER);

        assertThat(service.get(projectId).changeRequests())
                .extracting(ProgressChangeRequestRef::status, ProgressChangeRequestRef::step)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(ChangeRequestStatus.CANCELLED,
                        ProjectStep.HANDOVER));
    }

    private static ChangeRequest cr(int seq, ChangeRequestStatus status) {
        return ChangeRequest.builder().id(UUID.randomUUID()).seq(seq).title("Title " + seq).status(status)
                .step(ProjectStep.BUILD).build();
    }

    private static String withCrCode(String code) {
        return VALID.replace("\"status\":\"TODO\"", "\"status\":\"TODO\",\"crCode\":\"" + code + "\"");
    }

    private static ProgressDocument document(String json) {
        ProgressDocumentValidator validator = new ProgressDocumentValidator();
        var root = new ProgressJsonReader().read(json.getBytes(StandardCharsets.UTF_8));
        assertThat(validator.validate(root)).isEmpty();
        return new ProgressDocumentNormalizer().normalize(root);
    }

    @Test
    void upload_replacesExistingRowAndKeepsCreatedAt() {
        LocalDateTime created = LocalDateTime.of(2026, 1, 1, 0, 0);
        ProjectProgress existing = stored(created);
        when(projectRepository.findByIdForUpdate(projectId)).thenReturn(Optional.of(project));
        when(progressRepository.findById(projectId)).thenReturn(Optional.of(existing));
        when(progressRepository.save(existing)).thenReturn(existing);

        service.upload(projectId, file(VALID), adminId);

        assertThat(existing.getCreatedAt()).isEqualTo(created);
        assertThat(existing.getUploadedAt()).isAfter(created);
        assertThat(existing.getData().backlog()).hasSize(1);
        assertThat(existing.getData().epics()).isEmpty();
    }

    @Test
    void upload_missingOrEmptyFile_isRejected() {
        assertError(() -> service.upload(projectId, null, adminId), ErrorCode.NO_FILES_PROVIDED);
        assertError(() -> service.upload(projectId, file(""), adminId), ErrorCode.NO_FILES_PROVIDED);

        verifyNothingWritten();
    }

    @Test
    void upload_overTwoMegabytes_isRejectedWithout2MbBeingRead() throws IOException {
        MultipartFile big = mock(MultipartFile.class);
        when(big.getSize()).thenReturn(ProjectProgressServiceImpl.MAX_FILE_BYTES + 1);

        assertThatThrownBy(() -> service.upload(projectId, big, adminId))
                .isInstanceOf(AppException.class)
                .hasMessage("The progress file must not exceed 2 MB")
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.FILE_TOO_LARGE);

        verify(big, never()).getBytes();
        verifyNothingWritten();
    }

    @Test
    void upload_exactlyTwoMegabytes_isAccepted() {
        String padded = VALID + " ".repeat((int) ProjectProgressServiceImpl.MAX_FILE_BYTES - VALID.length());
        when(projectRepository.findByIdForUpdate(projectId)).thenReturn(Optional.of(project));
        when(progressRepository.findById(projectId)).thenReturn(Optional.empty());
        when(progressRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        assertThat(service.upload(projectId, file(padded), adminId).backlog()).hasSize(1);
    }

    @Test
    void upload_unreadableFile_isUploadFailed() throws IOException {
        MultipartFile broken = mock(MultipartFile.class);
        when(broken.getSize()).thenReturn(10L);
        when(broken.getBytes()).thenThrow(new IOException("disk"));

        assertError(() -> service.upload(projectId, broken, adminId), ErrorCode.FILE_UPLOAD_FAILED);
    }

    @Test
    void upload_invalidDocument_writesNothing() {
        assertThatThrownBy(() -> service.upload(projectId, file("{\"schemaVersion\":2}"), adminId))
                .isInstanceOfSatisfying(ProgressValidationException.class,
                        e -> assertThat(e.getErrors()).singleElement()
                                .satisfies(err -> assertThat(err.path()).isEqualTo("schemaVersion")));
        assertError(() -> service.upload(projectId, file("{"), adminId), ErrorCode.INVALID_PROGRESS_DATA);

        verifyNothingWritten();
    }

    @Test
    void upload_unknownProject_is404() {
        when(projectRepository.findByIdForUpdate(projectId)).thenReturn(Optional.empty());

        assertError(() -> service.upload(projectId, file(VALID), adminId), ErrorCode.PROJECT_NOT_FOUND);

        verifyNoInteractions(progressRepository, activityService);
    }

    @Test
    void upload_cancelledProject_isRejected() {
        project.setStatus(ProjectStatus.CANCELLED);
        when(projectRepository.findByIdForUpdate(projectId)).thenReturn(Optional.of(project));

        assertError(() -> service.upload(projectId, file(VALID), adminId), ErrorCode.PROJECT_CANCELLED);

        verifyNoInteractions(progressRepository, activityService);
    }

    @Test
    void get_returnsNullWhenNothingUploaded() {
        when(projectRepository.existsById(projectId)).thenReturn(true);
        when(progressRepository.findById(projectId)).thenReturn(Optional.empty());

        assertThat(service.get(projectId)).isNull();
    }

    @Test
    void get_returnsStoredDataWithUtcInstant() {
        when(projectRepository.existsById(projectId)).thenReturn(true);
        when(progressRepository.findById(projectId))
                .thenReturn(Optional.of(stored(LocalDateTime.of(2026, 1, 1, 3, 4, 5))));

        ProjectProgressResponse response = service.get(projectId);

        assertThat(response.uploadedAt()).hasToString("2026-01-01T03:04:05Z");
        assertThat(response.backlog()).isEmpty();
        assertThat(response.epics()).isEmpty();
    }

    @Test
    void get_unknownProject_is404() {
        assertError(() -> service.get(projectId), ErrorCode.PROJECT_NOT_FOUND);
        verifyNoInteractions(progressRepository);
    }

    @Test
    void export_omitsNullsAndRePassesTheValidator() throws Exception {
        ProjectProgress progress = stored(LocalDateTime.of(2026, 1, 1, 0, 0));
        progress.setData(new ProgressDocumentNormalizer()
                .normalize(new ObjectMapper().readTree(service.sample().content())));
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(project));
        when(progressRepository.findById(projectId)).thenReturn(Optional.of(progress));

        ProgressFile file = service.export(projectId);

        assertThat(file.fileName()).isEqualTo("ORV-2026-0007-progress.json");
        assertThat(new String(file.content(), StandardCharsets.UTF_8)).doesNotContain("null");
        assertValid(file.content());
        assertThat(new ProgressDocumentNormalizer().normalize(new ProgressJsonReader().read(file.content())))
                .isEqualTo(progress.getData());
    }

    @Test
    void export_emptyDocumentRePassesTheValidator() {
        project.setCode(null);
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(project));
        when(progressRepository.findById(projectId))
                .thenReturn(Optional.of(stored(LocalDateTime.of(2026, 1, 1, 0, 0))));

        ProgressFile file = service.export(projectId);

        assertThat(file.fileName()).isEqualTo(projectId + "-progress.json");
        assertValid(file.content());
    }

    @Test
    void export_withoutData_isProgressNotFound() {
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(project));
        when(progressRepository.findById(projectId)).thenReturn(Optional.empty());

        assertError(() -> service.export(projectId), ErrorCode.PROGRESS_NOT_FOUND);
    }

    @Test
    void export_unknownProject_is404() {
        when(projectRepository.findById(projectId)).thenReturn(Optional.empty());

        assertError(() -> service.export(projectId), ErrorCode.PROJECT_NOT_FOUND);
    }

    @Test
    void sample_isValidAndHasNoCrCode() {
        ProgressFile file = service.sample();

        assertThat(file.fileName()).isEqualTo("progress-sample.json");
        assertThat(new String(file.content(), StandardCharsets.UTF_8)).doesNotContain("crCode");
        assertValid(file.content());
    }

    private void assertValid(byte[] content) {
        assertThat(new ProgressDocumentValidator().validate(new ProgressJsonReader().read(content))).isEmpty();
    }

    private ProjectProgress stored(LocalDateTime at) {
        return ProjectProgress.builder().projectId(projectId).schemaVersion(1)
                .data(new ProgressDocument(1, null, List.of(), List.of()))
                .createdAt(at).uploadedAt(at).build();
    }

    private static MockMultipartFile file(String content) {
        return new MockMultipartFile("file", "p.json", "application/json",
                content.getBytes(StandardCharsets.UTF_8));
    }

    private void verifyNothingWritten() {
        verifyNoInteractions(projectRepository, progressRepository, activityService);
    }

    private static void assertError(Runnable call, ErrorCode code) {
        assertThatThrownBy(call::run)
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(code);
    }
}
