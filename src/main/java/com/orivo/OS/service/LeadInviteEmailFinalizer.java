package com.orivo.OS.service;

import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.enums.ProjectLeadLinkState;
import com.orivo.OS.repository.ProjectLeadRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Optional;

/**
 * Puts the share URL into a claimed lead email right before it is sent (US-104, SD-epic-10 §4.4). The outbox stores
 * {@link #URL_PLACEHOLDER} only, so the table never holds a working link. The result must never be stored or logged.
 *
 * @author Claude Code
 */
@Component
@RequiredArgsConstructor
public class LeadInviteEmailFinalizer {

    /** Stands for the share URL in queued bodies; HTML escaping leaves it unchanged. */
    public static final String URL_PLACEHOLDER = "%%ORIVO_INVITE_URL%%";

    private final ProjectLeadRepository leadRepository;
    private final LeadLinkTokens linkTokens;
    private final PortalLinks portalLinks;
    private final Clock clock;

    /**
     * Returns the email ready to send.
     *
     * @param email the claimed email, already accepted by {@link EmailSendGuard}
     * @return the email itself when it does not belong to a lead, a copy with the URL filled in for a lead, or empty
     *         when the link stopped being active meanwhile
     */
    @Transactional(readOnly = true)
    public Optional<ClaimedEmail> finalizeForSend(ClaimedEmail email) {
        if (email.projectLeadId() == null) {
            return Optional.of(email);
        }
        return leadRepository.findById(email.projectLeadId())
                .filter(lead -> lead.linkState(AppTime.nowUtc(clock)) == ProjectLeadLinkState.ACTIVE)
                .map(ProjectLead::getLinkId)
                .map(linkId -> portalLinks.projectInvite(linkTokens.issue(linkId)))
                .map(url -> email.withBodies(
                        email.bodyText().replace(URL_PLACEHOLDER, url),
                        email.bodyHtml().replace(URL_PLACEHOLDER,
                                HtmlUtils.htmlEscape(url, StandardCharsets.UTF_8.name()))));
    }
}
