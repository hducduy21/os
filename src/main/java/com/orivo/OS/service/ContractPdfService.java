package com.orivo.OS.service;

import com.orivo.OS.dto.report.ContractTemplateData;

/**
 * Renders the contract PDF of a project from the Jasper template {@code reports/contract.jrxml}.
 *
 * @author Claude Code
 */
public interface ContractPdfService {

    /** Hidden text in the template where the customer's signature is drawn. */
    String CUSTOMER_SIGN_PLACEHOLDER = "cus_sign_place";

    /** Hidden text in the template where the Orivo signature is drawn. */
    String ORIVO_SIGN_PLACEHOLDER = "orivo_sign_place";

    /**
     * Renders the contract from its template data (JSON data source, SD-epic-3 §10.1). The rendered PDF is
     * checked to contain both signature placeholders.
     *
     * @param data the template data built by {@link ContractTemplateDataBuilder}
     * @return the PDF bytes
     * @throws com.orivo.OS.exception.AppException {@code CONTRACT_TEMPLATE_MISSING} if the template is
     *         not on the classpath, {@code CONTRACT_GENERATION_FAILED} if compiling, filling, exporting
     *         fails or a signature placeholder is missing from the output
     */
    byte[] render(ContractTemplateData data);
}
