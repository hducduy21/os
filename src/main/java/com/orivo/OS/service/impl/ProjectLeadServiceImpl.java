package com.orivo.OS.service.impl;

import com.orivo.OS.dto.request.ProjectLeadRequest;
import com.orivo.OS.dto.response.ProjectLeadDetail;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.enums.ProjectLeadSource;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ProjectLeadRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.ProjectLeadFields;
import com.orivo.OS.service.ProjectLeadMapper;
import com.orivo.OS.service.ProjectLeadService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Default {@link ProjectLeadService}. Logs carry lead ids only, never contact data, texts or notes.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectLeadServiceImpl implements ProjectLeadService {

    private final ProjectLeadRepository leadRepository;
    private final UserRepository userRepository;
    private final ProjectLeadMapper mapper;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ProjectLeadDetail create(ProjectLeadRequest request, UUID adminId) {
        log.info("create - start");
        ProjectLead lead = ProjectLead.builder()
                .source(ProjectLeadSource.ADMIN)
                .status(ProjectLeadStatus.DRAFT)
                .build();
        ProjectLeadFields.apply(request, lead, false);
        lead.setCreatedBy(userRepository.getReferenceById(adminId));
        ProjectLead saved = leadRepository.save(lead);
        log.info("create - end: lead={}", saved.getId());
        return mapper.toDetail(saved);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public ProjectLeadDetail get(UUID leadId) {
        log.info("get - start: lead={}", leadId);
        ProjectLead lead = leadRepository.findById(leadId)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_LEAD_NOT_FOUND));
        ProjectLeadDetail detail = mapper.toDetail(lead);
        log.info("get - end: lead={}", leadId);
        return detail;
    }
}
