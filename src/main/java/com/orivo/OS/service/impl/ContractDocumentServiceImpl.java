package com.orivo.OS.service.impl;

import com.orivo.OS.dto.response.ContractDocumentResponse;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.ChangeRequestStatus;
import com.orivo.OS.entity.enums.ContractDocumentType;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.ContractRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.ChangeRequestMapper;
import com.orivo.OS.service.ContractDocumentService;
import com.orivo.OS.service.ContractDocumentStatusResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Default {@link ContractDocumentService}: built from DB records (the {@code contracts} record with a file and the
 * CRs with an appendix), never from a storage listing. Read-only.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ContractDocumentServiceImpl implements ContractDocumentService {

    private final ProjectRepository projectRepository;
    private final ContractRepository contractRepository;
    private final ChangeRequestRepository changeRequestRepository;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<ContractDocumentResponse> list(UUID projectId) {
        log.info("list - start: project={}", projectId);
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_NOT_FOUND));
        List<ContractDocumentResponse> documents = new ArrayList<>();
        contractRepository.findByProjectId(projectId)
                .filter(contract -> hasText(contract.getFileKey()))
                .ifPresent(contract -> documents.add(toContractDocument(project, contract)));
        for (ChangeRequest cr : changeRequestRepository.findByProjectIdOrderBySeqAsc(projectId)) {
            if (hasText(cr.getAppendixFileKey())) {
                documents.add(toAppendixDocument(cr));
            }
        }
        log.info("list - end: project={} documents={}", projectId, documents.size());
        return documents;
    }

    /**
     * Maps the main contract; the project carries the signing dates.
     */
    static ContractDocumentResponse toContractDocument(Project project, Contract contract) {
        boolean closed = project.getStatus() == ProjectStatus.CANCELLED;
        return ContractDocumentResponse.builder()
                .type(ContractDocumentType.CONTRACT)
                .code(contract.getContractNumber())
                .status(ContractDocumentStatusResolver.resolve(closed, project.getStep(), project.getCustomerSignedAt(),
                        project.getIdentityVerifiedAt(), project.getOrivoSignedAt()))
                .generatedAt(AppTime.toInstant(contract.getGeneratedAt()))
                .customerSignedAt(AppTime.toInstant(project.getCustomerSignedAt()))
                .identityVerifiedAt(AppTime.toInstant(project.getIdentityVerifiedAt()))
                .orivoSignedAt(AppTime.toInstant(project.getOrivoSignedAt()))
                .build();
    }

    /**
     * Maps a CR appendix; a CANCELLED/REJECTED CR, or a cancelled project, closes an unsigned appendix.
     */
    static ContractDocumentResponse toAppendixDocument(ChangeRequest cr) {
        Project project = cr.getProject();
        boolean closed = cr.getStatus() == ChangeRequestStatus.CANCELLED
                || cr.getStatus() == ChangeRequestStatus.REJECTED
                || (project != null && project.getStatus() == ProjectStatus.CANCELLED);
        return ContractDocumentResponse.builder()
                .type(ContractDocumentType.APPENDIX)
                .changeRequestId(cr.getId())
                .code(ChangeRequestMapper.code(cr.getSeq()))
                .title(cr.getTitle())
                .status(ContractDocumentStatusResolver.resolve(closed, cr.getStep(), cr.getCustomerSignedAt(),
                        cr.getIdentityVerifiedAt(), cr.getOrivoSignedAt()))
                .generatedAt(AppTime.toInstant(cr.getAppendixGeneratedAt()))
                .customerSignedAt(AppTime.toInstant(cr.getCustomerSignedAt()))
                .identityVerifiedAt(AppTime.toInstant(cr.getIdentityVerifiedAt()))
                .orivoSignedAt(AppTime.toInstant(cr.getOrivoSignedAt()))
                .build();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
