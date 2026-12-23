package com.orivo.OS.service.impl;

import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.AppendixTemplateDataBuilder;
import com.orivo.OS.service.JasperPdfRenderer;
import com.orivo.OS.service.PdfPlaceholderLocator;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.DefaultResourceLoader;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static com.orivo.OS.service.impl.ChangeRequestActionFixture.assertError;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit and render tests of {@link JasperAppendixPdfService}: the sample and the real appendix template.
 *
 * @author Claude Code
 */
class JasperAppendixPdfServiceTest {

    private static final String SAMPLE = "classpath:reports/appendix-sample.jrxml";

    @ParameterizedTest
    @ValueSource(strings = {SAMPLE, JasperAppendixPdfService.DEFAULT_TEMPLATE_LOCATION})
    void render_template_printsDataAndAllTokens(String location) throws IOException {
        PdfPlaceholderLocator locator = new PdfPlaceholderLocator();

        byte[] pdf = service(locator, location).render(data());

        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(new PDFTextStripper().getText(document))
                    .contains("PHỤ LỤC HỢP ĐỒNG", "CR-01", "FP-2026-0001")
                    .doesNotContain("null", "Số hợp đồng", "kèm theo hợp đồng số");
        }
        for (String token : JasperAppendixPdfService.REQUIRED_TOKENS) {
            assertThat(locator.findFirstToken(pdf, token)).as(token).isPresent();
        }
    }

    @Test
    void render_realTemplate_printsTheSigningMethodClauseAs34() throws IOException {
        byte[] pdf = service(new PdfPlaceholderLocator(), JasperAppendixPdfService.DEFAULT_TEMPLATE_LOCATION)
                .render(data());

        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            String text = stripper.getText(document).replaceAll("[\\s\\u00A0]", "");
            assertThat(text).contains("3.4.Phươngthứcxácminhdanhtínhvàkýđiệntử:");
            for (int i = 0; i < SigningClause.SENTENCES.size(); i++) {
                assertThat(text).contains("3.4." + (i + 1) + "." + SigningClause.SENTENCES.get(i).replace(" ", ""));
            }
            assertThat(text.indexOf("3.3.")).isLessThan(text.indexOf("3.4."));
            assertThat(text.indexOf("3.4.5.")).isLessThan(text.indexOf("ĐẠIDIỆNBÊNA"));
        }
    }

    @Test
    void render_missingTemplate_throwsAppendixTemplateMissing() {
        JasperAppendixPdfService service = service(new PdfPlaceholderLocator(), "classpath:reports/none.jrxml");

        assertError(() -> service.render(data()), ErrorCode.APPENDIX_TEMPLATE_MISSING);
    }

    @Test
    void render_requiredTokenMissing_throwsGenerationFailed() throws IOException {
        PdfPlaceholderLocator locator = mock(PdfPlaceholderLocator.class);
        when(locator.findFirstToken(any(), anyString())).thenReturn(Optional.empty());
        JasperAppendixPdfService service = service(locator, SAMPLE);

        assertError(() -> service.render(data()), ErrorCode.CONTRACT_GENERATION_FAILED);
    }

    @Test
    void render_unreadablePdf_throwsGenerationFailed() throws IOException {
        PdfPlaceholderLocator locator = mock(PdfPlaceholderLocator.class);
        when(locator.findFirstToken(any(), eq("cus_sign_place"))).thenThrow(new IOException("broken"));
        JasperAppendixPdfService service = service(locator, SAMPLE);

        assertError(() -> service.render(data()), ErrorCode.CONTRACT_GENERATION_FAILED);
    }

    private static JasperAppendixPdfService service(PdfPlaceholderLocator locator, String location) {
        return new JasperAppendixPdfService(new JasperPdfRenderer(new DefaultResourceLoader(), locator), location);
    }

    private static com.orivo.OS.dto.report.AppendixTemplateData data() {
        ChangeRequest cr = ChangeRequest.builder().id(UUID.randomUUID()).seq(1).title("Add a blog")
                .description("Blog page").currency(BudgetCurrency.VND).price(new BigDecimal("5000000"))
                .deposit(new BigDecimal("1000000")).build();
        Project project = Project.builder().code("FP-2026-0001").name("Flower shop").build();
        return new AppendixTemplateDataBuilder().build(cr, project, null, LocalDate.of(2026, 12, 16));
    }
}
