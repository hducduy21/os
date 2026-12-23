package com.orivo.OS.service;

import com.orivo.OS.entity.ChangeRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orivo.OS.config.PaymentProperties;
import com.orivo.OS.dto.report.ContractTemplateData;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.FeatureSpec;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.NonFunctionalRequirement;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectEntityInfo;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.EntityType;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.enums.ProjectType;
import com.orivo.OS.entity.enums.SignerIdType;
import com.orivo.OS.repository.InvoiceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link ContractTemplateDataBuilder}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ContractTemplateDataBuilderTest {

    private static final LocalDate SIGN_DATE = LocalDate.of(2026, 3, 5);

    @Mock
    private InvoiceRepository invoiceRepository;
    private final NotificationMessages messages = new NotificationMessages();
    private ContractTemplateDataBuilder builder;

    @BeforeEach
    void setUp() {
        builder = builderWithRate("26000");
    }

    private ContractTemplateDataBuilder builderWithRate(String rate) {
        return new ContractTemplateDataBuilder(invoiceRepository, messages,
                new PaymentProperties(new BigDecimal(rate), new BigDecimal("2"), new PaymentProperties.Payos(1L, 10_000_000_000L)));
    }

    private final Contract contract = Contract.builder().contractNumber("FP-2026-0001").build();

    private static Project project(BudgetCurrency currency, String price) {
        return Project.builder()
                .id(UUID.randomUUID())
                .code("ORV-2026-0001")
                .name("Cửa hàng")
                .type(ProjectType.values()[0])
                .description("desc")
                .currentWebsiteUrl("https://example.com")
                .styleDescription("style")
                .expectedUsers("100")
                .nda(true)
                .price(price != null ? new BigDecimal(price) : null)
                .budgetCurrency(currency)
                .developmentDays(45)
                .entity(ProjectEntityInfo.builder().type(EntityType.household).name("Hộ KD A")
                        .address("Hà Nội").taxId("0101").phone("0900").email("a@example.com")
                        .userPosition("Owner").build())
                .build();
    }

    private static SignerInfo signer(SignerIdType idType) {
        return SignerInfo.builder().name("Nguyễn Văn A").idType(idType).idNumber("0123456789")
                .phone("0911").email("signer@example.com").address("Đà Nẵng").build();
    }

    private static Invoice invoice(InvoiceKind kind, String amount) {
        return Invoice.builder().kind(kind).amount(amount != null ? new BigDecimal(amount) : null).build();
    }

    @Test
    void buildMapsContractProjectAndEntityValuesIntoBothPathShapes() {
        ContractTemplateData data = builder.build(project(BudgetCurrency.VND, "100000000"), contract, null,
                SIGN_DATE);

        assertThat(data.contract()).isEqualTo(new ContractTemplateData.Contract("FP-2026-0001", "05/03/2026"));
        assertThat(data.project()).isEqualTo(new ContractTemplateData.Project("ORV-2026-0001", "Cửa hàng",
                "Web app", "desc", "https://example.com", "style", "100", true,
                "100.000.000", "VND", 45));
        assertThat(data.entity()).isEqualTo(new ContractTemplateData.Entity("household", "Hộ KD A", "Hà Nội",
                "0101", "0900", "a@example.com", "Owner"));
        assertThat(data.customer().entityName()).isEqualTo("Hộ KD A");
        assertThat(data.customer().entityAddress()).isEqualTo("Hà Nội");
        assertThat(data.customer().entityTaxId()).isEqualTo("0101");
        assertThat(data.customer().entityPhone()).isEqualTo("0900");
        assertThat(data.customer().entityEmail()).isEqualTo("a@example.com");
        assertThat(data.customer().representativePosition()).isEqualTo("Owner");
        assertThat(data.provider()).isEqualTo(ContractTemplateData.Provider.EMPTY);
    }

    @Test
    void buildSendsNullForAMissingProjectType() {
        Project project = project(BudgetCurrency.VND, "100");
        project.setType(null);

        assertThat(builder.build(project, contract, null, SIGN_DATE).project().type()).isNull();
    }

    @Test
    void buildSendsNoSignerValueWhenSnapshotIsNull() {
        ContractTemplateData data = builder.build(project(BudgetCurrency.VND, "100"), contract, null, SIGN_DATE);

        assertThat(data.user()).isEqualTo(ContractTemplateData.User.EMPTY);
        assertThat(data.customer().representativeName()).isNull();
        assertThat(data.customer().idNumber()).isNull();
        assertThat(data.customer().idType()).isNull();
        assertThat(data.customer().idTitle()).isNull();
        // position comes from the entity, not the signer
        assertThat(data.customer().representativePosition()).isEqualTo("Owner");
    }

    @ParameterizedTest
    @CsvSource({"CCCD,ID number", "PASSPORT,Passport number", "OTHER,Other ID number"})
    void buildFillsSignerValuesFromSnapshot(SignerIdType idType, String title) {
        ContractTemplateData data = builder.build(project(BudgetCurrency.VND, "100"), contract, signer(idType),
                SIGN_DATE);

        assertThat(data.user()).isEqualTo(new ContractTemplateData.User("Nguyễn Văn A", idType.name(), title,
                "0123456789", "0911", "signer@example.com", "Đà Nẵng"));
        assertThat(data.customer().representativeName()).isEqualTo("Nguyễn Văn A");
        assertThat(data.customer().idNumber()).isEqualTo("0123456789");
        assertThat(data.customer().idType()).isEqualTo(idType.name());
        assertThat(data.customer().idTitle()).isEqualTo(title);
        // entity contact values are not replaced by the signer's
        assertThat(data.customer().entityPhone()).isEqualTo("0900");
        assertThat(data.customer().entityName()).isEqualTo("Hộ KD A");
    }

    @Test
    void buildTreatsBlankSignerValuesAndMissingIdTypeAsNull() {
        SignerInfo blank = SignerInfo.builder().name(" ").idNumber("").phone(" ").email("").address("  ").build();

        ContractTemplateData data = builder.build(project(BudgetCurrency.VND, "100"), contract, blank, SIGN_DATE);

        assertThat(data.user()).isEqualTo(ContractTemplateData.User.EMPTY);
        assertThat(data.customer().representativeName()).isNull();
        assertThat(data.customer().idNumber()).isNull();
        assertThat(data.customer().idTitle()).isNull();
    }

    @Test
    void buildKeepsMissingOptionalValuesAsJsonNull() {
        Project bare = Project.builder().id(UUID.randomUUID()).name(" ").nda(null).budgetCurrency(null)
                .featureSpecs(null).nonFunctional(null).build();

        ContractTemplateData data = builder.build(bare, null, null, null);

        assertThat(data.contract()).isEqualTo(new ContractTemplateData.Contract(null, null));
        assertThat(data.project()).isEqualTo(new ContractTemplateData.Project(null, null, null, null, null,
                null, null, false, null, "VND", null));
        assertThat(data.entity()).isEqualTo(new ContractTemplateData.Entity(null, null, null, null, null, null,
                null));
        assertThat(data.invoice()).isEqualTo(new ContractTemplateData.Invoice(null, null));

        JsonNode json = new ObjectMapper().valueToTree(data);
        for (String path : List.of("/contract/number", "/contract/signDate", "/project/price",
                "/project/developmentTime", "/customer/entityType", "/customer/representativeName",
                "/entity/type", "/user/name", "/user/idTitle", "/invoice/depositAmount", "/provider/name")) {
            assertThat(json.at(path).isNull()).as(path).isTrue();
        }
        assertThat(json.at("/features").isArray()).isTrue();
        assertThat(json.at("/nonFunctional").isArray()).isTrue();
        // without a price the invoices are not needed
        verifyNoInteractions(invoiceRepository);
    }

    @Test
    void buildReturnsEmptyArraysForEmptyLists() {
        ContractTemplateData data = builder.build(project(BudgetCurrency.VND, "100"), contract, null, SIGN_DATE);

        assertThat(data.features()).isEmpty();
        assertThat(data.nonFunctional()).isEmpty();
    }

    @Test
    void buildKeepsListOrderSkipsNullEntriesAndBlanksBecomeNull() {
        Project project = project(BudgetCurrency.VND, "100");
        project.setFeatureSpecs(new ArrayList<>(Arrays.asList(
                new FeatureSpec("B", "second", " "), null, new FeatureSpec("A", "", "ok"))));
        project.setNonFunctional(new ArrayList<>(Arrays.asList(
                new NonFunctionalRequirement("Z", "fast", ""), null,
                new NonFunctionalRequirement("Y", " ", "load test"))));

        ContractTemplateData data = builder.build(project, contract, null, SIGN_DATE);

        assertThat(data.features()).containsExactly(
                new ContractTemplateData.Feature("B", "second", null),
                new ContractTemplateData.Feature("A", null, "ok"));
        assertThat(data.nonFunctional()).containsExactly(
                new ContractTemplateData.NonFunctional("Z", "fast", null),
                new ContractTemplateData.NonFunctional("Y", null, "load test"));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "VND; 100000000; 100.000.000; 50.000.000; 50.000.000",
            "VND; 100000001; 100.000.001; 50.000.001; 50.000.000",
            "USD; 4000; 4.000,00; 2.000,00; 2.000,00",
            "USD; 100.01; 100,01; 50,01; 50,00"
    }, delimiter = ';')
    void buildFormatsMoneyAndFallsBackToComputedDeposit(BudgetCurrency currency, String price, String formatted,
                                                        String deposit, String balance) {
        Project project = project(currency, price);
        when(invoiceRepository.findByProject(project)).thenReturn(List.of());

        ContractTemplateData data = builder.build(project, contract, null, SIGN_DATE);

        assertThat(data.project().budgetCurrency()).isEqualTo(currency.name());
        assertThat(data.project().price()).isEqualTo(formatted);
        assertThat(data.invoice()).isEqualTo(new ContractTemplateData.Invoice(deposit, balance));
        verify(invoiceRepository).findByProject(project);
    }

    @Test
    void buildIgnoresChangeRequestDepositInvoices() {
        Project project = project(BudgetCurrency.VND, "100000000");
        Invoice crDeposit = invoice(InvoiceKind.DEPOSIT, "1000000");
        crDeposit.setChangeRequest(ChangeRequest.builder().build());
        when(invoiceRepository.findByProject(project))
                .thenReturn(List.of(crDeposit, invoice(InvoiceKind.DEPOSIT, "30000000")));

        ContractTemplateData data = builder.build(project, contract, null, SIGN_DATE);

        assertThat(data.invoice()).isEqualTo(new ContractTemplateData.Invoice("30.000.000", "70.000.000"));
    }

    @Test
    void buildUsesTheDepositInvoiceAmount() {
        Project project = project(BudgetCurrency.VND, "100000000");
        when(invoiceRepository.findByProject(project)).thenReturn(List.of(
                invoice(InvoiceKind.values()[InvoiceKind.values().length - 1], "1"),
                invoice(InvoiceKind.DEPOSIT, null),
                invoice(InvoiceKind.DEPOSIT, "30000000")));

        ContractTemplateData data = builder.build(project, contract, null, SIGN_DATE);

        assertThat(data.invoice()).isEqualTo(new ContractTemplateData.Invoice("30.000.000", "70.000.000"));
    }

    @Test
    void buildFallsBackWhenRepositoryReturnsNullOrProjectHasNoId() {
        Project stored = project(null, "100");
        when(invoiceRepository.findByProject(stored)).thenReturn(null);
        Project unsaved = project(null, "100");
        unsaved.setId(null);

        ContractTemplateData.Invoice expected = new ContractTemplateData.Invoice("50", "50");

        assertThat(builder.build(stored, contract, null, SIGN_DATE).invoice()).isEqualTo(expected);
        assertThat(builder.build(unsaved, contract, null, SIGN_DATE).invoice()).isEqualTo(expected);
        verify(invoiceRepository).findByProject(stored);
    }

    @Test
    void buildJsonRootHoldsBothPathShapesAndNoSignPlace() {
        ContractTemplateData data = builder.build(project(BudgetCurrency.VND, "100"), contract, null, SIGN_DATE);

        JsonNode json = new ObjectMapper().valueToTree(data);

        List<String> rootKeys = new java.util.ArrayList<>();
        json.fieldNames().forEachRemaining(rootKeys::add);
        assertThat(rootKeys).containsExactlyInAnyOrder("contract", "customer", "provider", "project", "invoice",
                "features", "nonFunctional", "entity", "user", "payment", "billing", "initialScope");
        assertThat(json.at("/contract").has("signPlace")).isFalse();
        assertThat(json.toString()).doesNotContain("signPlace");
    }

    @ParameterizedTest
    @EnumSource(EntityType.class)
    void buildPassesEntityTypeThroughAsStored(EntityType type) {
        Project project = project(BudgetCurrency.VND, "100");
        project.getEntity().setType(type);

        ContractTemplateData data = builder.build(project, contract, null, SIGN_DATE);

        assertThat(data.customer().entityType()).isEqualTo(type.name());
        assertThat(data.entity().type()).isEqualTo(type.name());
    }

    private static final String RAW = "<a & \"b\">\n'c'";
    private static final String ESCAPED = "&lt;a &amp; &quot;b&quot;&gt;<br>&#39;c&#39;";

    @Test
    void buildEscapesEveryUserTextPrintedByHtmlFields() {
        Project project = project(BudgetCurrency.VND, "100");
        project.setCode(RAW);
        project.setName(RAW);
        project.setDescription(RAW);
        project.setCurrentWebsiteUrl(RAW);
        project.setStyleDescription(RAW);
        project.setExpectedUsers(RAW);
        project.setEntity(ProjectEntityInfo.builder().type(EntityType.household).name(RAW).address(RAW)
                .taxId(RAW).phone(RAW).email(RAW).userPosition(RAW).build());
        SignerInfo signer = SignerInfo.builder().name(RAW).idType(SignerIdType.CCCD).idNumber(RAW).phone(RAW)
                .email(RAW).address(RAW).build();

        ContractTemplateData data = builder.build(project, contract, signer, SIGN_DATE);

        assertThat(data.project()).extracting("code", "name", "description", "currentWebsiteUrl",
                "styleDescription", "expectedUsers").containsOnly(ESCAPED);
        assertThat(data.entity()).extracting("name", "address", "taxId", "phone", "email", "userPosition")
                .containsOnly(ESCAPED);
        assertThat(data.customer()).extracting("entityName", "entityAddress", "entityTaxId", "entityPhone",
                "entityEmail", "representativeName", "representativePosition", "idNumber").containsOnly(ESCAPED);
        assertThat(data.user()).extracting("name", "idNumber", "phone", "email", "address").containsOnly(ESCAPED);
    }

    @Test
    void buildKeepsPlainTableCellsAndGeneratedValuesRaw() {
        Project project = project(BudgetCurrency.VND, "100");
        project.setFeatureSpecs(List.of(new FeatureSpec(RAW, RAW, RAW)));
        project.setNonFunctional(List.of(new NonFunctionalRequirement(RAW, RAW, RAW)));
        Contract rawContract = Contract.builder().contractNumber("FP&<1>").build();

        ContractTemplateData data = builder.build(project, rawContract, signer(SignerIdType.CCCD), SIGN_DATE);

        assertThat(data.features()).containsExactly(new ContractTemplateData.Feature(RAW, RAW, RAW));
        assertThat(data.nonFunctional()).containsExactly(new ContractTemplateData.NonFunctional(RAW, RAW, RAW));
        assertThat(data.contract()).isEqualTo(new ContractTemplateData.Contract("FP&<1>", "05/03/2026"));
        assertThat(data.project().type()).isEqualTo("Web app");
        assertThat(data.user().idTitle()).isEqualTo("ID number");
    }

    @ParameterizedTest
    @CsvSource(value = {
            "VIETNAM; VND; VND; null",
            "VIETNAM; USD; VND; 26.000",
            "GLOBAL; USD; USD; null",
            "GLOBAL; VND; USD; 26,000",
            "VIETNAM; null; VND; null",
            "GLOBAL; null; USD; 26,000"
    }, delimiter = ';', nullValues = "null")
    void buildSetsThePaymentCurrencyAndSendsTheRateOnlyWhenConverting(CustomerCountry country,
                                                                      BudgetCurrency currency,
                                                                      String paymentCurrency, String rate) {
        Project project = project(currency, "100");
        project.setCountry(country);

        ContractTemplateData data = builder.build(project, contract, null, SIGN_DATE);

        assertThat(data.payment()).isEqualTo(new ContractTemplateData.Payment(paymentCurrency, rate));
    }

    @Test
    void buildPrintsTheConfiguredRate() {
        Project project = project(BudgetCurrency.USD, "100");

        ContractTemplateData data = builderWithRate("25450.5").build(project, contract, null, SIGN_DATE);

        assertThat(data.payment().exchangeRate()).isEqualTo("25.450,5");
    }

    @ParameterizedTest
    @CsvSource(value = {
            "VND; 100000000; 100,000,000; 50,000,000",
            "USD; 4000; 4,000.00; 2,000.00"
    }, delimiter = ';')
    void buildUsesEnglishFormatsAndLabelsForAGlobalProject(BudgetCurrency currency, String price,
                                                           String formatted, String half) {
        Project project = project(currency, price);
        project.setCountry(CustomerCountry.GLOBAL);
        project.setType(ProjectType.BOT);

        ContractTemplateData data = builder.build(project, contract, null, LocalDate.of(2026, 9, 4));

        assertThat(data.contract().signDate()).isEqualTo("4 September 2026");
        assertThat(data.project().price()).isEqualTo(formatted);
        assertThat(data.project().budgetCurrency()).isEqualTo(currency.name());
        assertThat(data.invoice()).isEqualTo(new ContractTemplateData.Invoice(half, half));
        assertThat(data.project().type()).isEqualTo("AI &amp; Chatbot");
    }

    @Test
    void buildSendsNoDateForAGlobalProjectWithoutASignDate() {
        Project project = project(BudgetCurrency.USD, "100");
        project.setCountry(CustomerCountry.GLOBAL);

        assertThat(builder.build(project, contract, null, null).contract().signDate()).isNull();
    }

    private static Project continuous(BudgetCurrency currency, String rate) {
        Project project = project(currency, null);
        project.setContractType(ProjectContractType.CONTINUOUS);
        project.setPointRate(rate != null ? new BigDecimal(rate) : null);
        project.setDevelopmentDays(null);
        return project;
    }

    @Test
    void buildSendsEmptyBillingForAFixedPriceProjectEvenWithAStoredRate() {
        Project project = project(BudgetCurrency.VND, "100");
        project.setPointRate(new BigDecimal("500000"));

        assertThat(builder.build(project, contract, null, SIGN_DATE).billing())
                .isEqualTo(ContractTemplateData.Billing.EMPTY);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "VIETNAM; VND; 500000; 500.000",
            "GLOBAL; USD; 2; 2.00",
            "GLOBAL; VND; 500000; 500,000",
            "VIETNAM; VND; null; null"
    }, delimiter = ';', nullValues = "null")
    void buildFormatsTheRateOfAContinuousProjectWithSevenDaysDue(CustomerCountry country, BudgetCurrency currency,
                                                                  String rate, String formatted) {
        Project project = continuous(currency, rate);
        project.setCountry(country);

        ContractTemplateData data = builder.build(project, contract, null, SIGN_DATE);

        assertThat(data.billing()).isEqualTo(new ContractTemplateData.Billing(formatted, 7));
        assertThat(data.project().price()).isNull();
        assertThat(data.project().developmentTime()).isNull();
        verifyNoInteractions(invoiceRepository);
    }

    @Test
    void buildNumbersTheRequestedFeaturesAsEscapedLinesSkippingBlanks() {
        Project project = continuous(BudgetCurrency.VND, "1");
        project.setFeatures(new ArrayList<>(Arrays.asList(" Login ", null, "  ", "A<B")));

        ContractTemplateData.InitialScope scope = builder.build(project, contract, null, SIGN_DATE).initialScope();

        assertThat(scope).isEqualTo(new ContractTemplateData.InitialScope(true, "1. Login<br>2. A&lt;B",
                false, false));
    }

    @ParameterizedTest
    @CsvSource({"false,false,false", "true,false,true", "false,true,true", "true,true,true"})
    void buildMarksTheInitialScopePresentWhenAnyPartExists(boolean specs, boolean nonFunctional, boolean present) {
        Project project = continuous(BudgetCurrency.VND, "1");
        project.setFeatures(null);
        project.setFeatureSpecs(specs ? List.of(new FeatureSpec("n", "d", "a")) : List.of());
        project.setNonFunctional(nonFunctional
                ? List.of(new NonFunctionalRequirement("i", "r", "t")) : List.of());

        assertThat(builder.build(project, contract, null, SIGN_DATE).initialScope())
                .isEqualTo(new ContractTemplateData.InitialScope(present, null, specs, nonFunctional));
    }

    @Test
    void buildHasNoInitialScopeWhenRequestedFeaturesAreAllBlank() {
        Project project = continuous(BudgetCurrency.VND, "1");
        project.setFeatures(List.of(" ", ""));

        assertThat(builder.build(project, contract, null, SIGN_DATE).initialScope())
                .isEqualTo(new ContractTemplateData.InitialScope(false, null, false, false));
    }
}
