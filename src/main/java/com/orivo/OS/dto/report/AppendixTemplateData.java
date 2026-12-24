package com.orivo.OS.dto.report;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * JSON root passed to the Change Request appendix templates {@code reports/appendix.jrxml} and
 * {@code reports/appendix-en.jrxml} (US-136) through a {@code JsonDataSource} (US-27-BE-1, SD-epic-4-change-request §6). Missing values are JSON {@code null} (never the
 * text "null"). The appendix only references the original contract by its number ({@code appendix.contractNumber},
 * "Phụ lục của Hợp đồng số ..."); Bên A / Bên B details are not restated (user bug fix 2026-12-19, supersedes the
 * 2026-12-03 / 2026-12-16 "no reference" decision). Built by {@link com.orivo.OS.service.AppendixTemplateDataBuilder}.
 *
 * @param appendix      appendix code and sign date
 * @param project       project code and name
 * @param changeRequest CR content and money
 * @param entity        Bên A entity values (same paths as the contract template)
 * @param user          signer values from the project contract snapshot (all null when absent)
 * @param payment       payment currency and conversion rate, by the same rules as the contract
 * @author Claude Code
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record AppendixTemplateData(
        Appendix appendix,
        Project project,
        ChangeRequest changeRequest,
        Entity entity,
        User user,
        ContractTemplateData.Payment payment) {

    /**
     * Appendix values.
     *
     * @param code           the CR code, e.g. {@code CR-01}
     * @param signDate       sign date {@code dd/MM/yyyy}, or {@code 24 December 2026} in English (generation date, Asia/Ho_Chi_Minh)
     * @param contractNumber number of the original project contract, e.g. {@code FP-2026-0001}; null when absent
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Appendix(String code, String signDate, String contractNumber) {
    }

    /**
     * Project values (the only reference printed by the appendix).
     *
     * @param code project code
     * @param name project name
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Project(String code, String name) {
    }

    /**
     * Change Request values; money formatted in the CR currency.
     *
     * @param title       CR title
     * @param description CR description
     * @param price       CR price
     * @param deposit     CR deposit (0 formatted when none)
     * @param balance     price minus deposit
     * @param currency    CR currency code (null stored -> VND)
     * @param hasDeposit  true when the deposit is greater than 0 (drives the deposit clause)
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record ChangeRequest(String title, String description, String price, String deposit, String balance,
                                String currency, boolean hasDeposit) {
    }

    /**
     * Entity values ({@code entity.*}).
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
     * Signer values ({@code user.*}); all null when the project contract has no signer snapshot.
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

        /** Signer with every value null. */
        public static final User EMPTY = new User(null, null, null, null, null, null, null);
    }
}
