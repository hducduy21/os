package com.orivo.OS.service;

import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.ProjectContractType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Chooses the Jasper template of a document by contract type and project country (US-135, SD-epic-16 §2): GLOBAL
 * projects get the English template, VIETNAM projects the Vietnamese one. A missing English file is an error of the
 * renderer; there is deliberately no fallback to another language.
 *
 * @author Claude Code
 */
@Component
public class DocumentTemplates {

    /** Default Vietnamese Fixed Price contract; override with {@code app.contract.template-location}. */
    public static final String CONTRACT_VI = "classpath:reports/contract.jrxml";
    /** Default English Fixed Price contract; override with {@code app.contract.template-location-en}. */
    public static final String CONTRACT_EN = "classpath:reports/contract-en.jrxml";

    private final String contractVi;
    private final String contractEn;

    /**
     * Creates the selection.
     *
     * @param contractVi Spring resource location of the Vietnamese Fixed Price contract
     * @param contractEn Spring resource location of the English Fixed Price contract
     */
    public DocumentTemplates(@Value("${app.contract.template-location:" + CONTRACT_VI + "}") String contractVi,
                             @Value("${app.contract.template-location-en:" + CONTRACT_EN + "}") String contractEn) {
        this.contractVi = contractVi;
        this.contractEn = contractEn;
    }

    /**
     * Returns the contract template.
     *
     * @param type    the contract type; null counts as Fixed Price
     * @param country the project country
     * @return the Spring resource location
     * @throws com.orivo.OS.exception.AppException {@code INVALID_CONTRACT_TYPE} for a type without a template
     */
    public String contract(ProjectContractType type, CustomerCountry country) {
        ContractNumbering.resolveType(type); // only Fixed Price has templates today
        return country == CustomerCountry.GLOBAL ? contractEn : contractVi;
    }
}
