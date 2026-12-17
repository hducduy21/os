package com.orivo.OS.service.impl;

import com.orivo.OS.dto.report.ContractTemplateData;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.ContractPdfService;
import com.orivo.OS.service.JasperPdfRenderer;
import com.orivo.OS.service.PdfPlaceholderLocator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * JasperReports implementation of {@link ContractPdfService}. Delegates compile (once per location, cached),
 * JSON fill, export and the placeholder check to {@link JasperPdfRenderer} (US-27-BE-1); behaviour unchanged:
 * missing template -> {@code CONTRACT_TEMPLATE_MISSING}, any other failure or a missing
 * {@code cus_sign_place}/{@code orivo_sign_place} -> {@code CONTRACT_GENERATION_FAILED}.
 *
 * @author Claude Code
 */
@Slf4j
@Service
public class JasperContractPdfService implements ContractPdfService {

    /** Default template location; override with {@code app.contract.template-location}. */
    public static final String DEFAULT_TEMPLATE_LOCATION = "classpath:reports/contract.jrxml";

    private static final List<String> REQUIRED_TOKENS = List.of(CUSTOMER_SIGN_PLACEHOLDER, ORIVO_SIGN_PLACEHOLDER);

    private final JasperPdfRenderer renderer;
    private final String templateLocation;

    /**
     * Creates the service on the shared renderer.
     *
     * @param renderer         the shared Jasper renderer
     * @param templateLocation Spring resource location of the .jrxml template
     */
    @Autowired
    public JasperContractPdfService(JasperPdfRenderer renderer,
                                    @Value("${app.contract.template-location:" + DEFAULT_TEMPLATE_LOCATION + "}")
                                    String templateLocation) {
        this.renderer = renderer;
        this.templateLocation = templateLocation;
    }

    /**
     * Creates the service with its own renderer (standalone use, e.g. tests).
     *
     * @param resourceLoader     loads the template resource
     * @param placeholderLocator checks the rendered PDF for signature placeholders
     * @param templateLocation   Spring resource location of the .jrxml template
     */
    public JasperContractPdfService(ResourceLoader resourceLoader, PdfPlaceholderLocator placeholderLocator,
                                    String templateLocation) {
        this(new JasperPdfRenderer(resourceLoader, placeholderLocator), templateLocation);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] render(ContractTemplateData data) {
        String number = data.contract() != null ? data.contract().number() : null;
        log.info("render - start: contract={}", number);
        byte[] pdf = renderer.render(templateLocation, data, REQUIRED_TOKENS, ErrorCode.CONTRACT_TEMPLATE_MISSING,
                "contract " + number);
        log.info("render - end: contract={}, bytes={}", number, pdf.length);
        return pdf;
    }
}
