package com.fis.OS.dto.report;

import com.fis.OS.entity.Project;
import com.fis.OS.entity.ProjectEntityInfo;
import com.fis.OS.entity.User;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Values passed to the contract Jasper template ({@code reports/contract.jrxml}).
 * Every property is available to the template both as a report parameter ({@code $P{name}})
 * and as a field of the single data-source row ({@code $F{name}}). Text values are never null
 * (empty string instead), so templates do not print "null".
 *
 * @author Claude Code
 */
@Getter
@Builder
public class ContractReportData {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Locale VIETNAMESE = Locale.forLanguageTag("vi-VN");
    private static final BigDecimal TWO = new BigDecimal("2");

    private final String contractDate;
    private final String projectId;
    private final String projectCode;
    private final String projectName;
    private final String projectType;
    private final String projectDescription;
    private final String projectFeatures;
    private final String projectTimeline;
    private final String contractType;
    private final Boolean nda;
    private final BigDecimal price;
    private final String priceText;
    private final BigDecimal depositAmount;
    private final String depositAmountText;
    private final String budgetCurrency;
    private final String customerName;
    private final String customerEmail;
    private final String customerPhone;
    private final String customerCompany;
    private final String entityType;
    private final String entityName;
    private final String entityPhone;
    private final String entityEmail;
    private final String entityAddress;
    private final String entityTaxId;

    /**
     * Builds the template values of a project. Must be called inside a transaction
     * (reads the lazy customer association).
     *
     * @param project the project the contract is generated for
     * @param today   the contract date
     * @return the template values
     */
    public static ContractReportData from(Project project, LocalDate today) {
        User customer = project.getCustomer();
        ProjectEntityInfo entity = project.getEntity() != null ? project.getEntity() : new ProjectEntityInfo();
        BigDecimal price = project.getPrice();
        BigDecimal deposit = price != null ? price.divide(TWO) : null;
        List<String> features = project.getFeatures();
        return ContractReportData.builder()
                .contractDate(today.format(DATE_FORMAT))
                .projectId(text(project.getId()))
                .projectCode(text(project.getCode()))
                .projectName(text(project.getName()))
                .projectType(text(project.getType()))
                .projectDescription(text(project.getDescription()))
                .projectFeatures(features != null ? String.join("\n", features) : "")
                .projectTimeline(text(project.getTimeline()))
                .contractType(text(project.getContractType()))
                .nda(Boolean.TRUE.equals(project.getNda()))
                .price(price)
                .priceText(money(price))
                .depositAmount(deposit)
                .depositAmountText(money(deposit))
                .budgetCurrency(text(project.getBudgetCurrency()))
                .customerName(customer != null ? text(customer.getFullName()) : "")
                .customerEmail(customer != null ? text(customer.getEmail()) : "")
                .customerPhone(customer != null ? text(customer.getPhone()) : "")
                .customerCompany(customer != null ? text(customer.getCompanyName()) : "")
                .entityType(text(entity.getType()))
                .entityName(text(entity.getName()))
                .entityPhone(text(entity.getPhone()))
                .entityEmail(text(entity.getEmail()))
                .entityAddress(text(entity.getAddress()))
                .entityTaxId(text(entity.getTaxId()))
                .build();
    }

    /**
     * Returns the same values as a Jasper parameter map (parameter name = property name).
     * Parameters the template does not declare are ignored by Jasper.
     *
     * @return mutable parameter map
     */
    public Map<String, Object> toParameters() {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("contractDate", contractDate);
        params.put("projectId", projectId);
        params.put("projectCode", projectCode);
        params.put("projectName", projectName);
        params.put("projectType", projectType);
        params.put("projectDescription", projectDescription);
        params.put("projectFeatures", projectFeatures);
        params.put("projectTimeline", projectTimeline);
        params.put("contractType", contractType);
        params.put("nda", nda);
        params.put("price", price);
        params.put("priceText", priceText);
        params.put("depositAmount", depositAmount);
        params.put("depositAmountText", depositAmountText);
        params.put("budgetCurrency", budgetCurrency);
        params.put("customerName", customerName);
        params.put("customerEmail", customerEmail);
        params.put("customerPhone", customerPhone);
        params.put("customerCompany", customerCompany);
        params.put("entityType", entityType);
        params.put("entityName", entityName);
        params.put("entityPhone", entityPhone);
        params.put("entityEmail", entityEmail);
        params.put("entityAddress", entityAddress);
        params.put("entityTaxId", entityTaxId);
        return params;
    }

    private static String text(Object value) {
        return value != null ? value.toString() : "";
    }

    private static String money(BigDecimal amount) {
        return amount != null ? NumberFormat.getNumberInstance(VIETNAMESE).format(amount) : "";
    }
}
