package com.orivo.OS.service.impl;

import com.orivo.OS.config.LeadProperties;
import com.orivo.OS.dto.request.WebsiteLeadRequest;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.ProjectLeadSource;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.entity.enums.ProjectTimeline;
import com.orivo.OS.repository.ProjectLeadRepository;
import com.orivo.OS.service.ClientIps;
import com.orivo.OS.service.CustomerCountries;
import com.orivo.OS.service.EmailNormalizer;
import com.orivo.OS.service.NotificationEvents;
import com.orivo.OS.service.ProjectLeadFields;
import com.orivo.OS.service.RequestRateLimiter;
import com.orivo.OS.service.WebsiteLeadService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Default {@link WebsiteLeadService}. Honeypot hits use up the rate limit too. Logs carry the lead id only, never
 * contact data, the description or the client address.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WebsiteLeadServiceImpl implements WebsiteLeadService {

    /** Rate limit bucket of the form. */
    static final String SUBMIT_BUCKET = "lead-submit";

    private final ProjectLeadRepository leadRepository;
    private final RequestRateLimiter rateLimiter;
    private final LeadProperties properties;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void submit(WebsiteLeadRequest request, String clientIp) {
        log.info("submit - start");
        rateLimiter.acquire(SUBMIT_BUCKET, ClientIps.keyOf(clientIp), properties.getSubmitMaxPerIp(),
                properties.getSubmitWindow());
        if (request.getReferralNote() != null && !request.getReferralNote().isBlank()) {
            log.info("submit - end: honeypot filled, nothing stored");
            return;
        }
        CustomerCountry country = CustomerCountries.parse(request.getCountry(), CustomerCountry.DEFAULT);
        ProjectLead saved = leadRepository.save(ProjectLead.builder()
                .source(ProjectLeadSource.WEBSITE)
                .status(ProjectLeadStatus.NEW)
                .contactEmail(ProjectLeadFields.clean(EmailNormalizer.normalize(request.getEmail())))
                .contactPhone(ProjectLeadFields.clean(request.getPhone()))
                .type(request.getType())
                .country(country)
                .budgetCurrency(country.defaultCurrency().toBudgetCurrency())
                .description(ProjectLeadFields.multiline(request.getDescription()))
                .timeline(request.getTimeline() == null ? ProjectTimeline.ORIVO_ESTIMATE : request.getTimeline())
                .build());
        // delivered to ACTIVE admins after commit, in-app only
        eventPublisher.publishEvent(NotificationEvents.leadCreated(saved));
        log.info("submit - end: lead={}", saved.getId());
    }
}
