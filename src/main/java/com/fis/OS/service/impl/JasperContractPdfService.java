package com.fis.OS.service.impl;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fis.OS.dto.report.ContractTemplateData;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.service.ContractPdfService;
import com.fis.OS.service.PdfPlaceholderLocator;
import lombok.extern.slf4j.Slf4j;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRRuntimeException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.json.data.JsonDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;

/**
 * JasperReports implementation of {@link ContractPdfService}. The template data is serialized to JSON and
 * passed as a {@link JsonDataSource} (the report's own JSON query is then not executed). The template is
 * compiled once on first use (Groovy expressions via jasperreports-groovy) and cached; a missing template is
 * not cached, so it is looked up again on the next call.
 *
 * @author Claude Code
 */
@Slf4j
@Service
public class JasperContractPdfService implements ContractPdfService {

    /** Default template location; override with {@code app.contract.template-location}. */
    public static final String DEFAULT_TEMPLATE_LOCATION = "classpath:reports/contract.jrxml";

    /** Dedicated mapper: independent of the web serialization settings, keeps nulls. */
    private static final ObjectMapper JSON = new ObjectMapper()
            .setSerializationInclusion(JsonInclude.Include.ALWAYS);

    private final ResourceLoader resourceLoader;
    private final PdfPlaceholderLocator placeholderLocator;
    private final String templateLocation;
    private volatile JasperReport compiledTemplate;

    /**
     * Creates the service.
     *
     * @param resourceLoader     loads the template resource
     * @param placeholderLocator checks the rendered PDF for signature placeholders
     * @param templateLocation   Spring resource location of the .jrxml template
     */
    public JasperContractPdfService(ResourceLoader resourceLoader,
                                    PdfPlaceholderLocator placeholderLocator,
                                    @Value("${app.contract.template-location:" + DEFAULT_TEMPLATE_LOCATION + "}")
                                    String templateLocation) {
        this.resourceLoader = resourceLoader;
        this.placeholderLocator = placeholderLocator;
        this.templateLocation = templateLocation;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] render(ContractTemplateData data) {
        String number = data.contract() != null ? data.contract().number() : null;
        log.info("render - start: contract={}", number);
        JasperReport report = getCompiledTemplate();
        byte[] json = toJson(data, number);
        byte[] pdf;
        try {
            JsonDataSource dataSource = new JsonDataSource(new ByteArrayInputStream(json));
            JasperPrint print = JasperFillManager.fillReport(report, new HashMap<>(), dataSource);
            pdf = JasperExportManager.exportReportToPdf(print);
        } catch (JRException | JRRuntimeException e) {
            log.error("render - Jasper fill/export failed for contract {}", number, e);
            throw new AppException(ErrorCode.CONTRACT_GENERATION_FAILED, e);
        }
        verifyPlaceholders(pdf, number);
        log.info("render - end: contract={}, bytes={}", number, pdf.length);
        return pdf;
    }

    /**
     * Serializes the template data; null values are written as JSON null (never omitted, never "null" text).
     */
    private static byte[] toJson(ContractTemplateData data, String number) {
        try {
            return JSON.writeValueAsBytes(data);
        } catch (JsonProcessingException e) {
            log.error("toJson - template data of contract {} not serializable", number, e);
            throw new AppException(ErrorCode.CONTRACT_GENERATION_FAILED, e);
        }
    }

    private JasperReport getCompiledTemplate() {
        JasperReport cached = compiledTemplate;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (compiledTemplate == null) {
                compiledTemplate = compileTemplate();
            }
            return compiledTemplate;
        }
    }

    private JasperReport compileTemplate() {
        log.info("compileTemplate - start: location={}", templateLocation);
        Resource resource = resourceLoader.getResource(templateLocation);
        if (!resource.exists()) {
            log.error("compileTemplate - contract template not found at {}", templateLocation);
            throw new AppException(ErrorCode.CONTRACT_TEMPLATE_MISSING);
        }
        try (InputStream in = resource.getInputStream()) {
            JasperReport report = JasperCompileManager.compileReport(in);
            log.info("compileTemplate - end: location={}", templateLocation);
            return report;
        } catch (JRException | JRRuntimeException | IOException e) {
            log.error("compileTemplate - failed to compile contract template {}", templateLocation, e);
            throw new AppException(ErrorCode.CONTRACT_GENERATION_FAILED, e);
        }
    }

    private void verifyPlaceholders(byte[] pdf, String number) {
        for (String placeholder : List.of(CUSTOMER_SIGN_PLACEHOLDER, FIS_SIGN_PLACEHOLDER)) {
            boolean found;
            try {
                found = placeholderLocator.findFirstToken(pdf, placeholder).isPresent();
            } catch (IOException e) {
                log.error("verifyPlaceholders - rendered PDF unreadable for contract {}", number, e);
                throw new AppException(ErrorCode.CONTRACT_GENERATION_FAILED, e);
            }
            if (!found) {
                log.error("verifyPlaceholders - placeholder '{}' missing in rendered contract {}; "
                        + "fix reports/contract.jrxml", placeholder, number);
                throw new AppException(ErrorCode.CONTRACT_GENERATION_FAILED);
            }
        }
    }
}
