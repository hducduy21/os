package com.fis.OS.service.impl;

import com.fis.OS.dto.report.ContractReportData;
import com.fis.OS.entity.Project;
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
import net.sf.jasperreports.engine.data.JRBeanCollectionDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * JasperReports implementation of {@link ContractPdfService}. The template is compiled once on
 * first use and cached; a missing template is not cached, so it is looked up again on the next call.
 *
 * @author Claude Code
 */
@Slf4j
@Service
public class JasperContractPdfService implements ContractPdfService {

    /** Default template location; override with {@code app.contract.template-location}. */
    public static final String DEFAULT_TEMPLATE_LOCATION = "classpath:reports/contract.jrxml";

    private final ResourceLoader resourceLoader;
    private final PdfPlaceholderLocator placeholderLocator;
    private final Clock clock;
    private final String templateLocation;
    private volatile JasperReport compiledTemplate;

    /**
     * Creates the service.
     *
     * @param resourceLoader     loads the template resource
     * @param placeholderLocator checks the rendered PDF for signature placeholders
     * @param clock              source of the contract date
     * @param templateLocation   Spring resource location of the .jrxml template
     */
    public JasperContractPdfService(ResourceLoader resourceLoader,
                                    PdfPlaceholderLocator placeholderLocator,
                                    Clock clock,
                                    @Value("${app.contract.template-location:" + DEFAULT_TEMPLATE_LOCATION + "}")
                                    String templateLocation) {
        this.resourceLoader = resourceLoader;
        this.placeholderLocator = placeholderLocator;
        this.clock = clock;
        this.templateLocation = templateLocation;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] render(Project project) {
        log.info("render - start: project={}", project.getId());
        JasperReport report = getCompiledTemplate();
        ContractReportData data = ContractReportData.from(project, LocalDate.now(clock));
        byte[] pdf;
        try {
            JasperPrint print = JasperFillManager.fillReport(
                    report, data.toParameters(), new JRBeanCollectionDataSource(List.of(data)));
            pdf = JasperExportManager.exportReportToPdf(print);
        } catch (JRException | JRRuntimeException e) {
            log.error("render - Jasper fill/export failed for project {}", project.getId(), e);
            throw new AppException(ErrorCode.CONTRACT_GENERATION_FAILED, e);
        }
        verifyPlaceholders(pdf, project);
        log.info("render - end: project={}, bytes={}", project.getId(), pdf.length);
        return pdf;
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

    private void verifyPlaceholders(byte[] pdf, Project project) {
        for (String placeholder : List.of(CUSTOMER_SIGN_PLACEHOLDER, FIS_SIGN_PLACEHOLDER)) {
            boolean found;
            try {
                found = placeholderLocator.findFirst(pdf, placeholder).isPresent();
            } catch (IOException e) {
                log.error("verifyPlaceholders - rendered PDF unreadable for project {}", project.getId(), e);
                throw new AppException(ErrorCode.CONTRACT_GENERATION_FAILED, e);
            }
            if (!found) {
                log.error("verifyPlaceholders - placeholder '{}' missing in rendered contract of project {}; "
                        + "fix reports/contract.jrxml", placeholder, project.getId());
                throw new AppException(ErrorCode.CONTRACT_GENERATION_FAILED);
            }
        }
    }
}
