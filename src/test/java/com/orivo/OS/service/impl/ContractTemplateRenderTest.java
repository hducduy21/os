package com.orivo.OS.service.impl;

import org.junit.jupiter.api.Test;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.FeatureSpec;
import com.orivo.OS.entity.NonFunctionalRequirement;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectEntityInfo;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.EntityType;
import com.orivo.OS.config.PaymentProperties;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.enums.ProjectType;
import com.orivo.OS.service.DocumentTemplates;
import com.orivo.OS.entity.enums.SignerIdType;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.service.ContractTemplateDataBuilder;
import com.orivo.OS.service.NotificationMessages;
import com.orivo.OS.service.PdfPlaceholderLocator;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.DefaultResourceLoader;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Render tests of the real contract template {@code reports/contract.jrxml} (US-37-BE-2), with data built by
 * {@link ContractTemplateDataBuilder} and rendered by {@link JasperContractPdfService}.
 *
 * @author Claude Code
 */
class ContractTemplateRenderTest {

    private static final String SIGNER = "Nguyễn Thị Hồng";
    private static final String SIGNER_ID = "079123456789";
    private static final String ENTITY = "Hoa Tươi Đà Lạt";
    private static final String POSITION = "Giám đốc";

    private static final List<EntityType> COMPANY =
            List.of(EntityType.sole, EntityType.small, EntityType.medium, EntityType.large);
    private static final List<EntityType> HOUSEHOLD =
            List.of(EntityType.household, EntityType.shop, EntityType.store, EntityType.restaurant);

    private static ContractTemplateDataBuilder builder;
    private static JasperContractPdfService service;

    @BeforeAll
    static void setUp() {
        builder = new ContractTemplateDataBuilder(mock(InvoiceRepository.class),
                new NotificationMessages(), new PaymentProperties(new BigDecimal("26000"), new BigDecimal("2"),
                new PaymentProperties.Payos(1L, 10_000_000_000L)));
        // shared: the template is compiled only once for all cases
        service = new JasperContractPdfService(new DefaultResourceLoader(), new PdfPlaceholderLocator(),
                new DocumentTemplates(DocumentTemplates.CONTRACT_VI, DocumentTemplates.CONTRACT_EN,
                        DocumentTemplates.CONTINUOUS_VI, DocumentTemplates.CONTINUOUS_EN,
                        DocumentTemplates.APPENDIX_VI, DocumentTemplates.APPENDIX_EN));
    }

    /** Every entity type plus null, each as first generation and as regeneration. */
    static Stream<Arguments> entityTypesAndGenerations() {
        return Stream.concat(Arrays.stream(EntityType.values()), Stream.of((EntityType) null))
                .flatMap(type -> Stream.of(Arguments.of(type, false), Arguments.of(type, true)));
    }

    @ParameterizedTest(name = "entityType={0}, regeneration={1}")
    @MethodSource("entityTypesAndGenerations")
    void render_groupsSectionsAndPrintsSigner(EntityType type, boolean regeneration) throws IOException {
        List<String> lines = render(type, regeneration ? signer(SignerIdType.CCCD) : null);
        String text = String.join(" ", lines);
        String name = regeneration ? SIGNER : "";
        // empty values print nothing (no dotted blanks); the label stays
        String idRow = regeneration ? "CCCD " + SIGNER_ID : "Số giấy tờ";
        boolean company = type != null && COMPANY.contains(type);
        boolean household = type != null && HOUSEHOLD.contains(type);

        // representative rows and the signature name
        assertThat(lines).contains((name.isEmpty() ? "Họ và tên" : "Họ và tên " + name), idRow,
                // the signature line under "ĐẠI DIỆN BÊN A" (outside the tables) still uses a dotted blank
                (regeneration ? SIGNER : "…………") + " Hoàng Đức Duy");
        // entity section of the group only
        if (company) {
            assertThat(text).contains("Đại diện cho:", ENTITY, "Chức vụ của người đại diện " + POSITION,
                            "(Ký, ghi rõ họ tên, chức vụ và đóng dấu)")
                    .doesNotContain("Chủ hộ kinh doanh");
            assertThat(lines).contains(POSITION);
        } else if (household) {
            assertThat(lines).contains((name.isEmpty() ? "Chủ hộ kinh doanh" : "Chủ hộ kinh doanh " + name));
            // the representing table has no ID row any more: only the Bên A row remains
            assertThat(lines.stream().filter(idRow::equals)).hasSize(1);
            assertThat(text).contains("Đại diện cho:", ENTITY, "(Chủ hộ kinh doanh ký, ghi rõ họ tên)")
                    .doesNotContain("Chức vụ của người đại diện", "đóng dấu)", POSITION);
        } else {
            assertThat(text).contains("(Ký, ghi rõ họ tên)")
                    .doesNotContain("Đại diện cho:", ENTITY, "Chủ hộ kinh doanh",
                            "Chức vụ của người đại diện", "đóng dấu)", POSITION);
        }
        if (company || household) {
            // "Đại diện cho:" is never left empty: the entity name row follows it
            int heading = lines.indexOf("Đại diện cho:");
            assertThat(heading).isNotNegative();
            assertThat(lines.get(heading + 1)).contains(ENTITY);
        }
        if (!regeneration) {
            assertThat(text).doesNotContain(SIGNER, SIGNER_ID);
        }
        assertCommonRules(text);
    }

