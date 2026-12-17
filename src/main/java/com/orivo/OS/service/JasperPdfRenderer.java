package com.orivo.OS.service;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRRuntimeException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.json.data.JsonDataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Generic JasperReports PDF renderer shared by the contract (US-20/US-37) and the Change Request appendix (US-27,
 * SD-epic-4 §6): the template data is serialized to JSON (own mapper, nulls kept) and passed as a
 * {@link JsonDataSource}; each template location is compiled lazily once and cached (a missing or broken template
 * is not cached, so it is looked up again on the next call); the exported PDF is checked to contain every required
 * hidden token as a whole token ({@link PdfPlaceholderLocator#findFirstToken}).
 *
 * <p>Errors: missing template -> the caller's {@code missingTemplateCode}; compile, fill, export, serialization
 * error, unreadable output or a missing token -> {@code CONTRACT_GENERATION_FAILED} (500).
 *
 * @author Claude Code
 */
@Slf4j
@Component
public class JasperPdfRenderer {

    /** Dedicated mapper: independent of the web serialization settings, keeps nulls. */
    private static final ObjectMapper JSON = new ObjectMapper()
            .setSerializationInclusion(JsonInclude.Include.ALWAYS);

    private final ResourceLoader resourceLoader;
    private final PdfPlaceholderLocator placeholderLocator;
    private final Map<String, JasperReport> compiled = new ConcurrentHashMap<>();

    /**
     * Creates the renderer.
     *
     * @param resourceLoader     loads the template resources
     * @param placeholderLocator checks the rendered PDF for the required tokens
     */
    @Autowired
    public JasperPdfRenderer(ResourceLoader resourceLoader, PdfPlaceholderLocator placeholderLocator) {
        this.resourceLoader = resourceLoader;
        this.placeholderLocator = placeholderLocator;
    }

    /**
     * Renders a template with the given data.
     *
     * @param location            Spring resource location of the {@code .jrxml} template
     * @param data                the template data (serialized to JSON, nulls kept)
     * @param requiredTokens      hidden tokens the rendered PDF must contain (whole-token match)
     * @param missingTemplateCode error code thrown when the template does not exist
     * @param label               short label for logs (e.g. the contract number or CR id); never personal data
     * @return the PDF bytes
     * @throws AppException {@code missingTemplateCode} or {@code CONTRACT_GENERATION_FAILED}
     */
    public byte[] render(String location, Object data, List<String> requiredTokens, ErrorCode missingTemplateCode,
                         String label) {
        log.info("render - start: location={} label={}", location, label);
        JasperReport report = compiledTemplate(location, missingTemplateCode);
        byte[] json = toJson(data, label);
        byte[] pdf;
        try {
            JsonDataSource dataSource = new JsonDataSource(new ByteArrayInputStream(json));
            JasperPrint print = JasperFillManager.fillReport(report, new HashMap<>(), dataSource);
            pdf = JasperExportManager.exportReportToPdf(print);
        } catch (JRException | JRRuntimeException e) {
            log.error("render - Jasper fill/export failed for {} ({})", label, location, e);
            throw new AppException(ErrorCode.CONTRACT_GENERATION_FAILED, e);
        }
        verifyTokens(pdf, requiredTokens, location, label);
        log.info("render - end: label={} bytes={}", label, pdf.length);
        return pdf;
    }

    private static byte[] toJson(Object data, String label) {
        try {
            return JSON.writeValueAsBytes(data);
        } catch (JsonProcessingException e) {
            log.error("toJson - template data of {} not serializable", label, e);
            throw new AppException(ErrorCode.CONTRACT_GENERATION_FAILED, e);
        }
    }

    private JasperReport compiledTemplate(String location, ErrorCode missingTemplateCode) {
        JasperReport cached = compiled.get(location);
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            JasperReport again = compiled.get(location);
            if (again != null) {
                return again;
            }
            JasperReport report = compile(location, missingTemplateCode);
            compiled.put(location, report);
            return report;
        }
    }

    private JasperReport compile(String location, ErrorCode missingTemplateCode) {
        log.info("compile - start: location={}", location);
        Resource resource = resourceLoader.getResource(location);
        if (!resource.exists()) {
            log.error("compile - template not found at {}", location);
            throw new AppException(missingTemplateCode);
        }
        try (InputStream in = resource.getInputStream()) {
            JasperReport report = JasperCompileManager.compileReport(in);
            log.info("compile - end: location={}", location);
            return report;
        } catch (JRException | JRRuntimeException | IOException e) {
            log.error("compile - failed to compile template {}", location, e);
            throw new AppException(ErrorCode.CONTRACT_GENERATION_FAILED, e);
        }
    }

    private void verifyTokens(byte[] pdf, List<String> requiredTokens, String location, String label) {
        for (String token : requiredTokens) {
            boolean found;
            try {
                found = placeholderLocator.findFirstToken(pdf, token).isPresent();
            } catch (IOException e) {
                log.error("verifyTokens - rendered PDF unreadable for {}", label, e);
                throw new AppException(ErrorCode.CONTRACT_GENERATION_FAILED, e);
            }
            if (!found) {
                log.error("verifyTokens - placeholder '{}' missing in rendered PDF of {}; fix {}", token, label,
                        location);
                throw new AppException(ErrorCode.CONTRACT_GENERATION_FAILED);
            }
        }
    }
}
