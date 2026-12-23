package com.orivo.OS.service.impl;

import com.orivo.OS.dto.report.ContractTemplateData;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.ContractPdfService;
import com.orivo.OS.service.DocumentTemplates;
import com.orivo.OS.service.JasperPdfRenderer;
import com.orivo.OS.service.PdfPlaceholderLocator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * JasperReports implementation of {@link ContractPdfService}. {@link DocumentTemplates} chooses the template;
 * compile (once per location, cached), JSON fill, export and the placeholder check are done by
 * {@link JasperPdfRenderer} (US-27-BE-1): missing template -> {@code CONTRACT_TEMPLATE_MISSING}, any other failure or
 * a missing {@code cus_sign_place}/{@code orivo_sign_place}/{@code sign_place} -> {@code CONTRACT_GENERATION_FAILED}.
 *
 * @author Claude Code
 */
@Slf4j
@Service
public class JasperContractPdfService implements ContractPdfService {

    private static final List<String> REQUIRED_TOKENS =
            List.of(CUSTOMER_SIGN_PLACEHOLDER, ORIVO_SIGN_PLACEHOLDER, SIGN_PLACE_PLACEHOLDER);

    private final JasperPdfRenderer renderer;
    private final DocumentTemplates templates;

    /**
     * Creates the service on the shared renderer.
     *
     * @param renderer  the shared Jasper renderer
     * @param templates chooses the template
     */
    @Autowired
    public JasperContractPdfService(JasperPdfRenderer renderer, DocumentTemplates templates) {
        this.renderer = renderer;
        this.templates = templates;
    }

    /**
     * Creates the service with its own renderer (standalone use, e.g. tests).
     *
     * @param resourceLoader     loads the template resource
     * @param placeholderLocator checks the rendered PDF for placeholders
     * @param templates          chooses the template
     */
    public JasperContractPdfService(ResourceLoader resourceLoader, PdfPlaceholderLocator placeholderLocator,
                                    DocumentTemplates templates) {
        this(new JasperPdfRenderer(resourceLoader, placeholderLocator), templates);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] render(ContractTemplateData data, ProjectContractType type, CustomerCountry country) {
        String number = data.contract() != null ? data.contract().number() : null;
        log.info("render - start: contract={} type={} country={}", number, type, country);
        byte[] pdf = renderer.render(templates.contract(type, country), data, REQUIRED_TOKENS,
                ErrorCode.CONTRACT_TEMPLATE_MISSING, "contract " + number);
        log.info("render - end: contract={}, bytes={}", number, pdf.length);
        return pdf;
    }
}
