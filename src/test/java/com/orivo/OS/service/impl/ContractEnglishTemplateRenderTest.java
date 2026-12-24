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
import com.orivo.OS.service.PdfOverlayService;
import com.orivo.OS.service.PdfPlaceholderLocator;
import com.orivo.OS.service.PdfPlaceholderLocator.PlaceholderPosition;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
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
 * Render tests of the real English contract template {@code reports/contract-en.jrxml} (US-135-BE-2).
 *
 * @author Claude Code
 */
class ContractEnglishTemplateRenderTest {

    private static final LocalDate DATE = LocalDate.of(2026, 3, 5);
    /** Longest English date. */
    private static final LocalDate LONGEST_DATE = LocalDate.of(2026, 9, 24);

    private static final PdfPlaceholderLocator LOCATOR = new PdfPlaceholderLocator();
    private static ContractTemplateDataBuilder builder;
    private static JasperContractPdfService service;

    @BeforeAll
    static void setUp() {
        builder = new ContractTemplateDataBuilder(mock(InvoiceRepository.class), new NotificationMessages(),
                new PaymentProperties(new BigDecimal("26000"), new BigDecimal("2"), new PaymentProperties.Payos(1L, 10_000_000_000L)));
        service = new JasperContractPdfService(new DefaultResourceLoader(), LOCATOR,
                new DocumentTemplates(DocumentTemplates.CONTRACT_VI, DocumentTemplates.CONTRACT_EN,
                        DocumentTemplates.CONTINUOUS_VI, DocumentTemplates.CONTINUOUS_EN,
                        DocumentTemplates.APPENDIX_VI, DocumentTemplates.APPENDIX_EN));
    }

    @ParameterizedTest
    @NullSource
    @EnumSource(EntityType.class)
    void render_everyEntityType_printsEnglishOnlyWithEachPlaceholderOnce(EntityType type) throws IOException {
        String text = text(render(project(type), signer(SignerIdType.CCCD), DATE));

        assertThat(text).contains("John Smith", "FP-2026-0001", "Flower shop", "USD 4,000.00", "5 March 2026",
                "FOR PARTY A", "FOR PARTY B").doesNotContain("null");
        for (String token : List.of(ContractPdfService.CUSTOMER_SIGN_PLACEHOLDER,
                ContractPdfService.ORIVO_SIGN_PLACEHOLDER, ContractPdfService.SIGN_PLACE_PLACEHOLDER)) {
            assertThat(Pattern.compile("(?<![\\p{L}\\p{N}_])" + token + "(?![\\p{L}\\p{N}_])")
                    .matcher(text).results().count()).as(token).isEqualTo(1);
        }
        // only Vietnamese proper names (Orivo's registered data) may keep diacritics
        List<String> vietnamese = Pattern.compile("\\S*[ăâđêôơưĂÂĐÊÔƠƯàáảãạằắẳẵặầấẩẫậèéẻẽẹềếểễệìíỉĩị"
                        + "òóỏõọồốổỗộờớởỡợùúủũụừứửữựỳýỷỹỵ]\\S*").matcher(text).results()
                .map(r -> r.group().replaceAll("[,.;:()]", "")).distinct().toList();
        assertThat(vietnamese).allMatch(ORIVO_PROPER_NAMES::contains);
    }

    private static final List<String> ORIVO_PROPER_NAMES = List.of("Hoàng", "Đức");

