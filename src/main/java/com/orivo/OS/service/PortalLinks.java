package com.orivo.OS.service;

import com.orivo.OS.config.PortalProperties;
import com.orivo.OS.entity.enums.NotificationAudience;
import com.orivo.OS.entity.enums.NotificationLinkTarget;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Builds the portal links put into emails (SD-epic-5 §7) from {@code app.portal.base-url} and fixed frontend
 * paths, confirmed by FE in the US-48-FE-1 board note (customer settings opens the notifications tab). Links contain
 * only the base URL and UUIDs, never user text.
 *
 * @author Claude Code
 */
@Component
public class PortalLinks {

    static final String CUSTOMER_PROJECT = "/app/projects/";
    static final String CUSTOMER_PAYMENTS = "/app/payments";
    static final String CUSTOMER_SETTINGS = "/app/settings?tab=notifications";
    static final String ADMIN_PROJECT = "/admin/projects/";
    static final String ADMIN_LEADS = "/admin/leads";
    static final String ADMIN_PAYMENTS = "/admin/payments";
    static final String ADMIN_SETTINGS = "/admin/settings";
    /** Chat pages (US-58, default of Q-58-1; FE confirms in US-58-FE-1). */
    static final String CUSTOMER_CHAT = "/app/messages?channel=";
    static final String ADMIN_CHAT = "/admin/messages?channel=";

    /** Public invite page of a project lead (epic-10); the token travels in the fragment only. */
    static final String PROJECT_INVITE = "/project-invite#";

    private final String baseUrl;

    /**
     * Creates the link builder.
     *
     * @param properties the {@code app.portal.*} properties
     * @author Claude Code
     */
    public PortalLinks(PortalProperties properties) {
        this.baseUrl = normalizeBase(properties.getBaseUrl());
    }

    /**
     * Returns the page a notification of the given target opens.
     *
     * @param target    the type's link target
     * @param projectId the project id; when null a project target falls back to the portal root
     * @return the absolute URL
     * @author Claude Code
     */
    public String forTarget(NotificationLinkTarget target, UUID projectId) {
        return switch (target) {
            case CUSTOMER_PROJECT -> projectId == null ? root() : baseUrl + CUSTOMER_PROJECT + projectId;
            case CUSTOMER_PAYMENTS -> baseUrl + CUSTOMER_PAYMENTS;
            case ADMIN_PROJECT -> projectId == null ? root() : baseUrl + ADMIN_PROJECT + projectId;
            case ADMIN_PAYMENTS -> baseUrl + ADMIN_PAYMENTS;
            // CR types are in-app only (never emailed); fall back to the project page if ever rendered
            case CUSTOMER_CHANGE_REQUEST -> projectId == null ? root() : baseUrl + CUSTOMER_PROJECT + projectId;
            case ADMIN_CHANGE_REQUEST -> projectId == null ? root() : baseUrl + ADMIN_PROJECT + projectId;
            // in-app only and without a project: the list is the closest page
            case ADMIN_LEAD -> baseUrl + ADMIN_LEADS;
        };
    }

    /**
     * Returns the owner's page of one Change Request (US-120).
     *
     * @param projectId the project id
     * @param crId      the CR id
     * @return the absolute URL
     * @author Claude Code
     */
    public String customerChangeRequest(UUID projectId, UUID crId) {
        return baseUrl + CUSTOMER_PROJECT + projectId + "/change-requests/" + crId;
    }

    /**
     * Returns the notification-preferences page of the audience.
     *
     * @param audience the recipient audience
     * @return the absolute URL of the customer or admin settings page
     * @author Claude Code
     */
    public String preferences(NotificationAudience audience) {
        return baseUrl + (audience == NotificationAudience.ADMINS ? ADMIN_SETTINGS : CUSTOMER_SETTINGS);
    }

    /**
     * Returns the chat page of the audience opened on one conversation (US-58).
     *
     * @param audience  {@link NotificationAudience#ADMINS} for admins, else the customer portal
     * @param channelId the chat channel id; null opens the chat page without a conversation
     * @return the absolute URL
     * @author Claude Code
     */
    public String chat(NotificationAudience audience, UUID channelId) {
        String path = audience == NotificationAudience.ADMINS ? ADMIN_CHAT : CUSTOMER_CHAT;
        if (channelId == null) {
            return baseUrl + path.substring(0, path.indexOf('?'));
        }
        return baseUrl + path + channelId;
    }

    /**
     * Returns the public share URL of a project lead (US-103). The token is in the fragment, so browsers never send
     * it to a server or in a {@code Referer}. The result is a working credential: never log it.
     *
     * @param token the share token
     * @return the absolute URL
     * @author Claude Code
     */
    public String projectInvite(String token) {
        return baseUrl + PROJECT_INVITE + token;
    }

    /**
     * Returns the portal root.
     *
     * @return the base URL followed by {@code /}
     * @author Claude Code
     */
    public String root() {
        return baseUrl + "/";
    }

    private static String normalizeBase(String raw) {
        String base = raw == null || raw.isBlank() ? "http://localhost:5173" : raw.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }
}
