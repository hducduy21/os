package com.orivo.OS.service;

import com.orivo.OS.dto.report.ContractTemplateData;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.EmailLanguage;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Template values that contracts and Change Request appendices print by the same rules (US-135/US-136, SD-epic-16 §3).
 *
 * @author Claude Code
 */
public final class DocumentValues {

    /** Sign date of a Vietnamese document; the template splits it. */
    public static final DateTimeFormatter SIGN_DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    /** Sign date of an English document, printed as sent. */
    public static final DateTimeFormatter SIGN_DATE_FORMAT_EN =
            DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    private DocumentValues() {
    }

    /**
     * Formats the sign date in the document language.
     *
     * @param date     the date, may be null
     * @param language the document language
     * @return the text, or null without a date
     */
    public static String signDate(LocalDate date, EmailLanguage language) {
        if (date == null) {
            return null;
        }
        return date.format(language == EmailLanguage.EN ? SIGN_DATE_FORMAT_EN : SIGN_DATE_FORMAT);
    }

    /**
     * VIETNAM projects are paid in VND, GLOBAL projects in USD ({@link PaymentConversion}); the rate is sent only when
     * the invoices have to be converted.
     *
     * @param country  the project country
     * @param currency the currency of the amounts in the document
     * @param rate     VND per 1 USD, the server setting at generation time
     * @return the payment currency and, when converted, the formatted rate
     */
    public static ContractTemplateData.Payment payment(CustomerCountry country, BudgetCurrency currency,
                                                       BigDecimal rate) {
        boolean paidInUsd = country == CustomerCountry.GLOBAL;
        BudgetCurrency paymentCurrency = paidInUsd ? BudgetCurrency.USD : BudgetCurrency.VND;
        BudgetCurrency convertedFrom = paidInUsd ? BudgetCurrency.VND : BudgetCurrency.USD;
        return new ContractTemplateData.Payment(paymentCurrency.name(),
                currency == convertedFrom ? MoneyFormatter.formatRate(rate, country.documentLanguage()) : null);
    }
}
