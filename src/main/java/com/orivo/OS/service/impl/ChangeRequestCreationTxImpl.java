package com.orivo.OS.service.impl;

import com.orivo.OS.dto.response.ChangeRequestDetail;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.ChangeRequestAttachment;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ChangeRequestStatus;
import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ChangeRequestAttachmentRepository;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.ChangeRequestCreationTx;
import com.orivo.OS.service.ChangeRequestInput;
import com.orivo.OS.service.ChangeRequestMapper;
import com.orivo.OS.service.NotificationEvents;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectMoney;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Default {@link ChangeRequestCreationTx}. Default propagation (like {@code ContractSigningTxImpl}): it runs on the
 * request's open-in-view {@code EntityManager}. The short project row lock serialises the numbering of concurrent
 * creates; {@code uk_change_requests_project_seq} is the safety net.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChangeRequestCreationTxImpl implements ChangeRequestCreationTx {

    private final ProjectRepository projectRepository;
    private final ChangeRequestRepository changeRequestRepository;
    private final ChangeRequestAttachmentRepository attachmentRepository;
    private final UserRepository userRepository;
    private final ProjectActivityService projectActivityService;
    private final ApplicationEventPublisher eventPublisher;
    private final ChangeRequestMapper changeRequestMapper;
    private final EntityManager entityManager;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ChangeRequestDetail insert(UUID projectId, UUID actorId, UUID crId, ChangeRequestInput.Text text,
                                      List<StoredAttachment> attachments) {
        log.info("insert - start: project={} cr={}", projectId, crId);
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_NOT_FOUND));
        entityManager.refresh(project, LockModeType.PESSIMISTIC_WRITE);
        User owner = project.getCustomer();
        if (owner == null || actorId == null || !actorId.equals(owner.getId())) {
            log.warn("insert - rejected project={}: caller is not the owner", projectId);
            throw new AppException(ErrorCode.FORBIDDEN_ACCESS);
        }
        ChangeRequestInput.requireCreatable(project);
        User actor = userRepository.findById(actorId).orElseThrow(() -> new AppException(ErrorCode.UNAUTHORIZED));

        int seq = changeRequestRepository.findMaxSeqByProjectId(projectId) + 1;
        ChangeRequest cr = ChangeRequest.builder()
                .id(crId)
                .project(project)
                .seq(seq)
                .title(text.title())
                .description(text.description())
                .stage(ProjectStage.REQUIREMENTS)
                .step(ProjectStep.REQUIREMENT_ANALYSIS)
                .status(ChangeRequestStatus.ACTIVE)
                .currency(ProjectMoney.currencyOf(project))
                .deposit(BigDecimal.ZERO)
                .build();
        cr = changeRequestRepository.saveAndFlush(cr);

        List<ChangeRequestAttachment> saved = new ArrayList<>(attachments.size());
        for (StoredAttachment stored : attachments) {
            saved.add(attachmentRepository.save(ChangeRequestAttachment.builder()
                    .changeRequest(cr)
                    .name(stored.name())
                    .contentType(stored.contentType())
                    .kind(stored.kind())
                    .fileSize(stored.fileSize())
                    .storageKey(stored.storageKey())
                    .build()));
        }
        String code = ChangeRequestMapper.code(seq);
        projectActivityService.record(project, actor, code + " created");
        eventPublisher.publishEvent(NotificationEvents.crCreated(cr, project, actorId));
        log.info("insert - end: project={} cr={} seq={} attachments={}", projectId, crId, seq, saved.size());
        return changeRequestMapper.toDetail(cr, saved, null);
    }
}
