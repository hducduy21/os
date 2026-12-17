package com.orivo.OS.service;

import com.orivo.OS.dto.report.AppendixTemplateData;

/**
 * Renders the appendix PDF of a Change Request from the Jasper template {@code reports/appendix.jrxml}
 * (US-27-BE-1, SD-epic-4-change-request §6).
 *
 * @author Claude Code
 */
public interface AppendixPdfService {

    /**
     * Renders the appendix. The output is checked to contain the hidden tokens {@code cus_sign_place},
     * {@code orivo_sign_place} and {@code sign_place}.
     *
     * @param data the template data built by {@link AppendixTemplateDataBuilder}
     * @return the PDF bytes
     * @throws com.orivo.OS.exception.AppException {@code APPENDIX_TEMPLATE_MISSING} if the template does not exist,
     *         {@code CONTRACT_GENERATION_FAILED} on any render error or a missing token
     */
    byte[] render(AppendixTemplateData data);
}
