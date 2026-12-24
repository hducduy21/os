package com.orivo.OS.service;

import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.ProjectStage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/** Unit tests for {@link ActivityText} (BUG-157). */
class ActivityTextTest {

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "2000, USD, 'USD 2,000.00'",
            "50000000, VND, 'VND 50,000,000'",
            "2000, NULL, 'VND 2,000'"
    })
    void money_usesEnglishSeparatorsWithTheCodeFirst(String amount, BudgetCurrency currency, String expected) {
        assertThat(ActivityText.money(new BigDecimal(amount), currency)).isEqualTo(expected);
    }

    @Test
    void money_nullAmount_isEmpty() {
        assertThat(ActivityText.money(null, BudgetCurrency.USD)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(ProjectStage.class)
    void stage_usesTheSameNameAsTheEnglishNotifications(ProjectStage stage) throws IOException {
        Properties labels = new Properties();
        try (Reader reader = new InputStreamReader(
                getClass().getResourceAsStream("/i18n/notifications_en.properties"), StandardCharsets.UTF_8)) {
            labels.load(reader);
        }

        assertThat(ActivityText.stage(stage)).isEqualTo(labels.getProperty("notification.label.stage." + stage));
    }
}
