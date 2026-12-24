package com.orivo.OS.service.impl;

import com.orivo.OS.config.PaymentProperties;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.FeatureSpec;
import com.orivo.OS.entity.NonFunctionalRequirement;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectEntityInfo;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.EntityType;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.enums.ProjectType;
import com.orivo.OS.entity.enums.SignerIdType;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.service.ContractPdfService;
import com.orivo.OS.service.ContractTemplateDataBuilder;
import com.orivo.OS.service.DocumentTemplates;
import com.orivo.OS.service.NotificationMessages;
import com.orivo.OS.service.PdfPlaceholderLocator;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.springframework.core.io.DefaultResourceLoader;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Render tests of the real continuous development templates {@code reports/continuous.jrxml} (US-138-BE-1) and
 * {@code reports/continuous-en.jrxml} (US-139-BE-1).
 *
 * @author Claude Code
 */
class ContinuousContractRenderTest {

    private static final String NUMBER = "CD-2026-0001";
    private static final String CLAUSE = "(?m)^\\s*(\\d{1,2}\\.\\d{1,2}[a-z]?)\\.?\\s";
    private static final List<String> ORIVO_PROPER_NAMES = List.of("Hoàng", "Đức");

    private static ContractTemplateDataBuilder builder;
    private static JasperContractPdfService service;

