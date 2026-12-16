package com.fis.OS.service.impl;

import com.fis.OS.dto.response.ChangeRequestDetail;
import com.fis.OS.entity.Project;
import com.fis.OS.entity.User;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.ProjectRepository;
import com.fis.OS.service.ChangeRequestCreationTx;
import com.fis.OS.service.ChangeRequestInput;
import com.fis.OS.service.ChangeRequestService;
import com.fis.OS.service.FileNames;
import com.fis.OS.service.StorageKeys;
import com.fis.OS.service.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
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
