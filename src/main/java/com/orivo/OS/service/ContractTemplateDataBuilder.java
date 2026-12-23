package com.orivo.OS.service;

import com.orivo.OS.config.PaymentProperties;
import com.orivo.OS.dto.report.ContractTemplateData;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.FeatureSpec;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.NonFunctionalRequirement;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectEntityInfo;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.ProjectType;
import com.orivo.OS.repository.InvoiceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Builds the JSON data of the contract template (US-37, SD-epic-3 §10.2) from the project, its contract
 * record and, on regeneration, the signer snapshot. Missing values stay null (blank text counts as missing);
 * lists are always arrays, in saved order. Entity type is passed as stored, with no mapping. The
 * project country decides the language of the money, the date and the project type label, and the payment currency
 * (US-135, SD-epic-16 §3). User/admin text
 * printed by the template's HTML-markup fields (entity, signer and project values) is escaped with
 * {@link ContractMarkup} so it prints literally with its line breaks (BUG-030); feature and non-functional
 * values stay raw because the template prints them in plain-text table cells.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ContractTemplateDataBuilder {

    /** Format of {@code contract.signDate} in a Vietnamese contract; the template splits it. */
    public static final DateTimeFormatter SIGN_DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    /** Format of {@code contract.signDate} in an English contract, printed as sent. */
    public static final DateTimeFormatter SIGN_DATE_FORMAT_EN =
            DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    private final InvoiceRepository invoiceRepository;
    private final NotificationMessages messages;
    private final PaymentProperties paymentProperties;

    /**
     * Builds the template data. Must be called inside a transaction (reads the project's invoices).
     *
     * @param project        the project (price normally set)
     * @param contract       the contract record (number)
     * @param signerSnapshot the submitted signer info; null on first generation, so no signer value is sent
     *                       even if the user profile holds signer info
     * @param signDate       the sign date (latest generation date, Asia/Ho_Chi_Minh); may be null
     * @return the immutable template data
     */
    public ContractTemplateData build(Project project, Contract contract, SignerInfo signerSnapshot,
                                      LocalDate signDate) {
        log.info("build - start: project={} signer={}", project.getId(), signerSnapshot != null);
        EmailLanguage language = project.getCountry().documentLanguage();
        ProjectEntityInfo entity = project.getEntity() != null ? project.getEntity() : new ProjectEntityInfo();
        String entityType = entity.getType() != null ? entity.getType().name() : null;
        SignerInfo signer = signerSnapshot != null ? signerSnapshot : new SignerInfo();
        String idType = signer.getIdType() != null ? signer.getIdType().name() : null;
        String idTitle = signer.getIdType() != null ? signer.getIdType().title() : null;

        List<ContractTemplateData.Feature> features = features(project.getFeatureSpecs());
        List<ContractTemplateData.NonFunctional> nonFunctional = nonFunctional(project.getNonFunctional());
        ContractTemplateData data = new ContractTemplateData(
                new ContractTemplateData.Contract(
                        contract != null ? text(contract.getContractNumber()) : null,
                        signDate(signDate, language)),
                new ContractTemplateData.Customer(entityType, markup(entity.getName()), markup(entity.getAddress()),
                        markup(entity.getTaxId()), markup(entity.getPhone()), markup(entity.getEmail()),
                        markup(signer.getName()), markup(entity.getUserPosition()), markup(signer.getIdNumber()),
                        idType, idTitle),
                ContractTemplateData.Provider.EMPTY,
                project(project, language),
                invoice(project, language),
                features,
                nonFunctional,
                new ContractTemplateData.Entity(entityType, markup(entity.getName()), markup(entity.getAddress()),
                        markup(entity.getTaxId()), markup(entity.getPhone()), markup(entity.getEmail()),
                        markup(entity.getUserPosition())),
                signerSnapshot == null ? ContractTemplateData.User.EMPTY
                        : new ContractTemplateData.User(markup(signer.getName()), idType, idTitle,
                        markup(signer.getIdNumber()), markup(signer.getPhone()), markup(signer.getEmail()),
                        markup(signer.getAddress())),
                payment(project, language),
                billing(project, language),
                initialScope(project, !features.isEmpty(), !nonFunctional.isEmpty()));
        log.info("build - end: project={}", project.getId());
        return data;
    }

    private static String signDate(LocalDate date, EmailLanguage language) {
        if (date == null) {
            return null;
        }
        return date.format(language == EmailLanguage.EN ? SIGN_DATE_FORMAT_EN : SIGN_DATE_FORMAT);
    }

    /**
     * VIETNAM projects are paid in VND, GLOBAL projects in USD ({@link PaymentConversion}); the rate is the server
     * setting at generation time and is sent only when the invoices have to be converted.
     */
    private ContractTemplateData.Payment payment(Project project, EmailLanguage language) {
        boolean paidInUsd = project.getCountry() == CustomerCountry.GLOBAL;
        BudgetCurrency paymentCurrency = paidInUsd ? BudgetCurrency.USD : BudgetCurrency.VND;
        BudgetCurrency convertedFrom = paidInUsd ? BudgetCurrency.VND : BudgetCurrency.USD;
        boolean converted = ProjectMoney.currencyOf(project) == convertedFrom;
        return new ContractTemplateData.Payment(paymentCurrency.name(),
                converted ? MoneyFormatter.formatRate(paymentProperties.usdVndRate(), language) : null);
    }

    /** Rate per story point and payment term, only for a continuous project (US-138, SD-epic-17 §3). */
    private static ContractTemplateData.Billing billing(Project project, EmailLanguage language) {
        if (!project.isContinuous()) {
            return ContractTemplateData.Billing.EMPTY;
        }
        return new ContractTemplateData.Billing(
                money(project.getPointRate(), ProjectMoney.currencyOf(project), language), InvoiceTerms.PERIOD_DUE_DAYS);
    }

    private static ContractTemplateData.InitialScope initialScope(Project project, boolean specifications,
                                                                  boolean nonFunctional) {
        String requested = requestedFeatures(project.getFeatures());
        return new ContractTemplateData.InitialScope(requested != null || specifications || nonFunctional, requested,
                specifications, nonFunctional);
    }

    /** One numbered line per requested feature, escaped for the HTML-markup field; null when there are none. */
    private static String requestedFeatures(List<String> features) {
        if (features == null) {
            return null;
        }
        List<String> names = features.stream().filter(name -> text(name) != null).map(String::strip).toList();
        return markup(IntStream.range(0, names.size()).mapToObj(i -> (i + 1) + ". " + names.get(i))
                .collect(Collectors.joining("\n")));
    }

    private ContractTemplateData.Project project(Project project, EmailLanguage language) {
        BudgetCurrency currency = ProjectMoney.currencyOf(project);
        return new ContractTemplateData.Project(
                markup(project.getCode()), markup(project.getName()),
                typeLabel(project.getType(), language),
                markup(project.getDescription()), markup(project.getCurrentWebsiteUrl()),
                markup(project.getStyleDescription()), markup(project.getExpectedUsers()),
                Boolean.TRUE.equals(project.getNda()), money(project.getPrice(), currency, language), currency.name(),
                project.getDevelopmentDays());
    }

    /** Project type label in the document language; escaped because the template prints it in an HTML-markup field. */
    private String typeLabel(ProjectType type, EmailLanguage language) {
        return type == null ? null
                : markup(messages.text("notification.label.projectType." + type.name(), language, type.name()));
    }

    /**
     * Deposit = amount of the project's DEPOSIT invoice, or {@link ProjectMoney#depositOf} of the price when
     * there is none (migrated rows); balance = price - deposit. Both null without a price.
     */
    private ContractTemplateData.Invoice invoice(Project project, EmailLanguage language) {
        BigDecimal price = project.getPrice();
        if (price == null) {
            return new ContractTemplateData.Invoice(null, null);
        }
        BudgetCurrency currency = ProjectMoney.currencyOf(project);
        BigDecimal deposit = depositInvoiceAmount(project);
        if (deposit == null) {
            deposit = ProjectMoney.depositOf(price, currency);
        }
        return new ContractTemplateData.Invoice(money(deposit, currency, language),
                money(price.subtract(deposit), currency, language));
    }

    private BigDecimal depositInvoiceAmount(Project project) {
        if (project.getId() == null) {
            return null;
        }
        List<Invoice> invoices = invoiceRepository.findByProject(project);
        if (invoices == null) {
            return null;
        }
        // the project's own deposit only: CR deposit invoices (US-30) never feed the contract
        return invoices.stream()
                .filter(i -> i.getKind() == InvoiceKind.DEPOSIT && i.getAmount() != null
                        && i.getChangeRequest() == null)
                .map(Invoice::getAmount)
                .findFirst()
                .orElse(null);
    }

    private static List<ContractTemplateData.Feature> features(List<FeatureSpec> specs) {
        if (specs == null) {
            return List.of();
        }
        return specs.stream().filter(Objects::nonNull)
                .map(s -> new ContractTemplateData.Feature(text(s.getName()), text(s.getDescription()),
                        text(s.getAcceptance())))
                .toList();
    }

    private static List<ContractTemplateData.NonFunctional> nonFunctional(List<NonFunctionalRequirement> items) {
        if (items == null) {
            return List.of();
        }
        return items.stream().filter(Objects::nonNull)
                .map(n -> new ContractTemplateData.NonFunctional(text(n.getItem()), text(n.getRequirement()),
                        text(n.getTestMethod())))
                .toList();
    }

    private static String money(BigDecimal amount, BudgetCurrency currency, EmailLanguage language) {
        return amount != null ? MoneyFormatter.format(amount, currency, language) : null;
    }

    /**
     * User/admin text printed by a {@code markup="html"} field of the template: missing as in {@link #text},
     * otherwise escaped by {@link ContractMarkup#escapeHtml} so it prints literally (BUG-030).
     */
    private static String markup(String value) {
        return ContractMarkup.escapeHtml(text(value));
    }

    /**
     * Blank text counts as missing: the template then prints its own placeholder. Used as is only for values
     * printed by plain-text fields (feature / non-functional table cells) or generated by the system.
     */
    private static String text(String value) {
        return value != null && !value.isBlank() ? value : null;
    }
}
