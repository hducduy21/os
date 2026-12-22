package com.orivo.OS.service.impl;

import com.orivo.OS.dto.request.ProjectLeadRequest;
import com.orivo.OS.dto.response.ProjectLeadDetail;
import com.orivo.OS.dto.response.ProjectLeadPage;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.enums.ProjectLeadSource;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ProjectLeadRepository;
import com.orivo.OS.repository.ProjectLeadSpecifications;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.ProjectLeadFields;
import com.orivo.OS.service.ProjectLeadMapper;
import com.orivo.OS.service.ProjectLeadService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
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

    /** Largest page size of the list. */
    static final int MAX_PAGE_SIZE = 100;
    /** Longest search text. */
    static final int MAX_QUERY_LENGTH = 255;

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
    public ProjectLeadPage list(ProjectLeadStatus status, ProjectLeadSource source, String q, int page, int size) {
        log.info("list - start: status={} source={} page={} size={}", status, source, page, size);
        boolean pageable = page >= 0 && size >= 1 && size <= MAX_PAGE_SIZE && (long) page * size <= Integer.MAX_VALUE;
        if (!pageable || (q != null && q.length() > MAX_QUERY_LENGTH)) {
            throw new AppException(ErrorCode.INVALID_REQUEST_PARAMETER);
        }
        Page<ProjectLead> result = leadRepository.findAll(
                ProjectLeadSpecifications.matching(status, source, ProjectLeadFields.clean(q)),
                PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"))));
        log.info("list - end: total={}", result.getTotalElements());
        return new ProjectLeadPage(result.getContent().stream().map(mapper::toSummary).toList(), page, size,
                result.getTotalElements(), result.getTotalPages());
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
