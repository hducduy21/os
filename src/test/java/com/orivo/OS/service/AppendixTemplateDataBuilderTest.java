package com.orivo.OS.service;

import com.orivo.OS.dto.report.AppendixTemplateData;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectEntityInfo;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.EntityType;
import com.orivo.OS.entity.enums.SignerIdType;
import org.junit.jupiter.api.Test;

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

    private final AppendixTemplateDataBuilder builder = new AppendixTemplateDataBuilder();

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

    private static ChangeRequest cr(BigDecimal price, BigDecimal deposit) {
        return ChangeRequest.builder().id(UUID.randomUUID()).seq(3).currency(BudgetCurrency.VND)
                .price(price).deposit(deposit).build();
    }
}
