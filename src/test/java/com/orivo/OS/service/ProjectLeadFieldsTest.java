package com.orivo.OS.service;

import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.ParameterizedTest;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.dto.request.ProjectLeadRequest;
import com.orivo.OS.entity.FeatureSpec;
import com.orivo.OS.entity.NonFunctionalRequirement;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.ProjectLinks;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.EntityType;
import org.junit.jupiter.params.provider.ValueSource;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.enums.ProjectTimeline;
import com.orivo.OS.entity.enums.ProjectType;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.support.LeadTestData;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * Unit tests of {@link ProjectLeadFields} (US-101/US-102).
 *
 * @author Claude Code
 */
class ProjectLeadFieldsTest {

    @Test
    void apply_copiesAndNormalizesEveryField() {
        ProjectLeadRequest request = minimal();
        request.setContactName("  Nam\u0000 ");
        request.setContactEmail(" Nam@Example.COM ");
        request.setContactPhone(" 0901234567 ");
        request.setInternalNotes(" call\nlater ");
        request.setName(" Shop ");
        request.setDescription("line1\nline2\u0000");
        request.setTimeline(ProjectTimeline.URGENT);
        request.setBudget(new BigDecimal("10.50"));
        request.setBudgetCurrency("USD");
        request.setCurrentWebsiteUrl(" https://a.com ");
        request.setContractType("FIXED_PRICE");
        request.setNda(true);
        request.setFeatures(List.of(" Cart ", "Cart", "Pay"));
        request.setEntityType(EntityType.values()[0]);
        request.setEntityName(" Orivo ");
        request.setEntityAddress(" 1 Street ");
        ProjectLinks links = new ProjectLinks();
        links.setDesignLink("https://d.com");
        links.setRepoLink("  ");
        request.setLinks(links);
        ProjectLead lead = new ProjectLead();

        ProjectLeadFields.apply(request, lead, false);

        assertThat(lead.getContactName()).isEqualTo("Nam");
        assertThat(lead.getContactEmail()).isEqualTo("nam@example.com");
        assertThat(lead.getContactPhone()).isEqualTo("0901234567");
        assertThat(lead.getInternalNotes()).isEqualTo(" call\nlater ");
        assertThat(lead.getName()).isEqualTo("Shop");
        assertThat(lead.getDescription()).isEqualTo("line1\nline2");
        assertThat(lead.getTimeline()).isEqualTo(ProjectTimeline.URGENT);
        assertThat(lead.getBudget()).isEqualByComparingTo("10.5");
        assertThat(lead.getBudgetCurrency()).isEqualTo(BudgetCurrency.USD);
        assertThat(lead.getCurrentWebsiteUrl()).isEqualTo("https://a.com");
        assertThat(lead.getContractType()).isEqualTo(ProjectContractType.FIXED_PRICE);
        assertThat(lead.isNda()).isTrue();
        assertThat(lead.getFeatures()).containsExactly("Cart", "Pay");
        assertThat(lead.getEntity().getName()).isEqualTo("Orivo");
        assertThat(lead.getEntity().getAddress()).isEqualTo("1 Street");
        assertThat(lead.getLinks().getDesignLink()).isEqualTo("https://d.com");
        assertThat(lead.getLinks().getRepoLink()).isNull();
    }

    @Test
    void apply_stripsNulFromListsAndLinks() {
        ProjectLeadRequest request = minimal();
        request.setFeatures(List.of("a\u0000b", "ab"));
        request.setFeatureSpecs(List.of(new FeatureSpec("S\u0000pec", "d\u0000\nx", "o\u0000k")));
        request.setNonFunctional(List.of(new NonFunctionalRequirement("I\u0000tem", "r\u0000q", "t\u0000m")));
        request.setLinks(new ProjectLinks("d\u0000l", "o\u0000c", "r\u0000l", "m\u0000l", "\u0000"));
        ProjectLead lead = new ProjectLead();

        ProjectLeadFields.apply(request, lead, false);

        assertThat(lead.getFeatures()).containsExactly("ab");
        assertThat(lead.getFeatureSpecs()).containsExactly(new FeatureSpec("Spec", "d\nx", "ok"));
        assertThat(lead.getNonFunctional()).containsExactly(new NonFunctionalRequirement("Item", "rq", "tm"));
        assertThat(lead.getLinks()).isEqualTo(new ProjectLinks("dl", "oc", "rl", "ml", null));
    }

    @Test
    void apply_fullReplace_clearsOptionalFieldsAndLists() {
        ProjectLead lead = LeadTestData.shared();
        lead.setInternalNotes("notes");
        lead.setBudget(BigDecimal.TEN);
        lead.setNda(true);
        lead.setFeatures(List.of("a"));
        lead.setFeatureSpecs(List.of(FeatureSpec.builder().name("a").build()));
        lead.setNonFunctional(List.of(NonFunctionalRequirement.builder().item("a").build()));
        lead.setLinks(new ProjectLinks());
        ProjectLeadRequest request = new ProjectLeadRequest();
        request.setName("Shop");
        request.setType(ProjectType.BOT);
        request.setContactPhone("0901234567");
        request.setContactName("  ");

        ProjectLeadFields.apply(request, lead, false);

        assertThat(lead.getContactEmail()).isNull();
        assertThat(lead.getContactName()).isNull();
        assertThat(lead.getInternalNotes()).isNull();
        assertThat(lead.getDescription()).isNull();
        assertThat(lead.getBudget()).isNull();
        assertThat(lead.getBudgetCurrency()).isEqualTo(BudgetCurrency.VND);
        assertThat(lead.isNda()).isFalse();
        assertThat(lead.getFeatures()).isEmpty();
        assertThat(lead.getFeatureSpecs()).isEmpty();
        assertThat(lead.getNonFunctional()).isEmpty();
        assertThat(lead.getEntity()).isNull();
        assertThat(lead.getLinks()).isNull();
        // link and lifecycle columns are not part of the request
        assertThat(lead.getLinkId()).isNotNull();
    }

