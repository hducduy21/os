package com.orivo.OS.dto.report;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * JSON root passed to the contract templates {@code reports/contract.jrxml} (Vietnamese) and
 * {@code reports/contract-en.jrxml} (English, US-135), and to the continuous contracts {@code reports/continuous.jrxml}
 * and {@code reports/continuous-en.jrxml} (US-138, US-139), through a {@code JsonDataSource}
 * (US-37, SD-epic-3 §10). It carries both the template paths ({@code contract}, {@code customer},
 * {@code provider}, {@code project}, {@code invoice}, {@code features}, {@code nonFunctional}) and the sample
 * paths of {@code input-contract.json} ({@code entity}, {@code user}). Missing values are JSON {@code null}
 * (never the text "null"); lists are always arrays. Built by
 * {@link com.orivo.OS.service.ContractTemplateDataBuilder}.
 *
 * @param contract      contract number and sign date
 * @param customer      customer (Bên A) values in template paths
 * @param provider      provider (Bên B) values; always null values (hard-coded in the template)
 * @param project       project values
 * @param invoice       deposit and final balance amounts
 * @param features      agreed features in saved order
 * @param nonFunctional non-functional requirements in saved order
 * @param entity        entity values in sample paths
 * @param user          signer values in sample paths (all null on first generation)
 * @param payment       payment currency and conversion rate
 * @param billing       rate per story point of a continuous project; null values for Fixed Price
 * @param initialScope  what Appendix 01 of a continuous contract prints
 * @author Claude Code
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ContractTemplateData(
        Contract contract,
        Customer customer,
        Provider provider,
        Project project,
        Invoice invoice,
        List<Feature> features,
        List<NonFunctional> nonFunctional,
        Entity entity,
        User user,
        Payment payment,
        Billing billing,
        InitialScope initialScope) {

    /**
     * Canonical constructor: copies the lists (null -> empty).
     */
    public ContractTemplateData {
        features = features != null ? List.copyOf(features) : List.of();
        nonFunctional = nonFunctional != null ? List.copyOf(nonFunctional) : List.of();
    }

    /**
     * Contract values.
     *
     * @param number   contract number, e.g. {@code FP-2026-0001}
     * @param signDate sign date in the document language: {@code dd/MM/yyyy}, or {@code 24 December 2026} in English
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Contract(String number, String signDate) {
    }

    /**
     * Customer (Bên A) values in template paths.
     *
     * @param entityType             stored entity type, as is
     * @param entityName             entity name
     * @param entityAddress          entity address
     * @param entityTaxId            entity tax ID
     * @param entityPhone            entity phone
     * @param entityEmail            entity email
     * @param representativeName     signer name (null on first generation)
     * @param representativePosition position of the representative ({@code entity.userPosition})
     * @param idNumber               signer ID number (null on first generation)
     * @param idType                 signer ID type name (null on first generation)
     * @param idTitle                title of the ID type (null on first generation)
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Customer(String entityType, String entityName, String entityAddress, String entityTaxId,
                           String entityPhone, String entityEmail, String representativeName,
                           String representativePosition, String idNumber, String idType, String idTitle) {
    }

    /**
     * Provider (Bên B) values; no source, always null (the template hard-codes Bên B).
     *
     * @param name                   provider name
     * @param bankAccount            bank account
     * @param bankName               bank name
     * @param representativeName     representative name
     * @param representativePosition representative position
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Provider(String name, String bankAccount, String bankName, String representativeName,
                           String representativePosition) {

        /** Provider with every value null. */
        public static final Provider EMPTY = new Provider(null, null, null, null, null);
    }

    /**
     * Project values.
     *
     * @param code              project code
     * @param name              project name
     * @param type              project type label in the document language
     * @param description       description
     * @param currentWebsiteUrl current website URL
     * @param styleDescription  style description
     * @param expectedUsers     expected users
     * @param nda               NDA flag (null stored -> false)
     * @param price             formatted price in the project currency
     * @param budgetCurrency    project currency (null stored -> VND)
     * @param developmentTime   development days, number only
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Project(String code, String name, String type, String description, String currentWebsiteUrl,
                          String styleDescription, String expectedUsers, boolean nda, String price,
                          String budgetCurrency, Integer developmentTime) {
    }

    /**
     * Invoice amounts, formatted in the project currency.
     *
     * @param depositAmount      deposit amount
     * @param finalBalanceAmount price minus deposit
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Invoice(String depositAmount, String finalBalanceAmount) {
    }

    /**
     * How the customer pays (SD-epic-16 §3).
     *
     * @param currency     payment currency: VND for VIETNAM projects, USD for GLOBAL projects
     * @param exchangeRate formatted VND per 1 USD, null when the project currency is the payment currency
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Payment(String currency, String exchangeRate) {
    }

    /**
     * Billing terms of a continuous project (SD-epic-17 §3).
     *
     * @param pointRate      rate per story point, formatted in the project currency
     * @param invoiceDueDays days until a period invoice is due
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Billing(String pointRate, Integer invoiceDueDays) {

        /** Billing with every value null (Fixed Price). */
        public static final Billing EMPTY = new Billing(null, null);
    }

    /**
     * Initial scope of a continuous project. The Fixed Price templates do not read it.
     *
     * @param present           true when Appendix 01 is printed: at least one of the three parts below exists
     * @param requestedFeatures features requested by the customer, one numbered line each; null when there are none
     * @param specifications    true when there are feature specifications
     * @param nonFunctional     true when there are non-functional requirements
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record InitialScope(boolean present, String requestedFeatures, boolean specifications,
                               boolean nonFunctional) {
    }

    /**
     * One agreed feature.
     *
     * @param name        feature name
     * @param description description
     * @param acceptance  acceptance criteria
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Feature(String name, String description, String acceptance) {
    }

    /**
     * One non-functional requirement.
     *
     * @param item        requirement item
     * @param requirement the requirement
     * @param testMethod  how it is tested
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record NonFunctional(String item, String requirement, String testMethod) {
    }

    /**
     * Entity values in sample paths ({@code entity.*}).
     *
     * @param type         stored entity type, as is
     * @param name         entity name
     * @param address      entity address
     * @param taxId        tax ID
     * @param phone        phone
     * @param email        email
     * @param userPosition position of the representative
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Entity(String type, String name, String address, String taxId, String phone, String email,
                         String userPosition) {
    }

    /**
     * Signer values in sample paths ({@code user.*}); all null on first generation.
     *
     * @param name     signer name
     * @param idType   ID type enum name
     * @param idTitle  title of the ID type
     * @param idNumber ID number
     * @param phone    phone
     * @param email    email
     * @param address  address
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record User(String name, String idType, String idTitle, String idNumber, String phone, String email,
                       String address) {

        /** Signer with every value null (first generation). */
        public static final User EMPTY = new User(null, null, null, null, null, null, null);
    }
}
