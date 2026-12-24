package com.orivo.OS.service.impl;

import com.orivo.OS.config.PaymentProperties;
import com.orivo.OS.dto.report.AppendixTemplateData;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectEntityInfo;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.EntityType;
import com.orivo.OS.entity.enums.SignerIdType;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.AppendixTemplateDataBuilder;
import com.orivo.OS.service.DocumentTemplates;
import com.orivo.OS.service.JasperPdfRenderer;
import com.orivo.OS.service.PdfPlaceholderLocator;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.DefaultResourceLoader;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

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
    @ValueSource(strings = {SAMPLE, DocumentTemplates.APPENDIX_VI})
    void render_template_printsDataAndAllTokens(String location) throws IOException {
        PdfPlaceholderLocator locator = new PdfPlaceholderLocator();

        byte[] pdf = service(locator, location).render(data(), CustomerCountry.VIETNAM);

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
        byte[] pdf = service(new PdfPlaceholderLocator(), DocumentTemplates.APPENDIX_VI)
                .render(data(), CustomerCountry.VIETNAM);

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

        assertError(() -> service.render(data(), CustomerCountry.VIETNAM), ErrorCode.APPENDIX_TEMPLATE_MISSING);
    }

    @Test
    void render_requiredTokenMissing_throwsGenerationFailed() throws IOException {
        PdfPlaceholderLocator locator = mock(PdfPlaceholderLocator.class);
        when(locator.findFirstToken(any(), anyString())).thenReturn(Optional.empty());
        JasperAppendixPdfService service = service(locator, SAMPLE);

        assertError(() -> service.render(data(), CustomerCountry.VIETNAM), ErrorCode.CONTRACT_GENERATION_FAILED);
    }

    @Test
    void render_unreadablePdf_throwsGenerationFailed() throws IOException {
        PdfPlaceholderLocator locator = mock(PdfPlaceholderLocator.class);
        when(locator.findFirstToken(any(), eq("cus_sign_place"))).thenThrow(new IOException("broken"));
        JasperAppendixPdfService service = service(locator, SAMPLE);

        assertError(() -> service.render(data(), CustomerCountry.VIETNAM), ErrorCode.CONTRACT_GENERATION_FAILED);
    }

    @Test
    void render_choosesTheRealTemplateByProjectCountry() throws IOException {
        JasperAppendixPdfService service = realService();

        String vi = text(service.render(data(CustomerCountry.VIETNAM, "5000000", "1000000"),
                CustomerCountry.VIETNAM));
        String en = text(service.render(data(CustomerCountry.GLOBAL, "4000", "1000"), CustomerCountry.GLOBAL));

        assertThat(vi).contains("PHỤ LỤC HỢP ĐỒNG").doesNotContain("CONTRACT APPENDIX");
        assertThat(en).contains("CONTRACT APPENDIX").doesNotContain("PHỤ LỤC");
    }

    @Test
    void render_missingEnglishFile_throwsWithoutFallingBackToVietnamese() throws IOException {
        JasperAppendixPdfService service = service(new PdfPlaceholderLocator(), DocumentTemplates.APPENDIX_VI,
                "classpath:reports/none-en.jrxml");

        assertError(() -> service.render(data(CustomerCountry.GLOBAL, "4000", "0"), CustomerCountry.GLOBAL),
                ErrorCode.APPENDIX_TEMPLATE_MISSING);
        assertThat(service.render(data(), CustomerCountry.VIETNAM)).isNotEmpty();
    }

    @Test
    void render_english_refersToTheContractWithoutRestatingThePartiesAndPrintsEachTokenOnce() throws IOException {
        String text = text(realService().render(data(CustomerCountry.GLOBAL, "4000", "1000"),
                CustomerCountry.GLOBAL));
        String flat = text.replaceAll("\\s+", " ");

        assertThat(flat).contains("Appendix to Contract No. FP-2026-0001", "No.: CR-01", "Flower shop", "Add a blog",
                        "Blog page", "USD 4,000.00", "Deposit: USD 1,000.00", "USD 3,000.00", "16 December 2026",
                        "international bank transfer (SWIFT) in USD", "invoice number as the payment reference",
                        "John Smith", "FOR PARTY A", "FOR PARTY B")
                .doesNotContain("null", "Bloom Ltd", "1 Main Street", "0101234567", "signer@example.com",
                        "No deposit applies", "are converted at");
        assertEachTokenOnce(text);
        // only Vietnamese proper names (Orivo's registered data) may keep diacritics
        assertThat(Pattern.compile("\\S*[ăâđêôơưĂÂĐÊÔƠƯàáảãạằắẳẵặầấẩẫậèéẻẽẹềếểễệìíỉĩị"
                        + "òóỏõọồốổỗộờớởỡợùúủũụừứửữựỳýỷỹỵ]\\S*").matcher(text).results()
                .map(r -> r.group().replaceAll("[,.;:()]", "")).distinct().toList())
                .allMatch(List.of("Hoàng", "Đức")::contains);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "1000"})
    void render_english_hasTheSameArticlesAndClauseNumbersAsTheVietnamese(String deposit) throws IOException {
        JasperAppendixPdfService service = realService();

        String en = text(service.render(data(CustomerCountry.GLOBAL, "4000", deposit), CustomerCountry.GLOBAL));
        String vi = text(service.render(data(CustomerCountry.VIETNAM, "4000", deposit), CustomerCountry.VIETNAM));

        String clause = "(?m)^\\s*(\\d\\.\\d(?:\\.\\d)?)\\.\\s";
        assertThat(numbers(en, clause)).contains("1.4", "2.4", "3.4.5").isEqualTo(numbers(vi, clause));
        assertThat(numbers(en, "(?m)^\\s*Article (\\d)\\.")).containsExactly("1", "2", "3")
                .isEqualTo(numbers(vi, "(?m)^\\s*Điều (\\d)\\."));
        assertThat(en.contains("No deposit applies")).isEqualTo("0".equals(deposit));
        assertEachTokenOnce(en);
        assertEachTokenOnce(vi);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "VIETNAM; VND; null",
            "VIETNAM; USD; tỷ giá quy đổi 26.000 VND cho 1 USD, làm tròn đến đồng.",
            "GLOBAL; USD; null",
            "GLOBAL; VND; Amounts in VND are converted at 26,000 VND per USD, rounded to two decimals."
    }, delimiter = ';', nullValues = "null")
    void render_printsTheRateLineOnlyWhenTheCrIsConverted(CustomerCountry country, BudgetCurrency currency,
                                                          String line) throws IOException {
        String text = text(realService().render(data(country, currency, "4000000", "0"), country))
                .replaceAll("\\s+", " ");

        if (line == null) {
            assertThat(text).doesNotContain("are converted at", "tỷ giá quy đổi");
        } else {
            assertThat(text).contains(line);
        }
    }

    @ParameterizedTest
    @EnumSource(CustomerCountry.class)
    void render_longTitleAndDescription_keepsEachTokenOnce(CustomerCountry country) throws IOException {
        ChangeRequest cr = cr(country, BudgetCurrency.USD, "4000", "1000");
        cr.setTitle("Bổ sung chức năng đặt hàng trực tuyến và quản lý kho cho cửa hàng hoa. ".repeat(3));
        cr.setDescription("Khách hàng chọn hoa, đặt lịch giao và thanh toán trên trang web.\n".repeat(60));

        String text = text(realService().render(build(cr, country), country));

        assertEachTokenOnce(text);
        assertThat(text).contains("3.4.5.");
    }

    private static JasperAppendixPdfService service(PdfPlaceholderLocator locator, String location) {
        return service(locator, location, DocumentTemplates.APPENDIX_EN);
    }

    private static JasperAppendixPdfService service(PdfPlaceholderLocator locator, String vi, String en) {
        return new JasperAppendixPdfService(new JasperPdfRenderer(new DefaultResourceLoader(), locator),
                new DocumentTemplates(DocumentTemplates.CONTRACT_VI, DocumentTemplates.CONTRACT_EN,
                        DocumentTemplates.CONTINUOUS_VI, DocumentTemplates.CONTINUOUS_EN, vi, en));
    }

    private static JasperAppendixPdfService realService() {
        return service(new PdfPlaceholderLocator(), DocumentTemplates.APPENDIX_VI, DocumentTemplates.APPENDIX_EN);
    }

    private static String text(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(document).replace('\u00A0', ' ');
        }
    }

    private static void assertEachTokenOnce(String text) {
        for (String token : JasperAppendixPdfService.REQUIRED_TOKENS) {
            assertThat(Pattern.compile("(?<![\\p{L}\\p{N}_])" + token + "(?![\\p{L}\\p{N}_])")
                    .matcher(text).results().count()).as(token).isEqualTo(1);
        }
    }

    private static List<String> numbers(String text, String regex) {
        return Pattern.compile(regex).matcher(text).results().map(r -> r.group(1)).distinct().sorted().toList();
    }

    private static AppendixTemplateData data() {
        ChangeRequest cr = cr(CustomerCountry.VIETNAM, BudgetCurrency.VND, "5000000", "1000000");
        Project project = Project.builder().code("FP-2026-0001").name("Flower shop").build();
        return builder().build(cr, project, null, LocalDate.of(2026, 12, 16));
    }

    /** CR priced in the payment currency of the country. */
    private static AppendixTemplateData data(CustomerCountry country, String price, String deposit) {
        BudgetCurrency currency = country == CustomerCountry.GLOBAL ? BudgetCurrency.USD : BudgetCurrency.VND;
        return data(country, currency, price, deposit);
    }

    private static AppendixTemplateData data(CustomerCountry country, BudgetCurrency currency, String price,
                                             String deposit) {
        return build(cr(country, currency, price, deposit), country);
    }

    private static AppendixTemplateData build(ChangeRequest cr, CustomerCountry country) {
        Project project = Project.builder().code("FP-2026-0001").name("Flower shop").country(country)
                .entity(ProjectEntityInfo.builder().type(EntityType.small).name("Bloom Ltd").address("1 Main Street")
                        .taxId("0101234567").userPosition("Director").build())
                .build();
        SignerInfo signer = SignerInfo.builder().name("John Smith").idType(SignerIdType.CCCD).idNumber("X1234567")
                .email("signer@example.com").build();
        return builder().build(cr, project, signer, LocalDate.of(2026, 12, 16), "FP-2026-0001");
    }

    private static ChangeRequest cr(CustomerCountry country, BudgetCurrency currency, String price, String deposit) {
        return ChangeRequest.builder().id(UUID.randomUUID()).seq(1).title("Add a blog")
                .description("Blog page").currency(currency).price(new BigDecimal(price))
                .deposit(new BigDecimal(deposit)).build();
    }

    private static AppendixTemplateDataBuilder builder() {
        return new AppendixTemplateDataBuilder(new PaymentProperties(new BigDecimal("26000"), new BigDecimal("2"),
                new PaymentProperties.Payos(1L, 10_000_000_000L)));
    }
}
