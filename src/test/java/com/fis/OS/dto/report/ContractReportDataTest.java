package com.fis.OS.dto.report;

import com.fis.OS.entity.Project;
import com.fis.OS.entity.ProjectEntityInfo;
import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.*;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link ContractReportData}.
 *
 * @author Claude Code
 */
class ContractReportDataTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 1, 5);

    @Test
    void from_fullProject_mapsAndFormatsValues() {
        UUID id = UUID.randomUUID();
        Project project = Project.builder()
                .id(id).code("FIS-2026-0001").name("Shop").type(ProjectType.WEBSITE).description("desc")
                .features(List.of("Blog", "Booking")).timeline(ProjectTimeline.URGENT).nda(true)
                .price(new BigDecimal("12000001"))
                .customer(User.builder().fullName("A").email("a@x.com").phone("090").companyName("Co").build())
                .entity(ProjectEntityInfo.builder().type(EntityType.shop).name("E").phone("091")
                        .email("e@x.com").address("Addr").taxId("123").build())
                .build();

        ContractReportData data = ContractReportData.from(project, TODAY);

        assertThat(data.getContractDate()).isEqualTo("05/01/2026");
        assertThat(data.getProjectId()).isEqualTo(id.toString());
        assertThat(data.getProjectType()).isEqualTo("WEBSITE");
        assertThat(data.getProjectTimeline()).isEqualTo("URGENT");
        assertThat(data.getProjectFeatures()).isEqualTo("Blog\nBooking");
        assertThat(data.getNda()).isTrue();
        assertThat(data.getPriceText()).isEqualTo("12.000.001");
        assertThat(data.getDepositAmount()).isEqualByComparingTo("6000000.5");
        assertThat(data.getDepositAmountText()).isEqualTo("6.000.000,5");
        assertThat(data.getCustomerName()).isEqualTo("A");
        assertThat(data.getCustomerCompany()).isEqualTo("Co");
        assertThat(data.getEntityType()).isEqualTo("shop");
        assertThat(data.getEntityTaxId()).isEqualTo("123");
    }

    @Test
    void from_emptyProject_usesEmptyTextAndNullAmounts() {
        Project project = Project.builder().features(null).nda(null).budgetCurrency(null).build();

        ContractReportData data = ContractReportData.from(project, TODAY);

        assertThat(data.getPrice()).isNull();
        assertThat(data.getDepositAmount()).isNull();
        assertThat(data.getNda()).isFalse();
        data.toParameters().forEach((name, value) -> {
            if (!List.of("price", "depositAmount", "nda", "contractDate").contains(name)) {
                assertThat(value).as(name).isEqualTo("");
            }
        });
    }

    @Test
    void toParameters_exposesEveryPropertyUnderItsName() throws IllegalAccessException {
        ContractReportData data = ContractReportData.from(
                Project.builder().name("Shop").price(BigDecimal.TEN).build(), TODAY);

        Map<String, Object> parameters = data.toParameters();

        List<Field> fields = Arrays.stream(ContractReportData.class.getDeclaredFields())
                .filter(f -> !Modifier.isStatic(f.getModifiers()) && !f.isSynthetic())
                .toList();
        assertThat(parameters).hasSize(fields.size());
        for (Field field : fields) {
            field.setAccessible(true);
            assertThat(parameters).containsEntry(field.getName(), field.get(data));
        }
    }
}
