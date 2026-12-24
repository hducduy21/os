package com.orivo.OS.service.impl;

import com.orivo.OS.dto.report.AppendixTemplateData;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.AppendixPdfService;
import com.orivo.OS.service.ContractSigningTx;
import com.orivo.OS.service.DocumentTemplates;
import com.orivo.OS.service.JasperPdfRenderer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * JasperReports implementation of {@link AppendixPdfService} on the shared {@link JasperPdfRenderer}
 * (US-27-BE-1, SD-epic-4 §6). {@link DocumentTemplates} chooses the template by project country
 * (US-136); missing -> {@code APPENDIX_TEMPLATE_MISSING}; render error or any of
 * the three tokens missing -> {@code CONTRACT_GENERATION_FAILED}.
 *
 * @author Claude Code
 */
@Slf4j
@Service
public class JasperAppendixPdfService implements AppendixPdfService {

    /** Hidden tokens every rendered appendix must contain (signature boxes and the place of signing). */
    public static final List<String> REQUIRED_TOKENS = List.of(ContractSigningTx.CUSTOMER_SIGN_TOKEN,
            ContractSigningTx.ORIVO_SIGN_TOKEN, ContractSigningTx.SIGN_PLACE_TOKEN);

    private final JasperPdfRenderer renderer;
    private final DocumentTemplates templates;

    /**
     * Creates the service.
     *
     * @param renderer  the shared Jasper renderer
     * @param templates chooses the template
     */
    public JasperAppendixPdfService(JasperPdfRenderer renderer, DocumentTemplates templates) {
        this.renderer = renderer;
        this.templates = templates;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] render(AppendixTemplateData data, CustomerCountry country) {
        String code = data.appendix() != null ? data.appendix().code() : null;
        log.info("render - start: appendix={} country={}", code, country);
        byte[] pdf = renderer.render(templates.appendix(country), data, REQUIRED_TOKENS, ErrorCode.APPENDIX_TEMPLATE_MISSING,
                "appendix " + code);
        log.info("render - end: appendix={} bytes={}", code, pdf.length);
        return pdf;
    }
}
