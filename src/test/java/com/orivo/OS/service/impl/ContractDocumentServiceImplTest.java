package com.orivo.OS.service.impl;

import com.orivo.OS.dto.response.ContractDocumentResponse;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.ChangeRequestStatus;
import com.orivo.OS.entity.enums.ContractDocumentStatus;
import com.orivo.OS.entity.enums.ContractDocumentType;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.ContractRepository;
import com.orivo.OS.repository.ProjectRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.orivo.OS.service.impl.ChangeRequestActionFixture.assertError;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link ContractDocumentServiceImpl} (US-61).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ContractDocumentServiceImplTest {

    private static final LocalDateTime AT = LocalDateTime.of(2026, 12, 1, 8, 30);

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ContractRepository contractRepository;
    @Mock
    private ChangeRequestRepository changeRequestRepository;
    @InjectMocks
    private ContractDocumentServiceImpl service;

    private final UUID projectId = UUID.randomUUID();
    private final Project project = Project.builder().id(projectId).status(ProjectStatus.ACTIVE).build();

    @Test
    void list_unknownProject_is404() {
        when(projectRepository.findById(projectId)).thenReturn(Optional.empty());

        assertError(() -> service.list(projectId), ErrorCode.PROJECT_NOT_FOUND);

        verifyNoInteractions(contractRepository, changeRequestRepository);
    }

    @Test
    void list_contractFirstThenAppendicesWithAFileInRepositoryOrder() {
        project.setCustomerSignedAt(AT);
        project.setIdentityVerifiedAt(AT);
        ChangeRequest first = cr(1, "appendix-1.pdf");
        first.setTitle("Export");
        first.setAppendixGeneratedAt(AT);
        first.setCustomerSignedAt(AT);
        stub(Contract.builder().contractNumber("FP-1").fileKey("contract.pdf").generatedAt(AT).build(),
                List.of(first, cr(2, null), cr(3, "  "), cr(4, "appendix-4.pdf")));

        List<ContractDocumentResponse> documents = service.list(projectId);

        assertThat(documents).extracting(ContractDocumentResponse::getCode).containsExactly("FP-1", "CR-01", "CR-04");
        ContractDocumentResponse contract = documents.get(0);
        assertThat(contract.getType()).isEqualTo(ContractDocumentType.CONTRACT);
        assertThat(contract.getChangeRequestId()).isNull();
        assertThat(contract.getStatus()).isEqualTo(ContractDocumentStatus.AWAITING_ORIVO_SIGNATURE);
        assertThat(contract.getGeneratedAt()).isEqualTo(AT.toInstant(ZoneOffset.UTC));
        ContractDocumentResponse appendix = documents.get(1);
        assertThat(appendix.getType()).isEqualTo(ContractDocumentType.APPENDIX);
        assertThat(appendix.getChangeRequestId()).isEqualTo(first.getId());
        assertThat(appendix.getTitle()).isEqualTo("Export");
        assertThat(appendix.getStatus()).isEqualTo(ContractDocumentStatus.AWAITING_IDENTITY_VERIFICATION);
        assertThat(appendix.getCustomerSignedAt()).isEqualTo(AT.toInstant(ZoneOffset.UTC));
        assertThat(appendix.getOrivoSignedAt()).isNull();
    }

    @Test
    void list_noContractRecordAndNoAppendix_isEmpty() {
        stub(null, List.of());

        assertThat(service.list(projectId)).isEmpty();
    }

    @Test
    void list_contractRecordWithoutFile_isExcluded() {
        stub(Contract.builder().contractNumber("FP-1").build(), List.of(cr(1, "a.pdf")));

        assertThat(service.list(projectId)).extracting(ContractDocumentResponse::getCode).containsExactly("CR-01");
    }

    @ParameterizedTest
    @EnumSource(value = ChangeRequestStatus.class, names = {"CANCELLED", "REJECTED"})
    void list_closedCr_unsignedAppendixIsCancelledButSignedStaysSigned(ChangeRequestStatus status) {
        ChangeRequest unsigned = cr(1, "a.pdf");
        unsigned.setStatus(status);
        ChangeRequest signed = cr(2, "b.pdf");
        signed.setStatus(status);
        signed.setOrivoSignedAt(AT);
        stub(null, List.of(unsigned, signed));

        assertThat(service.list(projectId)).extracting(ContractDocumentResponse::getStatus)
                .containsExactly(ContractDocumentStatus.CANCELLED, ContractDocumentStatus.FULLY_SIGNED);
    }

    @Test
    void list_cancelledProject_closesUnsignedContractAndAppendix() {
        project.setStatus(ProjectStatus.CANCELLED);
        stub(Contract.builder().contractNumber("FP-1").fileKey("c.pdf").build(), List.of(cr(1, "a.pdf")));

        assertThat(service.list(projectId)).extracting(ContractDocumentResponse::getStatus)
                .containsOnly(ContractDocumentStatus.CANCELLED).hasSize(2);
    }

    private void stub(Contract contract, List<ChangeRequest> crs) {
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(project));
        when(contractRepository.findByProjectId(projectId)).thenReturn(Optional.ofNullable(contract));
        when(changeRequestRepository.findByProjectIdOrderBySeqAsc(projectId)).thenReturn(crs);
    }

    private ChangeRequest cr(int seq, String fileKey) {
        return ChangeRequest.builder().id(UUID.randomUUID()).seq(seq).project(project)
                .status(ChangeRequestStatus.ACTIVE).appendixFileKey(fileKey).build();
    }
}
