package com.orivo.OS.service;

import com.orivo.OS.dto.report.ContractTemplateData;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.ProjectContractType;

/**
 * Renders the contract PDF of a project from the Jasper template chosen by {@link DocumentTemplates}.
 *
 * @author Claude Code
 */
public interface ContractPdfService {

    /** Hidden text in the template where the customer's signature is drawn. */
    String CUSTOMER_SIGN_PLACEHOLDER = "cus_sign_place";

    /** Hidden text in the template where the Orivo signature is drawn. */
    String ORIVO_SIGN_PLACEHOLDER = "orivo_sign_place";

    /** Hidden text in the template before the sign date, where the place of signing is written. */
    String SIGN_PLACE_PLACEHOLDER = "sign_place";

    /**
     * Renders the contract from its template data (JSON data source, SD-epic-3 §10.1). The rendered PDF is
     * checked to contain all three placeholders.
     *
     * @param data the template data built by {@link ContractTemplateDataBuilder}
     * @param type    the contract type; null counts as Fixed Price
     * @param country the project country, which decides the language of the document
     * @return the PDF bytes
     * @throws com.orivo.OS.exception.AppException {@code CONTRACT_TEMPLATE_MISSING} if the template is
     *         not on the classpath (never replaced by another language), {@code CONTRACT_GENERATION_FAILED} if compiling, filling, exporting
     *         fails or a placeholder is missing from the output
     */
    byte[] render(ContractTemplateData data, ProjectContractType type, CustomerCountry country);
}
