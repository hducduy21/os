package com.orivo.OS.dto.request;

import com.orivo.OS.entity.enums.ProjectType;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Bean Validation rules of {@link ProjectLeadRequest} and {@link WebsiteLeadRequest}.
 *
 * @author Claude Code
 */
class LeadRequestValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void open() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void close() {
        factory.close();
    }

    @Test
    void adminRequest_requiresNameAndType_only() {
        assertThat(invalid(new ProjectLeadRequest())).containsExactlyInAnyOrder("name", "type");
    }

    @Test
    void adminRequest_limits() {
        ProjectLeadRequest request = new ProjectLeadRequest();
        request.setType(ProjectType.WEBSITE);
        request.setName("x".repeat(256));
        request.setContactName("x".repeat(256));
        request.setContactEmail("a@b");
        request.setContactPhone("123");
        request.setInternalNotes("x".repeat(5001));
        request.setDescription("x".repeat(10001));
        request.setBudget(new BigDecimal("-1"));
        request.setExpectedUsers("x".repeat(501));
        request.setEntityEmail("bad");

        assertThat(invalid(request)).containsExactlyInAnyOrder("name", "contactName", "contactEmail",
                "contactPhone", "internalNotes", "description", "budget", "expectedUsers", "entityEmail");
    }

    @Test
    void websiteRequest_requiredFields() {
        assertThat(invalid(new WebsiteLeadRequest()))
                .containsExactlyInAnyOrder("type", "description", "email", "phone");

        WebsiteLeadRequest blank = website();
        blank.setDescription("  ");
        blank.setEmail("  ");
        blank.setPhone("   ");
        assertThat(invalid(blank)).containsExactlyInAnyOrder("description", "email", "phone");
    }

    @Test
    void websiteRequest_formatAndBoundaries_honeypotNotValidated() {
        WebsiteLeadRequest request = website();
        request.setDescription("x".repeat(10000));
        request.setReferralNote("x".repeat(100000));
        assertThat(invalid(request)).isEmpty();

        request.setDescription("x".repeat(10001));
        request.setEmail("a@b");
        request.setPhone("abc");
        assertThat(invalid(request)).containsExactlyInAnyOrder("description", "email", "phone");
    }

    private static WebsiteLeadRequest website() {
        WebsiteLeadRequest request = new WebsiteLeadRequest();
        request.setType(ProjectType.WEBSITE);
        request.setDescription("Shop");
        request.setEmail(" a@b.com ");
        request.setPhone("0901234567");
        return request;
    }

    private static Set<String> invalid(Object request) {
        return validator.validate(request).stream().map(v -> v.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }
}
