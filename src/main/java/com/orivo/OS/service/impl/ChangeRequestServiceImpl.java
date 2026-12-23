package com.orivo.OS.service.impl;

import com.orivo.OS.dto.response.ChangeRequestDetail;
import com.orivo.OS.dto.response.ChangeRequestSummary;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.ChangeRequestAttachment;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ChangeRequestAttachmentRepository;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.service.CallerRole;
import com.orivo.OS.service.ChangeRequestCreationTx;
import com.orivo.OS.service.ChangeRequestInput;
import com.orivo.OS.service.ChangeRequestMapper;
import com.orivo.OS.service.ChangeRequestService;
import com.orivo.OS.service.FileNames;
import com.orivo.OS.service.StorageKeys;
import com.orivo.OS.service.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Facade of the Change Request use cases (no transaction of its own). Creation validates everything first,
 * streams the attachments to R2 ({@code uploadWithKey}, never {@code getBytes()}), then delegates the insert to
 * {@link ChangeRequestCreationTx}; on any failure after an upload the stored objects are deleted (best effort).
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChangeRequestServiceImpl implements ChangeRequestService {

    private final ProjectRepository projectRepository;
    private final StorageService storageService;
    private final ChangeRequestCreationTx creationTx;
    private final ChangeRequestRepository changeRequestRepository;
    private final ChangeRequestAttachmentRepository attachmentRepository;
    private final ChangeRequestMapper changeRequestMapper;
    private final InvoiceRepository invoiceRepository;

    /**
     * {@inheritDoc}
     */
    @Override
    public ChangeRequestDetail create(UUID projectId, UUID actorId, String title, String description,
                                      List<MultipartFile> files) {
        log.info("create - start: project={}", projectId);
        ChangeRequestInput.Text text = ChangeRequestInput.normalizeText(title, description);
        List<ChangeRequestInput.ValidatedFile> validated = ChangeRequestInput.validateFiles(files);
        precheckProject(projectId, actorId);

        UUID crId = UUID.randomUUID();
        List<ChangeRequestCreationTx.StoredAttachment> stored = new ArrayList<>(validated.size());
        try {
            for (ChangeRequestInput.ValidatedFile file : validated) {
                stored.add(upload(projectId, crId, file));
            }
            ChangeRequestDetail detail = creationTx.insert(projectId, actorId, crId, text, stored);
            log.info("create - end: project={} cr={}", projectId, crId);
            return detail;
        } catch (RuntimeException e) {
            deleteQuietly(projectId, crId, stored);
            throw e;
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<ChangeRequestSummary> listForProject(UUID projectId) {
        log.info("listForProject - start: project={}", projectId);
        if (!projectRepository.existsById(projectId)) {
            throw new AppException(ErrorCode.PROJECT_NOT_FOUND);
        }
        List<ChangeRequestSummary> list = changeRequestRepository.findByProjectIdOrderBySeqDesc(projectId).stream()
                .map(changeRequestMapper::toSummary)
                .toList();
        log.info("listForProject - end: project={} count={}", projectId, list.size());
        return list;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public ChangeRequestDetail getDetail(UUID crId) {
        log.info("getDetail - start: cr={}", crId);
        ChangeRequest cr = changeRequestRepository.findById(crId)
                .orElseThrow(() -> new AppException(ErrorCode.CHANGE_REQUEST_NOT_FOUND));
        List<ChangeRequestAttachment> attachments =
                attachmentRepository.findByChangeRequestIdOrderByCreatedAtAsc(crId);
        // the CR deposit invoice exists only after the Orivo signature and when the deposit is > 0 (US-30)
        Invoice depositInvoice = invoiceRepository.findFirstByChangeRequestIdAndKind(crId, InvoiceKind.DEPOSIT)
                .orElse(null);
        // the CR balance invoice exists only after completion and when price - deposit > 0 (US-65)
        Invoice balanceInvoice = invoiceRepository.findFirstByChangeRequestIdAndKind(crId, InvoiceKind.FINAL_BALANCE)
                .orElse(null);
        ChangeRequestDetail detail = changeRequestMapper.toDetail(cr, attachments, depositInvoice, balanceInvoice,
                CallerRole.isAdmin());
        log.info("getDetail - end: cr={}", crId);
        return detail;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public AttachmentFile getAttachment(UUID crId, UUID attachmentId) {
        log.info("getAttachment - start: cr={} attachment={}", crId, attachmentId);
        ChangeRequestAttachment attachment = attachmentRepository.findByIdAndChangeRequestId(attachmentId, crId)
                .orElseThrow(() -> new AppException(ErrorCode.CHANGE_REQUEST_ATTACHMENT_NOT_FOUND));
        // STORAGE_OBJECT_NOT_FOUND (404) passes through when the object is gone
        StorageService.StoredObject object = storageService.getObject(attachment.getStorageKey());
        String contentType = attachment.getContentType() != null ? attachment.getContentType()
                : object.contentType();
        log.info("getAttachment - end: cr={} attachment={}", crId, attachmentId);
        return new AttachmentFile(object.content(), contentType, attachment.getName());
    }

    /** Read-only checks before any upload; repeated under the project row lock in the insert transaction. */
    private void precheckProject(UUID projectId, UUID actorId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_NOT_FOUND));
        User owner = project.getCustomer();
        if (owner == null || actorId == null || !actorId.equals(owner.getId())) {
            log.warn("precheckProject - rejected project={}: caller is not the owner", projectId);
            throw new AppException(ErrorCode.FORBIDDEN_ACCESS);
        }
        ChangeRequestInput.requireCreatable(project);
    }

    private ChangeRequestCreationTx.StoredAttachment upload(UUID projectId, UUID crId,
                                                             ChangeRequestInput.ValidatedFile validated) {
        MultipartFile file = validated.file();
        String key = StorageKeys.changeRequestAttachment(projectId, crId, validated.type().extension());
        try {
            storageService.uploadWithKey(file, key, validated.type().mimeType());
        } catch (IOException e) {
            log.error("upload - failed to upload an attachment of cr {}", crId, e);
            throw new AppException(ErrorCode.FILE_UPLOAD_FAILED);
        }
        return new ChangeRequestCreationTx.StoredAttachment(FileNames.sanitize(file.getOriginalFilename()),
                validated.type().mimeType(), validated.kind(), file.getSize(), key);
    }

    private void deleteQuietly(UUID projectId, UUID crId, List<ChangeRequestCreationTx.StoredAttachment> stored) {
        for (ChangeRequestCreationTx.StoredAttachment attachment : stored) {
            try {
                storageService.delete(attachment.storageKey());
            } catch (RuntimeException e) {
                log.warn("deleteQuietly - could not delete an attachment of project={} cr={}: {}",
                        projectId, crId, e.getClass().getSimpleName());
            }
        }
        if (!stored.isEmpty()) {
            log.warn("deleteQuietly - cleaned up {} uploaded attachment(s) of project={} cr={}",
                    stored.size(), projectId, crId);
        }
    }
}
