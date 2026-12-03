package com.fis.OS.service;

import com.fis.OS.entity.Project;

/**
 * Renders the contract PDF of a project from the Jasper template {@code reports/contract.jrxml}.
 *
 * @author Claude Code
 */
public interface ContractPdfService {

    /** Hidden text in the template where the customer's signature is drawn. */
    String CUSTOMER_SIGN_PLACEHOLDER = "cus_sign_place";

    /** Hidden text in the template where the FIS signature is drawn. */
    String FIS_SIGN_PLACEHOLDER = "fis_sign_place";

    /**
     * Renders the contract of a project. Must be called inside a transaction (reads lazy associations).
     * The rendered PDF is checked to contain both signature placeholders.
     *
     * @param project the project (price must be set)
     * @return the PDF bytes
     * @throws com.fis.OS.exception.AppException {@code CONTRACT_TEMPLATE_MISSING} if the template is
     *         not on the classpath, {@code CONTRACT_GENERATION_FAILED} if compiling, filling, exporting
     *         fails or a signature placeholder is missing from the output
     */
    byte[] render(Project project);
}
