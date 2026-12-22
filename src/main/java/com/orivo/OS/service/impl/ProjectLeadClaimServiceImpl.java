package com.orivo.OS.service.impl;

import com.orivo.OS.dto.response.ProjectInviteClaimResponse;
import com.orivo.OS.entity.FeatureSpec;
import com.orivo.OS.entity.NonFunctionalRequirement;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectEntityInfo;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.ProjectLinks;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ProjectLeadLinkState;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ProjectLeadRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.LeadLinkTokens;
import com.orivo.OS.service.NotificationEvents;
import com.orivo.OS.service.ProjectLeadClaimService;
import com.orivo.OS.service.ProjectRegistrar;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * Default {@link ProjectLeadClaimService}. Concurrent claims serialize on the lead row lock; any failure rolls back
 * the project, its code and channel, and leaves the lead open. Never logs the token or lead data.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectLeadClaimServiceImpl implements ProjectLeadClaimService {

    private final LeadLinkTokens linkTokens;
    private final ProjectLeadRepository leadRepository;
    private final UserRepository userRepository;
    private final ProjectRegistrar projectRegistrar;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ProjectInviteClaimResponse claim(String token, UUID customerId) {
        log.info("claim - start");
        UUID linkId = linkTokens.verify(token).orElseThrow(ProjectLeadClaimServiceImpl::notAvailable);
        ProjectLead lead = leadRepository.findByLinkId(linkId)
                .orElseThrow(ProjectLeadClaimServiceImpl::notAvailable);
        entityManager.refresh(lead, LockModeType.PESSIMISTIC_WRITE);
        LocalDateTime now = AppTime.nowUtc(clock);
        ProjectLeadLinkState state = lead.linkState(now);
        // the link may have been replaced, revoked or cancelled while this call waited for the lock
        if (!linkId.equals(lead.getLinkId()) || state == ProjectLeadLinkState.REVOKED) {
            throw notAvailable();
        }
        if (lead.getStatus() == ProjectLeadStatus.CLAIMED) {
            if (!customerId.equals(lead.getClaimedBy().getId())) {
                log.warn("claim - rejected: lead={} claimed by another customer", lead.getId());
                throw new AppException(ErrorCode.PROJECT_LEAD_ALREADY_CLAIMED);
            }
            log.info("claim - end: lead={} already claimed by the caller", lead.getId());
            return new ProjectInviteClaimResponse(lead.getProject().getId(), false);
        }
        if (state == ProjectLeadLinkState.EXPIRED) {
            throw new AppException(ErrorCode.PROJECT_INVITE_EXPIRED);
        }
        User customer = userRepository.findById(customerId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        Project project = projectRegistrar.register(toProject(lead), customer);
        lead.setStatus(ProjectLeadStatus.CLAIMED);
        lead.setProject(project);
        lead.setClaimedBy(customer);
        lead.setClaimedAt(now);
        leadRepository.save(lead);
        // replaces projectCreated: admins get one in-app notification and no email
        eventPublisher.publishEvent(NotificationEvents.leadClaimed(lead, project, customerId));
        log.info("claim - end: lead={} projectId={}", lead.getId(), project.getId());
        return new ProjectInviteClaimResponse(project.getId(), true);
    }

    /** Copies all requirement data into new objects; contact details and internal notes stay on the lead. */
    private static Project toProject(ProjectLead lead) {
        return Project.builder()
                .name(lead.getName())
                .type(lead.getType())
                .description(lead.getDescription())
                .features(new ArrayList<>(lead.getFeatures()))
                .featureSpecs(copy(lead.getFeatureSpecs(), s -> FeatureSpec.builder().name(s.getName())
                        .description(s.getDescription()).acceptance(s.getAcceptance()).build()))
                .nonFunctional(copy(lead.getNonFunctional(), n -> NonFunctionalRequirement.builder()
                        .item(n.getItem()).requirement(n.getRequirement()).testMethod(n.getTestMethod()).build()))
                .currentWebsiteUrl(lead.getCurrentWebsiteUrl())
                // merging into an empty block gives a new object with every field
                .entity(lead.getEntity() == null ? null : new ProjectEntityInfo().merge(lead.getEntity()))
                .links(lead.getLinks() == null ? null : new ProjectLinks().merge(lead.getLinks()))
                .timeline(lead.getTimeline())
                .budget(lead.getBudget())
                .budgetCurrency(lead.getBudgetCurrency())
                .styleDescription(lead.getStyleDescription())
                .styleReferenceUrl(lead.getStyleReferenceUrl())
                .expectedUsers(lead.getExpectedUsers())
                .contractType(lead.getContractType())
                .nda(lead.isNda())
                .build();
    }

    private static <T> List<T> copy(List<T> source, UnaryOperator<T> copier) {
        List<T> result = new ArrayList<>();
        source.forEach(item -> result.add(copier.apply(item)));
        return result;
    }

    private static AppException notAvailable() {
        return new AppException(ErrorCode.PROJECT_INVITE_NOT_AVAILABLE);
    }
}
