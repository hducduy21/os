package com.orivo.OS.service;

import com.orivo.OS.config.PaymentProperties;
import com.orivo.OS.dto.report.AppendixTemplateData;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectEntityInfo;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.EmailLanguage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Builds the JSON data of the Change Request appendix template (US-27-BE-1, SD-epic-4-change-request §6) from the
 * CR, its project and the signer snapshot of the project contract ({@code contracts.signer_info}; absent -> every
 * signer value null, printed blank, never blocks). Money is formatted with {@link MoneyFormatter} in the CR currency;
 * balance = price - deposit; {@code hasDeposit} = deposit &gt; 0. User/admin text printed by HTML-markup fields
 * (CR title/description, project code/name, entity and signer values) is escaped with {@link ContractMarkup}
 * (BUG-030); blank text counts as missing. The original contract is referenced only by its number
 * ({@code appendix.contractNumber}); Bên A / Bên B details are not printed by the template.
 * The project country (none = VIETNAM) decides the language of money and date and the payment terms (US-136).
 * Stateless, no repository access.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AppendixTemplateDataBuilder {

    private final PaymentProperties paymentProperties;

    /**
     * Builds the appendix template data.
     *
     * @param cr             the Change Request (price set)
     * @param project        the CR's project
     * @param signerSnapshot the project contract's signer snapshot, or null when there is none
     * @param signDate       the sign date (generation date, Asia/Ho_Chi_Minh); may be null
     * @return the immutable template data
     */
    public AppendixTemplateData build(ChangeRequest cr, Project project, SignerInfo signerSnapshot,
                                      LocalDate signDate) {
        return build(cr, project, signerSnapshot, signDate, null);
    }

    /**
     * Builds the appendix template data, referencing the original project contract by its number.
     *
     * @param cr             the Change Request (price set)
     * @param project        the CR's project
     * @param signerSnapshot the project contract's signer snapshot, or null when there is none
     * @param signDate       the sign date (generation date, Asia/Ho_Chi_Minh); may be null
     * @param contractNumber the original project contract number; may be null
     * @return the immutable template data
     */
    public AppendixTemplateData build(ChangeRequest cr, Project project, SignerInfo signerSnapshot,
                                      LocalDate signDate, String contractNumber) {
        log.info("build - start: cr={} signer={}", cr.getId(), signerSnapshot != null);
        ProjectEntityInfo entity = project != null && project.getEntity() != null
                ? project.getEntity() : new ProjectEntityInfo();
        CustomerCountry country = project != null ? project.getCountry() : CustomerCountry.DEFAULT;
        EmailLanguage language = country.documentLanguage();
        AppendixTemplateData data = new AppendixTemplateData(
                new AppendixTemplateData.Appendix(ChangeRequestMapper.code(cr.getSeq()),
                        DocumentValues.signDate(signDate, language), markup(contractNumber)),
                new AppendixTemplateData.Project(
                        project != null ? markup(project.getCode()) : null,
                        project != null ? markup(project.getName()) : null),
                changeRequest(cr, language),
                new AppendixTemplateData.Entity(entity.getType() != null ? entity.getType().name() : null,
                        markup(entity.getName()), markup(entity.getAddress()), markup(entity.getTaxId()),
                        markup(entity.getPhone()), markup(entity.getEmail()), markup(entity.getUserPosition())),
                user(signerSnapshot),
                DocumentValues.payment(country, ProjectMoney.orDefault(cr.getCurrency()),
                        paymentProperties.usdVndRate()));
        log.info("build - end: cr={}", cr.getId());
        return data;
    }

    private static AppendixTemplateData.ChangeRequest changeRequest(ChangeRequest cr, EmailLanguage language) {
        BudgetCurrency currency = ProjectMoney.orDefault(cr.getCurrency());
        BigDecimal price = cr.getPrice();
        BigDecimal deposit = cr.getDeposit() != null ? cr.getDeposit() : BigDecimal.ZERO;
        BigDecimal balance = price != null ? price.subtract(deposit) : null;
        return new AppendixTemplateData.ChangeRequest(markup(cr.getTitle()), markup(cr.getDescription()),
                money(price, currency, language), money(deposit, currency, language),
                money(balance, currency, language), currency.name(), deposit.signum() > 0);
    }

    private static AppendixTemplateData.User user(SignerInfo signer) {
        if (signer == null) {
            return AppendixTemplateData.User.EMPTY;
        }
        return new AppendixTemplateData.User(markup(signer.getName()),
                signer.getIdType() != null ? signer.getIdType().name() : null,
                signer.getIdType() != null ? signer.getIdType().title() : null,
                markup(signer.getIdNumber()), markup(signer.getPhone()), markup(signer.getEmail()),
                markup(signer.getAddress()));
    }

    private static String money(BigDecimal amount, BudgetCurrency currency, EmailLanguage language) {
        return amount != null ? MoneyFormatter.format(amount, currency, language) : null;
    }

    /** Blank -> null, otherwise escaped for an HTML-markup field (BUG-030). */
    private static String markup(String value) {
        return value != null && !value.isBlank() ? ContractMarkup.escapeHtml(value) : null;
    }
}
