package com.orivo.OS.service;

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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link AppendixTemplateDataBuilder}.
 *
 * @author Claude Code
 */
class AppendixTemplateDataBuilderTest {

    private static final LocalDate DATE = LocalDate.of(2026, 3, 5);

    private final AppendixTemplateDataBuilder builder = new AppendixTemplateDataBuilder(new PaymentProperties(
            new BigDecimal("26000"), new BigDecimal("2"), new PaymentProperties.Payos(1L, 10_000_000_000L)));

    @Test
    void build_fullData_formatsMoneyDateAndEscapesMarkup() {
        ProjectEntityInfo entity = new ProjectEntityInfo();
        entity.setType(EntityType.small);
        entity.setName("A & B <Co>");
        Project project = Project.builder().code("FP-1").name("<b>Shop</b>").entity(entity).build();
        ChangeRequest cr = cr(new BigDecimal("12000000"), new BigDecimal("2000000"));
        cr.setTitle("x<y");
        SignerInfo signer = SignerInfo.builder().name("An & Co").idType(SignerIdType.CCCD).idNumber("079").build();

        AppendixTemplateData data = builder.build(cr, project, signer, DATE);

        assertThat(data.appendix().code()).isEqualTo("CR-03");
        assertThat(data.appendix().signDate()).isEqualTo("05/03/2026");
        assertThat(data.project().name()).isEqualTo(ContractMarkup.escapeHtml("<b>Shop</b>")).doesNotContain("<b>");
        assertThat(data.changeRequest().title()).isEqualTo(ContractMarkup.escapeHtml("x<y"));
        assertThat(data.changeRequest().price())
                .isEqualTo(MoneyFormatter.format(new BigDecimal("12000000"), BudgetCurrency.VND));
        assertThat(data.changeRequest().balance())
                .isEqualTo(MoneyFormatter.format(new BigDecimal("10000000"), BudgetCurrency.VND));
        assertThat(data.changeRequest().currency()).isEqualTo("VND");
        assertThat(data.changeRequest().hasDeposit()).isTrue();
        assertThat(data.entity().type()).isEqualTo("small");
        assertThat(data.entity().name()).isEqualTo(ContractMarkup.escapeHtml("A & B <Co>"));
        assertThat(data.user().name()).isEqualTo(ContractMarkup.escapeHtml("An & Co"));
        assertThat(data.user().idType()).isEqualTo("CCCD");
        assertThat(data.user().idTitle()).isEqualTo(SignerIdType.CCCD.title());
    }

    @Test
    void build_nullsAndBlanks_stayNullAndDepositZeroHidesClause() {
        SignerInfo blankSigner = SignerInfo.builder().name("  ").phone("").build();
        ChangeRequest cr = cr(null, null);

        AppendixTemplateData data = builder.build(cr, null, blankSigner, null);

        assertThat(data.appendix().signDate()).isNull();
        assertThat(data.project().code()).isNull();
        assertThat(data.changeRequest().price()).isNull();
        assertThat(data.changeRequest().balance()).isNull();
        assertThat(data.changeRequest().hasDeposit()).isFalse();
        assertThat(data.entity().type()).isNull();
        assertThat(data.entity().name()).isNull();
        assertThat(data.user().name()).isNull();
        assertThat(data.payment().currency()).isEqualTo("VND");
        assertThat(data.payment().exchangeRate()).isNull();
        assertThat(data.user().phone()).isNull();
        assertThat(data.user().idType()).isNull();
    }

    @Test
    void build_missingSigner_usesEmptyUser_andZeroDeposit() {
        AppendixTemplateData data = builder.build(cr(BigDecimal.TEN, BigDecimal.ZERO), Project.builder().build(),
                null, DATE);

        assertThat(data.user()).isEqualTo(AppendixTemplateData.User.EMPTY);
        assertThat(data.changeRequest().hasDeposit()).isFalse();
    }

    @Test
    void build_globalProject_formatsDateAndMoneyInEnglish() {
        Project project = Project.builder().country(CustomerCountry.GLOBAL).build();
        ChangeRequest cr = cr(new BigDecimal("4000"), new BigDecimal("1500.5"));
        cr.setCurrency(BudgetCurrency.USD);

        AppendixTemplateData data = builder.build(cr, project, null, DATE, "FP-2026-0001");

        assertThat(data.appendix().signDate()).isEqualTo("5 March 2026");
        assertThat(data.appendix().contractNumber()).isEqualTo("FP-2026-0001");
        assertThat(data.changeRequest().price()).isEqualTo("4,000.00");
        assertThat(data.changeRequest().deposit()).isEqualTo("1,500.50");
        assertThat(data.changeRequest().balance()).isEqualTo("2,499.50");
    }

    @ParameterizedTest
    @CsvSource(value = {
            "VIETNAM; VND; VND; null",
            "VIETNAM; USD; VND; 26.000",
            "GLOBAL; USD; USD; null",
            "GLOBAL; VND; USD; 26,000",
            "GLOBAL; null; USD; 26,000"
    }, delimiter = ';', nullValues = "null")
    void build_paymentFollowsTheCountryAndTheCrCurrency(CustomerCountry country, BudgetCurrency currency,
                                                        String paymentCurrency, String rate) {
        ChangeRequest cr = cr(BigDecimal.TEN, BigDecimal.ZERO);
        cr.setCurrency(currency);
        Project project = Project.builder().country(country).build();

        AppendixTemplateData data = builder.build(cr, project, null, DATE);

        assertThat(data.payment().currency()).isEqualTo(paymentCurrency);
        assertThat(data.payment().exchangeRate()).isEqualTo(rate);
    }

    private static ChangeRequest cr(BigDecimal price, BigDecimal deposit) {
        return ChangeRequest.builder().id(UUID.randomUUID()).seq(3).currency(BudgetCurrency.VND)
                .price(price).deposit(deposit).build();
    }
}
