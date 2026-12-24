package com.orivo.OS.service.impl;

import com.orivo.OS.dto.response.ChangeRequestDetail;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.ChangeRequestAttachment;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ChangeRequestAttachmentRepository;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.service.ChangeRequestCreationTx;
import com.orivo.OS.service.ChangeRequestMapper;
import com.orivo.OS.service.ChangeRequestService;
import com.orivo.OS.service.StorageService;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link ChangeRequestServiceImpl} (US-24).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ChangeRequestServiceImplTest {

    private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1};

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private StorageService storageService;
    @Mock
    private ChangeRequestCreationTx creationTx;
    @Mock
    private ChangeRequestRepository changeRequestRepository;
    @Mock
    private ChangeRequestAttachmentRepository attachmentRepository;
    @Mock
    private InvoiceRepository invoiceRepository;

    private ChangeRequestServiceImpl service;

    private final UUID projectId = UUID.randomUUID();
    private final UUID ownerId = UUID.randomUUID();
    private final UUID crId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new ChangeRequestServiceImpl(projectRepository, storageService, creationTx,
                changeRequestRepository, attachmentRepository, new ChangeRequestMapper(),
                invoiceRepository);
    }

    @Test
    void create_invalidTextOrFile_touchesNothing() {
        assertError(() -> service.create(projectId, ownerId, " ", "d", null), ErrorCode.VALIDATION_ERROR);
        assertError(() -> service.create(projectId, ownerId, "t", "d",
                        List.of(png(), new MockMultipartFile("files", "a.txt", "text/plain", "hi".getBytes()))),
                ErrorCode.INVALID_FILE_TYPE);

        verifyNoInteractions(projectRepository, storageService, creationTx);
    }

    @Test
    void create_unknownProject_uploadsNothing() {
        when(projectRepository.findById(projectId)).thenReturn(Optional.empty());

        assertError(() -> service.create(projectId, ownerId, "t", "d", List.of(png())),
                ErrorCode.PROJECT_NOT_FOUND);

        verifyNoInteractions(storageService, creationTx);
    }

    @Test
    void create_notOwner_uploadsNothing() {
        project(ProjectStage.BUILD, ProjectStatus.ACTIVE);

        assertError(() -> service.create(projectId, UUID.randomUUID(), "t", "d", List.of(png())),
                ErrorCode.FORBIDDEN_ACCESS);

        verifyNoInteractions(storageService, creationTx);
    }

    @Test
    void create_projectNotCreatable_uploadsNothing() {
        project(ProjectStage.CONFIRM, ProjectStatus.ACTIVE);

        assertError(() -> service.create(projectId, ownerId, "t", "d", List.of(png())),
                ErrorCode.CHANGE_REQUEST_NOT_ALLOWED);

        verifyNoInteractions(storageService, creationTx);
    }

    @Test
    @SuppressWarnings("unchecked")
    void create_uploadsUnderTheCrIdWithDetectedTypeThenInserts() throws IOException {
        project(ProjectStage.HANDOVER, ProjectStatus.COMPLETED);
        ChangeRequestDetail detail = ChangeRequestDetail.builder().build();
        when(creationTx.insert(eq(projectId), eq(ownerId), any(), any(), any())).thenReturn(detail);
        MultipartFile file = new MockMultipartFile("files", "../shot.png", "image/png", PNG);

        assertThat(service.create(projectId, ownerId, " t ", " d ", List.of(file))).isSameAs(detail);

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(storageService).uploadWithKey(eq(file), key.capture(), eq("image/png"));
        ArgumentCaptor<UUID> id = ArgumentCaptor.forClass(UUID.class);
        ArgumentCaptor<List<ChangeRequestCreationTx.StoredAttachment>> stored = ArgumentCaptor.forClass(List.class);
        verify(creationTx).insert(eq(projectId), eq(ownerId), id.capture(), any(), stored.capture());
        assertThat(key.getValue())
                .startsWith("project/" + projectId + "/change-requests/" + id.getValue() + "/attachments/")
                .endsWith(".png");
        assertThat(stored.getValue()).singleElement().satisfies(a -> {
            assertThat(a.name()).doesNotContain("/");
            assertThat(a.contentType()).isEqualTo("image/png");
            assertThat(a.kind()).isEqualTo("image");
            assertThat(a.fileSize()).isEqualTo(PNG.length);
            assertThat(a.storageKey()).isEqualTo(key.getValue());
        });
    }

    @Test
    void create_tenFiles_allUploaded() throws IOException {
        project(ProjectStage.BUILD, ProjectStatus.ACTIVE);
        List<MultipartFile> files = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            files.add(png());
        }

        service.create(projectId, ownerId, "t", "d", files);

        verify(storageService, times(10)).uploadWithKey(any(), anyString(), eq("image/png"));
    }

    @Test
    void create_secondUploadFails_deletesTheFirstAndDoesNotInsert() throws IOException {
        project(ProjectStage.BUILD, ProjectStatus.ACTIVE);
        when(storageService.uploadWithKey(any(), anyString(), anyString()))
                .thenReturn("k").thenThrow(new IOException("io"));

        assertError(() -> service.create(projectId, ownerId, "t", "d", List.of(png(), png())),
                ErrorCode.FILE_UPLOAD_FAILED);

        verify(storageService, times(1)).delete(anyString());
        verifyNoInteractions(creationTx);
    }

    @Test
    void create_insertFails_deletesEveryUploadEvenIfOneDeleteFails() {
        project(ProjectStage.BUILD, ProjectStatus.ACTIVE);
        AppException failure = new AppException(ErrorCode.CHANGE_REQUEST_NOT_ALLOWED);
        when(creationTx.insert(any(), any(), any(), any(), any())).thenThrow(failure);
        doThrow(new IllegalStateException("r2")).when(storageService).delete(anyString());

        assertThatThrownBy(() -> service.create(projectId, ownerId, "t", "d", List.of(png(), png())))
                .isSameAs(failure);

        verify(storageService, times(2)).delete(anyString());
    }

    @Test
    void listForProject_unknownProject_throwsNotFound() {
        when(projectRepository.existsById(projectId)).thenReturn(false);

        assertError(() -> service.listForProject(projectId), ErrorCode.PROJECT_NOT_FOUND);
    }

    @Test
    void listForProject_keepsNewestFirstOrderOfTheRepository() {
        when(projectRepository.existsById(projectId)).thenReturn(true);
        when(changeRequestRepository.findByProjectIdOrderBySeqDesc(projectId)).thenReturn(List.of(
                ChangeRequest.builder().seq(2).build(), ChangeRequest.builder().seq(1).build()));

        assertThat(service.listForProject(projectId)).extracting("code").containsExactly("CR-02", "CR-01");
    }

    @Test
    void getDetail_returnsAttachments() {
        when(changeRequestRepository.findById(crId))
                .thenReturn(Optional.of(ChangeRequest.builder().id(crId).seq(1).build()));
        when(attachmentRepository.findByChangeRequestIdOrderByCreatedAtAsc(crId))
                .thenReturn(List.of(ChangeRequestAttachment.builder().name("a.pdf").build()));

        ChangeRequestDetail detail = service.getDetail(crId);

        assertThat(detail.getAttachments()).extracting("name").containsExactly("a.pdf");
        assertThat(detail.getDepositInvoice()).isNull();
    }

    @Test
    void getDetail_returnsTheDepositInvoiceOfTheCr() {
        when(changeRequestRepository.findById(crId))
                .thenReturn(Optional.of(ChangeRequest.builder().id(crId).seq(1).build()));
        when(invoiceRepository.findFirstByChangeRequestIdAndKind(crId, InvoiceKind.DEPOSIT))
                .thenReturn(Optional.of(Invoice.builder().invoiceNumber("INV-9").build()));

        assertThat(service.getDetail(crId).getDepositInvoice()).extracting("invoiceNumber").isEqualTo("INV-9");
    }

    @Test
    void getDetail_returnsCompletionTimeAndBalanceInvoiceWithPaymentMethod() {
        LocalDateTime completedAt = LocalDateTime.of(2026, 12, 16, 3, 0);
        when(changeRequestRepository.findById(crId)).thenReturn(Optional.of(
                ChangeRequest.builder().id(crId).seq(1).completedAt(completedAt).build()));
        when(invoiceRepository.findFirstByChangeRequestIdAndKind(crId, InvoiceKind.DEPOSIT))
                .thenReturn(Optional.empty());
        when(invoiceRepository.findFirstByChangeRequestIdAndKind(crId, InvoiceKind.FINAL_BALANCE))
                .thenReturn(Optional.of(Invoice.builder().invoiceNumber("INV-10").paymentMethod("MANUAL").build()));

        ChangeRequestDetail detail = service.getDetail(crId);

        assertThat(detail.getCompletedAt()).isEqualTo(completedAt.toInstant(ZoneOffset.UTC));
        assertThat(detail.getDepositInvoice()).isNull();
        assertThat(detail.getBalanceInvoice().getInvoiceNumber()).isEqualTo("INV-10");
        assertThat(detail.getBalanceInvoice().getPaymentMethod()).isEqualTo("MANUAL");
    }

    @ParameterizedTest
    @CsvSource({"ROLE_ADMIN,true", "ROLE_CUSTOMER,false"})
    void getDetail_showsTheVerificationRecordToAdminsOnly(String role, boolean visible) {
        when(changeRequestRepository.findById(crId)).thenReturn(Optional.of(ChangeRequest.builder().id(crId).seq(1)
                .identityVerifiedAt(LocalDateTime.of(2026, 12, 16, 3, 0)).identityVerificationNote("note").build()));
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken("caller", null, role));
        try {
            assertThat(service.getDetail(crId).getIdentityVerification() != null).isEqualTo(visible);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void getDetail_unknown_throwsNotFound() {
        when(changeRequestRepository.findById(crId)).thenReturn(Optional.empty());

        assertError(() -> service.getDetail(crId), ErrorCode.CHANGE_REQUEST_NOT_FOUND);
    }

    @Test
    void getAttachment_ofAnotherCrOrUnknown_throwsNotFoundWithoutStorage() {
        UUID attachmentId = UUID.randomUUID();
        when(attachmentRepository.findByIdAndChangeRequestId(attachmentId, crId)).thenReturn(Optional.empty());

        assertError(() -> service.getAttachment(crId, attachmentId),
                ErrorCode.CHANGE_REQUEST_ATTACHMENT_NOT_FOUND);

        verifyNoInteractions(storageService);
    }

    @Test
    void getAttachment_usesStoredContentTypeAndName() {
        UUID attachmentId = attachment("application/pdf");
        when(storageService.getObject("key"))
                .thenReturn(new StorageService.StoredObject(PNG, "application/octet-stream"));

        ChangeRequestService.AttachmentFile file = service.getAttachment(crId, attachmentId);

        assertThat(file.content()).isEqualTo(PNG);
        assertThat(file.contentType()).isEqualTo("application/pdf");
        assertThat(file.fileName()).isEqualTo("a.pdf");
    }

    @Test
    void getAttachment_withoutStoredType_fallsBackToObjectType() {
        UUID attachmentId = attachment(null);
        when(storageService.getObject("key")).thenReturn(new StorageService.StoredObject(PNG, "image/png"));

        assertThat(service.getAttachment(crId, attachmentId).contentType()).isEqualTo("image/png");
    }

    @Test
    void getAttachment_missingObject_passesThrough() {
        UUID attachmentId = attachment("image/png");
        when(storageService.getObject("key")).thenThrow(new AppException(ErrorCode.STORAGE_OBJECT_NOT_FOUND));

        assertError(() -> service.getAttachment(crId, attachmentId), ErrorCode.STORAGE_OBJECT_NOT_FOUND);
    }

    private UUID attachment(String contentType) {
        UUID id = UUID.randomUUID();
        when(attachmentRepository.findByIdAndChangeRequestId(id, crId)).thenReturn(Optional.of(
                ChangeRequestAttachment.builder().id(id).name("a.pdf").contentType(contentType)
                        .storageKey("key").build()));
        return id;
    }

    private void project(ProjectStage stage, ProjectStatus status) {
        User owner = User.builder().build();
        owner.setId(ownerId);
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(
                Project.builder().id(projectId).customer(owner).step(stage.steps().iterator().next()).status(status).build()));
    }

    private static MultipartFile png() {
        return new MockMultipartFile("files", "a.png", "image/png", PNG);
    }

    private static void assertError(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call).isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(expected);
    }
}
