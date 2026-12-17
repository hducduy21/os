package com.orivo.OS.service.impl;

import com.orivo.OS.dto.report.ContractTemplateData;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.ContractPdfService;
import com.orivo.OS.service.PdfPlaceholderLocator;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit tests of {@link JasperContractPdfService} using {@code reports/contract-sample.jrxml}.
 *
 * @author Claude Code
 */
class JasperContractPdfServiceTest {

    private static final String LOCATION = "classpath:reports/test.jrxml";

    private final ResourceLoader resourceLoader = mock(ResourceLoader.class);
    private final PdfPlaceholderLocator locator = new PdfPlaceholderLocator();

    @Test
    void render_sampleTemplate_producesFilledPdfWithBothPlaceholders() throws IOException {
        templateIs(sample());

        byte[] pdf = service(locator).render(data());

        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(new PDFTextStripper().getText(document))
                    .contains("HỢP ĐỒNG DỊCH VỤ", "FP-2026-0001", "03/12/2026", "Cửa hàng hoa",
                            "Hoa Tươi", "household", "12.000.000", "6.000.000", "45 ngày")
                    .doesNotContain("null");
        }
        assertThat(locator.findFirstToken(pdf, ContractPdfService.CUSTOMER_SIGN_PLACEHOLDER)).isPresent();
        assertThat(locator.findFirstToken(pdf, ContractPdfService.ORIVO_SIGN_PLACEHOLDER)).isPresent();
    }

    @Test
    void render_twice_compilesTemplateOnce() {
        templateIs(sample());
        JasperContractPdfService service = service(locator);

        service.render(data());
        service.render(data());

        verify(resourceLoader, times(1)).getResource(LOCATION);
    }

    @Test
    void render_missingTemplate_throwsAndLooksItUpAgainNextTime() {
        templateIs(new ClassPathResource("reports/does-not-exist.jrxml"));
        JasperContractPdfService service = service(locator);

        assertError(service, ErrorCode.CONTRACT_TEMPLATE_MISSING);
        templateIs(sample());

        assertThat(service.render(data())).isNotEmpty();
    }

    @Test
    void render_invalidTemplate_throwsGenerationFailed() {
        templateIs(new ByteArrayResource("not a jrxml".getBytes(StandardCharsets.UTF_8)));

        assertError(service(locator), ErrorCode.CONTRACT_GENERATION_FAILED);
    }

    @Test
    void render_templateWithoutAPlaceholder_throwsGenerationFailed() throws IOException {
        String jrxml = sample().getContentAsString(StandardCharsets.UTF_8)
                .replace("<![CDATA[orivo_sign_place]]>", "<![CDATA[no placeholder]]>");
        templateIs(new ByteArrayResource(jrxml.getBytes(StandardCharsets.UTF_8)));

        assertError(service(locator), ErrorCode.CONTRACT_GENERATION_FAILED);
    }

    @Test
    void render_unreadableOutput_throwsGenerationFailed() throws IOException {
        templateIs(sample());
        PdfPlaceholderLocator failing = mock(PdfPlaceholderLocator.class);
        when(failing.findFirstToken(any(), anyString())).thenThrow(new IOException("broken"));

        assertError(service(failing), ErrorCode.CONTRACT_GENERATION_FAILED);
    }

    @Test
    void render_emptyLocatorResult_throwsGenerationFailed() throws IOException {
        templateIs(sample());
        PdfPlaceholderLocator empty = mock(PdfPlaceholderLocator.class);
        when(empty.findFirstToken(any(), anyString())).thenReturn(Optional.empty());

        assertError(service(empty), ErrorCode.CONTRACT_GENERATION_FAILED);
    }

    private static Resource sample() {
        return new ClassPathResource("reports/contract-sample.jrxml");
    }

    private void templateIs(Resource resource) {
        when(resourceLoader.getResource(LOCATION)).thenReturn(resource);
    }

    private JasperContractPdfService service(PdfPlaceholderLocator placeholderLocator) {
        return new JasperContractPdfService(resourceLoader, placeholderLocator, LOCATION);
    }

    private static ContractTemplateData data() {
        return new ContractTemplateData(
                new ContractTemplateData.Contract("FP-2026-0001", "03/12/2026"),
                new ContractTemplateData.Customer("household", "Hoa Tươi", "Đà Nẵng", null, null, null,
                        null, null, null, null, null),
                ContractTemplateData.Provider.EMPTY,
                new ContractTemplateData.Project("PRJ-001", "Cửa hàng hoa", "WEBSITE", null, null, null, null,
                        false, "12.000.000", "VND", 45),
                new ContractTemplateData.Invoice("6.000.000", "6.000.000"),
                List.of(), List.of(),
                new ContractTemplateData.Entity("household", "Hoa Tươi", "Đà Nẵng", null, null, null, null),
                ContractTemplateData.User.EMPTY);
    }

    private static void assertError(JasperContractPdfService service, ErrorCode code) {
        assertThatThrownBy(() -> service.render(data()))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(code);
    }
}