    @ParameterizedTest
    @EnumSource(SignerIdType.class)
    void render_labelsTheIdWithItsEnglishTitle(SignerIdType idType) throws IOException {
        String text = text(render(project(EntityType.household), signer(idType), DATE));

        assertThat(text).contains(idType.title() + " X1234567");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void render_printsSwiftPaymentAndTheConversionLineOnlyForAVndProject(boolean vnd) throws IOException {
        Project project = project(EntityType.small);
        if (vnd) {
            project.setBudgetCurrency(BudgetCurrency.VND);
            project.setPrice(new BigDecimal("100000000"));
        }

        String text = text(render(project, null, DATE)).replaceAll("\\s+", " ");

        assertThat(text).contains("international bank transfer (SWIFT) in USD", "invoice number as the payment");
        if (vnd) {
            assertThat(text).contains("VND 100,000,000",
                    "Amounts in VND are converted at 26,000 VND per USD, rounded to two decimals.");
        } else {
            assertThat(text).doesNotContain("are converted at");
        }
    }

    @Test
    void render_withAndWithoutDeposit_leavesNoEmptyDepositRow() throws IOException {
        Project project = project(EntityType.household);
        String withDeposit = text(render(project, null, DATE));
        project.setPrice(BigDecimal.ZERO);
        String noDeposit = text(render(project, null, DATE));

        assertThat(withDeposit).containsIgnoringCase("deposit").contains("USD 2,000.00");
        assertThat(noDeposit).doesNotContain("USD 2,000.00", "null");
    }

    @Test
    void render_hasTheSameArticlesAndClauseNumbersAsTheVietnameseContract() throws IOException {
        Project english = project(EntityType.small);
        Project vietnamese = project(EntityType.small);
        vietnamese.setCountry(CustomerCountry.VIETNAM);

        String en = text(render(english, null, DATE));
        String vi = text(render(vietnamese, null, DATE));

        assertThat(numbers(en, "(?m)^\\s*(\\d{1,2}\\.\\d{1,2}[a-z]?)\\.?\\s"))
                .isNotEmpty().isEqualTo(numbers(vi, "(?m)^\\s*(\\d{1,2}\\.\\d{1,2}[a-z]?)\\.?\\s"));
        assertThat(numbers(en, "(?m)^\\s*(?:ARTICLE|Article) (\\d{1,2})[.:]"))
                .hasSize(15).isEqualTo(numbers(vi, "(?m)^\\s*(?:ĐIỀU|Điều) (\\d{1,2})[.:]"));
        assertThat(en).containsIgnoringCase("APPENDIX 01");
    }

    @Test
    void render_longestDateLeavesRoomForAThirtyCharacterPlaceBeforeIt() throws IOException {
        byte[] pdf = render(project(EntityType.small), signer(SignerIdType.CCCD), LONGEST_DATE);

        PlaceholderPosition place = LOCATOR.findFirstToken(pdf, ContractPdfService.SIGN_PLACE_PLACEHOLDER)
                .orElseThrow();
        PlaceholderPosition date = LOCATOR.findFirst(pdf, "24 September 2026").orElseThrow();
        assertThat(date.pageIndex()).isEqualTo(place.pageIndex());
        assertThat(place.x() + place.width()).isLessThanOrEqualTo(date.x() + 0.5f);
        try (PDDocument document = Loader.loadPDF(pdf)) {
            String thirty = "Ho Chi Minh City, District One";
            assertThat(thirty).hasSize(30);
            // throws INVALID_SIGN_PLACE when the place does not fit left of the date
            assertThat(new PdfOverlayService(360, 120, 46).prepareText(document, thirty, place)).isNotNull();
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

    private static byte[] render(Project project, SignerInfo signer, LocalDate date) {
        Contract contract = Contract.builder().contractNumber("FP-2026-0001").build();
        return service.render(builder.build(project, contract, signer, date), ProjectContractType.FIXED_PRICE,
                project.getCountry());
    }

    private static String text(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(document).replace('\u00A0', ' ');
        }
    }

    private static Project project(EntityType type) {
        Project project = Project.builder()
                .id(UUID.randomUUID())
                .code("ORV-2026-0001")
                .name("Flower shop")
                .type(ProjectType.values()[0])
                .description("Online flower shop")
                .price(new BigDecimal("4000"))
                .budgetCurrency(BudgetCurrency.USD)
                .developmentDays(45)
                .featureSpecs(List.of(new FeatureSpec("Cart", "Pick flowers", "Order is placed")))
                .nonFunctional(List.of(new NonFunctionalRequirement("Speed", "Loads fast", "Load test")))
                .entity(ProjectEntityInfo.builder().type(type).name("Bloom Ltd").address("1 Main Street")
                        .taxId("0101234567").phone("0900000001").email("shop@example.com")
                        .userPosition("Director").build())
                .build();
        project.setCountry(CustomerCountry.GLOBAL);
        return project;
    }

    private static SignerInfo signer(SignerIdType idType) {
        return SignerInfo.builder().name("John Smith").idType(idType).idNumber("X1234567")
                .phone("0911000002").email("signer@example.com").address("2 High Street").build();
    }
}