    @ParameterizedTest
    @EnumSource(SignerIdType.class)
    void render_labelsBothIdRowsWithTheIdTypeTitle(SignerIdType idType) throws IOException {
        String title = switch (idType) {
            case CCCD -> "CCCD";
            case PASSPORT -> "Hộ chiếu";
            case OTHER -> "Giấy tờ khác";
        };

        List<String> lines = render(EntityType.household, signer(idType));

        assertThat(lines.stream().filter((title + " " + SIGNER_ID)::equals)).hasSize(1);
        assertCommonRules(String.join(" ", lines));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "A<br>B",
            "x <b y",
            "load < 2s and > 1s",
            "List<String> items",
            "<style forecolor='#FFFFFF'>HIDDEN</style>",
            "<b>x</b>",
            "R&D &amp; &lt; Co",
            "say \"hi\" to 'all'"
    })
    void render_printsMarkupCharactersLiterally(String value) throws IOException {
        Project project = project(EntityType.household);
        project.setName(value);
        project.setDescription(value);
        project.getEntity().setName(value);
        project.getEntity().setAddress(value);
        project.setFeatureSpecs(List.of(new FeatureSpec(value, value, value)));
        project.setNonFunctional(List.of(new NonFunctionalRequirement(value, value, value)));
        SignerInfo signer = signer(SignerIdType.CCCD);
        signer.setName(value);
        signer.setAddress(value);

        // narrow cells may wrap a value, so whitespace is ignored
        String text = String.join("", render(project, signer)).replace(" ", "");

        String printed = value.replace(" ", "");
        // household rows, signature block, scope clause, appendix and both tables
        assertThat(Pattern.compile(Pattern.quote(printed)).matcher(text).results().count())
                .isGreaterThanOrEqualTo(7);
        assertThat(text).contains("Họvàtên" + printed, "Tên" + printed, "Địachỉ" + printed);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void render_printsTheApprovedProductDefinition(boolean regeneration) throws IOException {
        String text = String.join(" ",
                render(EntityType.household, regeneration ? signer(SignerIdType.CCCD) : null));

        assertThat(text).contains("1.2. \"Sản phẩm\": phần mềm (web app, website, hệ thống quản lý, AI & chatbot, "
                + "ứng dụng trên bảng tính, ứng dụng di động hoặc sản phẩm phần mềm khác, tùy loại dự án) mà Bên B");
    }

    @ParameterizedTest
    @CsvSource({"WEBSITE,Web app", "BUSINESS_SITE,Website & Bán hàng", "BOT,AI & Chatbot"})
    void render_printsTheProjectTypeLabel(ProjectType type, String label) throws IOException {
        Project project = project(EntityType.household);
        project.setType(type);

        List<String> lines = render(project, null);

        assertThat(lines).contains("Loại dự án " + label);
        assertThat(String.join(" ", lines)).doesNotContain(type.name(), "&amp;");
    }

    @ParameterizedTest
    @ValueSource(strings = {"\n", "\r\n", "\r"})
    void render_printsLineBreaksOfDescriptionAndAddressOnSeparateLines(String lineBreak) throws IOException {
        Project project = project(EntityType.household);
        project.setDescription("DescFirst <1>" + lineBreak + "DescSecond & 2");
        project.getEntity().setAddress("AddrFirst <1>" + lineBreak + "AddrSecond & 2");
        SignerInfo signer = signer(SignerIdType.CCCD);
        signer.setAddress("HomeFirst \"1\"" + lineBreak + "HomeSecond '2'");

        List<String> lines = render(project, signer);

        for (List<String> pair : List.of(List.of("DescFirst <1>", "DescSecond & 2"),
                List.of("AddrFirst <1>", "AddrSecond & 2"), List.of("HomeFirst \"1\"", "HomeSecond '2'"))) {
            assertThat(lines).anyMatch(l -> l.contains(pair.get(0)) && !l.contains(pair.get(1)));
            assertThat(lines).anyMatch(l -> l.contains(pair.get(1)) && !l.contains(pair.get(0)));
        }
        assertThat(String.join(" ", lines)).doesNotContain("<br>", "&lt;", "&amp;", "&quot;", "&#39;");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void render_printsFixedTextDefectsOfBug036(boolean regeneration) throws IOException {
        List<String> lines = render(EntityType.household, regeneration ? signer(SignerIdType.CCCD) : null);
        String text = String.join(" ", lines);

        // deposit line has a space after the colon (price 100.000.000 -> deposit 50.000.000)
        assertThat(text).contains("Đặt cọc: 50.000.000 VND").doesNotContain("Đặt cọc:50");
        // sections renumbered 3.3 / 3.4, no gap and no second 3.4 left behind
        assertThat(text).contains("3.3. Giá trị");
        assertThat(Pattern.compile("(?<!\\d)3\\.5\\.").matcher(text).find()).isFalse();
        // development days end the sentence without a space before the dot
        assertThat(text).contains("45 ngày.").doesNotContain("45 ngày .");
        // the date line never starts with a bare comma
        assertThat(lines).anyMatch(l -> l.contains("ngày 05 tháng 03 năm 2026"));
        assertThat(lines).noneMatch(l -> l.startsWith(","));
    }

    @Test
    void render_printsTheSigningMethodClauseAsArticle15() throws IOException {
        // wrapping differs per layout, so whitespace is ignored
        String text = String.join("", render(EntityType.household, null)).replaceAll("\\s", "");

        assertThat(text).contains("Điều15.PHƯƠNGTHỨCXÁCMINHDANHTÍNHVÀKÝĐIỆNTỬ");
        for (int i = 0; i < SigningClause.SENTENCES.size(); i++) {
            assertThat(text).contains("15." + (i + 1) + "." + SigningClause.SENTENCES.get(i).replace(" ", ""));
        }
        assertThat(text.indexOf("14.9.")).isLessThan(text.indexOf("Điều15."));
        assertThat(text.indexOf("15.5.")).isLessThan(text.indexOf("ĐẠIDIỆNBÊNA"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void render_printsTheConversionLineOnlyForAUsdProject(boolean usd) throws IOException {
        Project project = project(EntityType.household);
        if (usd) {
            project.setBudgetCurrency(BudgetCurrency.USD);
            project.setPrice(new BigDecimal("4000"));
        }

        String text = String.join(" ", render(project, null));

        if (usd) {
            assertThat(text).contains("tỷ giá quy đổi 26.000 VND cho 1 USD");
        } else {
            assertThat(text).doesNotContain("tỷ giá quy đổi");
        }
    }

    private static void assertCommonRules(String text) {
        for (String token : List.of("cus_sign_place", "orivo_sign_place", "sign_place")) {
            assertThat(Pattern.compile("(?<![\\p{L}\\p{N}_])" + token + "(?![\\p{L}\\p{N}_])")
                    .matcher(text).results().count()).as(token).isEqualTo(1);
        }
        // Vietnamese text and data values extract correctly
        assertThat(text).contains("ĐẠI DIỆN BÊN A", "ĐẠI DIỆN BÊN B", "FP-2026-0001", "Cửa hàng hoa",
                        "100.000.000", "ngày 05 tháng 03 năm 2026", "Giỏ hàng")
                .doesNotContain("null", "Số CCCD");
    }

    /** Renders the real template and returns its text lines with whitespace normalized. */
    private static List<String> render(EntityType type, SignerInfo signer) throws IOException {
        return render(project(type), signer);
    }

    private static Project project(EntityType type) {
        return Project.builder()
                .id(UUID.randomUUID())
                .code("ORV-2026-0001")
                .name("Cửa hàng hoa")
                .type(ProjectType.values()[0])
                .description("Website bán hoa")
                .price(new BigDecimal("100000000"))
                .budgetCurrency(BudgetCurrency.VND)
                .developmentDays(45)
                .featureSpecs(List.of(new FeatureSpec("Giỏ hàng", "Chọn hoa", "Đặt được đơn")))
                .nonFunctional(List.of(new NonFunctionalRequirement("Hiệu năng", "Tải nhanh", "Đo tải")))
                .entity(ProjectEntityInfo.builder().type(type).name(ENTITY).address("Lâm Đồng")
                        .taxId("0101234567").phone("0900000001").email("shop@example.com")
                        .userPosition(POSITION).build())
                .build();
    }

    private static List<String> render(Project project, SignerInfo signer) throws IOException {
        Contract contract = Contract.builder().contractNumber("FP-2026-0001").build();
        byte[] pdf = service.render(builder.build(project, contract, signer, LocalDate.of(2026, 3, 5)),
                ProjectContractType.FIXED_PRICE, project.getCountry());
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(document).lines()
                    .map(line -> line.replaceAll("[\\s\\u00A0]+", " ").strip())
                    .filter(line -> !line.isEmpty())
                    .toList();
        }
    }

    private static SignerInfo signer(SignerIdType idType) {
        return SignerInfo.builder().name(SIGNER).idType(idType).idNumber(SIGNER_ID)
                .phone("0911000002").email("signer@example.com").address("Đà Nẵng").build();
    }
}
