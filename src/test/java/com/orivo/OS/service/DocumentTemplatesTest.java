package com.orivo.OS.service;

import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests of {@link DocumentTemplates}.
 *
 * @author Claude Code
 */
class DocumentTemplatesTest {

    private final DocumentTemplates templates = new DocumentTemplates("vi.jrxml", "en.jrxml",
            "continuous-vi.jrxml", "continuous-en.jrxml", "appendix-vi.jrxml", "appendix-en.jrxml");

    @ParameterizedTest
    @CsvSource(value = {
            "FIXED_PRICE; VIETNAM; vi.jrxml",
            "FIXED_PRICE; GLOBAL; en.jrxml",
            "null; VIETNAM; vi.jrxml",
            "null; GLOBAL; en.jrxml",
            "FIXED_PRICE; null; vi.jrxml",
            "CONTINUOUS; VIETNAM; continuous-vi.jrxml",
            "CONTINUOUS; GLOBAL; continuous-en.jrxml",
            "CONTINUOUS; null; continuous-vi.jrxml"
    }, delimiter = ';', nullValues = "null")
    void contract_choosesByCountry(ProjectContractType type, CustomerCountry country, String expected) {
        assertThat(templates.contract(type, country)).isEqualTo(expected);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectContractType.class, names = {"TIME_MATERIAL", "RETAINER"})
    void contract_typeWithoutTemplate_isRejected(ProjectContractType type) {
        assertThatThrownBy(() -> templates.contract(type, CustomerCountry.GLOBAL))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_CONTRACT_TYPE);
    }

    @ParameterizedTest
    @CsvSource(value = {"VIETNAM; appendix-vi.jrxml", "GLOBAL; appendix-en.jrxml", "null; appendix-vi.jrxml"},
            delimiter = ';', nullValues = "null")
    void appendix_choosesByCountry(CustomerCountry country, String expected) {
        assertThat(templates.appendix(country)).isEqualTo(expected);
    }

    @Test
    void defaultLocations_exist() {
        for (String location : new String[]{DocumentTemplates.CONTRACT_VI, DocumentTemplates.CONTRACT_EN,
                DocumentTemplates.CONTINUOUS_VI, DocumentTemplates.CONTINUOUS_EN, DocumentTemplates.APPENDIX_VI,
                DocumentTemplates.APPENDIX_EN}) {
            assertThat(new ClassPathResource(location.replace("classpath:", "")).exists()).as(location).isTrue();
        }
    }

    @ParameterizedTest
    @CsvSource({"VIETNAM,VI", "GLOBAL,EN"})
    void documentLanguage_followsTheCountry(CustomerCountry country, String language) {
        assertThat(country.documentLanguage().name()).isEqualTo(language);
    }
}