    @Test
    void apply_allErrorsReportedAtOnce_andLeadUnchanged() {
        ProjectLeadRequest request = minimal();
        request.setContactEmail("  ");
        request.setContactPhone(null);
        request.setBudgetCurrency("EUR");
        request.setContractType("HOURLY");
        request.setEntityType(EntityType.small);
        ProjectLead lead = LeadTestData.draft();

        FieldValidationException e = catchThrowableOfType(FieldValidationException.class,
                () -> ProjectLeadFields.apply(request, lead, true));

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(e.getFieldErrors()).containsOnlyKeys("contactEmail", "description", "budgetCurrency",
                "contractType", "entityAddress");
        assertThat(e.getFieldErrors()).containsEntry("contactEmail", ProjectLeadFields.CONTACT_REQUIRED);
        assertThat(lead.getName()).isEqualTo("Shop");
        assertThat(lead.getContactEmail()).isEqualTo("nam@example.com");
    }

    @Test
    void apply_badSpec_isInvalidProjectSpecs_andLeadUnchanged() {
        ProjectLeadRequest request = minimal();
        request.setName("Other");
        request.setFeatureSpecs(List.of(FeatureSpec.builder().name(" ").build()));
        ProjectLead lead = LeadTestData.draft();

        FieldValidationException e = catchThrowableOfType(FieldValidationException.class,
                () -> ProjectLeadFields.apply(request, lead, false));

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_PROJECT_SPECS);
        assertThat(e.getFieldErrors()).containsKey("featureSpecs[0].name");
        assertThat(lead.getName()).isEqualTo("Shop");
    }

    @Test
    void requireShareable_listsEveryMissingField() {
        ProjectLead lead = new ProjectLead();
        lead.setDescription("  ");

        FieldValidationException e = catchThrowableOfType(FieldValidationException.class,
                () -> ProjectLeadFields.requireShareable(lead, true));

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PROJECT_LEAD_INCOMPLETE);
        assertThat(e.getFieldErrors()).containsOnlyKeys("name", "type", "description", "contactEmail");
    }

    @Test
    void requireShareable_contactEmailOnlyNeededForSending() {
        ProjectLead lead = LeadTestData.draft();
        lead.setContactEmail(null);

        ProjectLeadFields.requireShareable(lead, false);
        FieldValidationException e = catchThrowableOfType(FieldValidationException.class,
                () -> ProjectLeadFields.requireShareable(lead, true));
        assertThat(e.getFieldErrors()).containsOnlyKeys("contactEmail");
    }

    private static ProjectLeadRequest minimal() {
        ProjectLeadRequest request = new ProjectLeadRequest();
        request.setName("Shop");
        request.setType(ProjectType.WEBSITE);
        request.setContactEmail("a@b.com");
        return request;
    }

    // ---------------------------------------------------------------- country (US-127)

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "NULL,    NULL, VIETNAM, VND",
            "GLOBAL,  NULL, GLOBAL,  USD",
            "GLOBAL,  VND,  GLOBAL,  VND",
            "VIETNAM, USD,  VIETNAM, USD"})
    void apply_currencyDefaultsFromCountry_sentCurrencyWins(String country, String currency,
                                                           CustomerCountry expectedCountry, BudgetCurrency expected) {
        ProjectLeadRequest request = minimal();
        request.setCountry(country);
        request.setBudgetCurrency(currency);
        ProjectLead lead = new ProjectLead();

        ProjectLeadFields.apply(request, lead, false);

        assertThat(lead.getCountry()).isEqualTo(expectedCountry);
        assertThat(lead.getBudgetCurrency()).isEqualTo(expected);
    }

    @Test
    void apply_absentCountry_keepsTheLeadsCountry_andUsesItsCurrency() {
        ProjectLead lead = LeadTestData.draft();
        lead.setCountry(CustomerCountry.GLOBAL);

        ProjectLeadFields.apply(minimal(), lead, false);

        assertThat(lead.getCountry()).isEqualTo(CustomerCountry.GLOBAL);
        assertThat(lead.getBudgetCurrency()).isEqualTo(BudgetCurrency.USD);
    }

    @Test
    void apply_unknownCountry_isAFieldError() {
        ProjectLeadRequest request = minimal();
        request.setCountry("US");

        FieldValidationException e = catchThrowableOfType(FieldValidationException.class,
                () -> ProjectLeadFields.apply(request, new ProjectLead(), false));

        assertThat(e.getFieldErrors()).containsOnlyKeys("country");
    }

    @Test
    void apply_continuousContractType_isAccepted() {
        ProjectLeadRequest request = minimal();
        request.setContractType("CONTINUOUS");
        ProjectLead lead = new ProjectLead();

        ProjectLeadFields.apply(request, lead, false);

        assertThat(lead.getContractType()).isEqualTo(ProjectContractType.CONTINUOUS);
    }

    @ParameterizedTest
    @ValueSource(strings = {"TIME_MATERIAL", "RETAINER", "continuous"})
    void apply_unavailableContractType_isAFieldError(String raw) {
        ProjectLeadRequest request = minimal();
        request.setContractType(raw);

        assertThatThrownBy(() -> ProjectLeadFields.apply(request, new ProjectLead(), false))
                .isInstanceOfSatisfying(FieldValidationException.class, e -> assertThat(e.getFieldErrors())
                        .containsEntry("contractType", ProjectLeadFields.CONTRACT_TYPE_INVALID));
    }
}
