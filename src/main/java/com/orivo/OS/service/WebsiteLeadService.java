package com.orivo.OS.service;

import com.orivo.OS.dto.request.WebsiteLeadRequest;

/**
 * Project requests sent from the public home page (US-107, SD-epic-10 §4.5).
 *
 * @author Claude Code
 */
public interface WebsiteLeadService {

    /**
     * Stores a website lead and notifies the admins in-app. A filled honeypot is accepted silently and stores nothing.
     *
     * @param request  the form data, already checked by Bean Validation
     * @param clientIp the client address used for the rate limit
     */
    void submit(WebsiteLeadRequest request, String clientIp);
}