    @BeforeAll
    static void setUp() {
        builder = new ContractTemplateDataBuilder(mock(InvoiceRepository.class), new NotificationMessages(),
                new PaymentProperties(new BigDecimal("26000"), new BigDecimal("2"),
                        new PaymentProperties.Payos(1L, 10_000_000_000L)));
        service = new JasperContractPdfService(new DefaultResourceLoader(), new PdfPlaceholderLocator(),
                new DocumentTemplates(DocumentTemplates.CONTRACT_VI, DocumentTemplates.CONTRACT_EN,
                        DocumentTemplates.CONTINUOUS_VI, DocumentTemplates.CONTINUOUS_EN,
                        DocumentTemplates.APPENDIX_VI, DocumentTemplates.APPENDIX_EN));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "VIETNAM; VND; 500000; 500.000 VND; PHỤ LỤC 01; ĐẠI DIỆN BÊN A",
            "GLOBAL; USD; 2; USD 2.00; APPENDIX 01; FOR PARTY A"
    }, delimiter = ';')
    void render_withInitialScope_printsRateDueDaysAndAppendix(CustomerCountry country, BudgetCurrency currency,
                                                              String rate, String printedRate, String appendix,
                                                              String partyA) throws IOException {
        Project project = project(EntityType.small, country, currency, rate);
        project.setFeatures(List.of("Online booking", "Loyalty points"));

        String text = flat(render(project, signer(SignerIdType.CCCD)));

        assertThat(text).contains(NUMBER, printedRate, appendix, partyA, "Cart", "Speed", "John Smith")
                .contains(country == CustomerCountry.GLOBAL ? "within 7 days" : "trong vòng 7 ngày")
                .doesNotContain("null", "…………" + " VND", "FP-2026",
                        "Online booking", "Loyalty points", "Tính năng Bên A yêu cầu", "Features requested");
        assertEachTokenOnce(text);
    }

    @ParameterizedTest
    @CsvSource({"VIETNAM,VND,500000", "GLOBAL,USD,2"})
    void render_withoutInitialScope_printsNoAppendixNorReference(CustomerCountry country, BudgetCurrency currency,
                                                                 String rate) throws IOException {
        Project project = project(EntityType.household, country, currency, rate);
        project.setFeatures(List.of("Online booking"));
        project.setFeatureSpecs(List.of());
        project.setNonFunctional(List.of());

        String text = flat(render(project, null));

        assertThat(text).contains(NUMBER)
                .doesNotContainIgnoringCase("appendix 01")
                .doesNotContainIgnoringCase("phụ lục 01")
                .doesNotContain("null", "Online booking");
        assertEachTokenOnce(text);
    }

    @Test
    void render_vietnamese_hasNoFixedPriceTerms() throws IOException {
        String text = flat(render(project(EntityType.small, CustomerCountry.VIETNAM, BudgetCurrency.VND, "500000"),
                null));

        assertThat(text.toLowerCase()).doesNotContain("đặt cọc", "tổng giá trị hợp đồng", "ngày phát triển");
    }

    @Test
    void render_english_hasNoFixedPriceTerms() throws IOException {
        String text = flat(render(project(EntityType.small, CustomerCountry.GLOBAL, BudgetCurrency.USD, "2"), null));

        assertThat(text.toLowerCase()).doesNotContain("deposit", "total price", "development days");
    }

    @ParameterizedTest
    @CsvSource(value = {
            "VIETNAM; USD; 2; tỷ giá quy đổi 26.000 VND cho 1 USD; true",
            "VIETNAM; VND; 500000; tỷ giá quy đổi; false",
            "GLOBAL; VND; 500000; Amounts in VND are converted at 26,000 VND per USD; true",
            "GLOBAL; USD; 2; are converted at; false"
    }, delimiter = ';')
    void render_printsTheConversionLineOnlyWhenConverting(CustomerCountry country, BudgetCurrency currency,
                                                          String rate, String line, boolean printed)
            throws IOException {
        String text = flat(render(project(EntityType.small, country, currency, rate), null));

        assertThat(text.contains(line)).isEqualTo(printed);
        if (country == CustomerCountry.GLOBAL) {
            assertThat(text).contains("SWIFT) in USD", "invoice number as the payment");
        }
    }

    @Test
    void render_hasTheSameArticlesAndClauseNumbersInBothLanguages() throws IOException {
        String en = render(project(EntityType.small, CustomerCountry.GLOBAL, BudgetCurrency.USD, "2"), null);
        String vi = render(project(EntityType.small, CustomerCountry.VIETNAM, BudgetCurrency.USD, "2"), null);

        assertThat(numbers(en, CLAUSE)).isNotEmpty().isEqualTo(numbers(vi, CLAUSE));
        assertThat(numbers(en, "(?m)^\\s*(?:ARTICLE|Article) (\\d{1,2})[.:]"))
                .hasSize(15).isEqualTo(numbers(vi, "(?m)^\\s*(?:ĐIỀU|Điều) (\\d{1,2})[.:]"));
    }

    @ParameterizedTest
    @NullSource
    @EnumSource(EntityType.class)
    void render_english_everyEntityTypeHasNoVietnameseBoilerplate(EntityType type) throws IOException {
        String text = render(project(type, CustomerCountry.GLOBAL, BudgetCurrency.USD, "2"),
                signer(SignerIdType.CCCD));

        assertThat(text).doesNotContain("null");
        assertEachTokenOnce(text);
        List<String> vietnamese = Pattern.compile("\\S*[ăâđêôơưĂÂĐÊÔƠƯàáảãạằắẳẵặầấẩẫậèéẻẽẹềếểễệìíỉĩị"
                        + "òóỏõọồốổỗộờớởỡợùúủũụừứửữựỳýỷỹỵ]\\S*").matcher(text).results()
                .map(r -> r.group().replaceAll("[,.;:()]", "")).distinct().toList();
        assertThat(vietnamese).allMatch(ORIVO_PROPER_NAMES::contains);
    }

    @ParameterizedTest
    @EnumSource(SignerIdType.class)
    void render_english_labelsTheIdWithItsEnglishTitle(SignerIdType idType) throws IOException {
        String text = render(project(EntityType.household, CustomerCountry.GLOBAL, BudgetCurrency.USD, "2"),
                signer(idType));

        assertThat(text).contains(idType.title() + " X1234567");
    }

    private static void assertEachTokenOnce(String text) {
        for (String token : List.of(ContractPdfService.CUSTOMER_SIGN_PLACEHOLDER,
                ContractPdfService.ORIVO_SIGN_PLACEHOLDER, ContractPdfService.SIGN_PLACE_PLACEHOLDER)) {
            assertThat(Pattern.compile("(?<![\\p{L}\\p{N}_])" + token + "(?![\\p{L}\\p{N}_])")
                    .matcher(text).results().count()).as(token).isEqualTo(1);
        }
    }

    private static List<String> numbers(String text, String regex) {
        Matcher matcher = Pattern.compile(regex).matcher(text);
        TreeSet<String> found = new TreeSet<>();
        while (matcher.find()) {
            found.add(matcher.group(1));
        }
        return new ArrayList<>(found);
    }

    private static String flat(String text) {
        return text.replaceAll("\\s+", " ");
    }

    private static String render(Project project, SignerInfo signer) throws IOException {
        Contract contract = Contract.builder().contractNumber(NUMBER).build();
        byte[] pdf = service.render(builder.build(project, contract, signer, LocalDate.of(2026, 3, 5)),
                ProjectContractType.CONTINUOUS, project.getCountry());
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(document).replace('\u00A0', ' ');
        }
    }

    private static Project project(EntityType type, CustomerCountry country, BudgetCurrency currency, String rate) {
        Project project = Project.builder()
                .id(UUID.randomUUID())
                .code("ORV-2026-0001")
                .name("Flower shop")
                .type(ProjectType.values()[0])
                .description("Online flower shop")
                .contractType(ProjectContractType.CONTINUOUS)
                .pointRate(new BigDecimal(rate))
                .budgetCurrency(currency)
                .featureSpecs(List.of(new FeatureSpec("Cart", "Pick flowers", "Order is placed")))
                .nonFunctional(List.of(new NonFunctionalRequirement("Speed", "Loads fast", "Load test")))
                .entity(ProjectEntityInfo.builder().type(type).name("Bloom Ltd").address("1 Main Street")
                        .taxId("0101234567").phone("0900000001").email("shop@example.com")
                        .userPosition("Director").build())
                .build();
        project.setCountry(country);
        return project;
    }

    private static SignerInfo signer(SignerIdType idType) {
        return SignerInfo.builder().name("John Smith").idType(idType).idNumber("X1234567")
                .phone("0911000002").email("signer@example.com").address("2 High Street").build();
    }
}
