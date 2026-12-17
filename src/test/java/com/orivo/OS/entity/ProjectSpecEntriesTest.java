package com.orivo.OS.entity;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests the JSON round trip and defaults of the project spec lists (US-34).
 *
 * @author Claude Code
 */
class ProjectSpecEntriesTest {

    private static final String MULTI_LINE = "Dòng một: đăng nhập\n\n  Dòng hai: \"thanh toán\"\r\n";

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void newProject_hasEmptySpecLists() {
        for (Project project : List.of(new Project(), Project.builder().build())) {
            assertThat(project.getFeatureSpecs()).isNotNull().isEmpty();
            assertThat(project.getNonFunctional()).isNotNull().isEmpty();
            assertThat(project.getDevelopmentDays()).isNull();
        }
    }

    @Test
    void featureSpecs_vietnameseMultiLine_roundTripsInOrder() throws Exception {
        List<FeatureSpec> specs = List.of(new FeatureSpec("Đặt hàng", MULTI_LINE, MULTI_LINE),
                new FeatureSpec("A", null, null));

        List<FeatureSpec> result = mapper.readValue(mapper.writeValueAsString(specs), new TypeReference<>() {
        });

        assertThat(result).containsExactlyElementsOf(specs);
    }

    @Test
    void nonFunctional_vietnameseMultiLine_roundTripsInOrder() throws Exception {
        List<NonFunctionalRequirement> nfrs = List.of(
                new NonFunctionalRequirement("Hiệu năng", MULTI_LINE, MULTI_LINE),
                new NonFunctionalRequirement("A", null, null));

        List<NonFunctionalRequirement> result =
                mapper.readValue(mapper.writeValueAsString(nfrs), new TypeReference<>() {
                });

        assertThat(result).containsExactlyElementsOf(nfrs);
    }

    @Test
    void unknownProperties_areIgnored() throws Exception {
        assertThat(mapper.readValue("{\"name\":\"n\",\"extra\":1}", FeatureSpec.class).getName()).isEqualTo("n");
        assertThat(mapper.readValue("{\"item\":\"i\",\"extra\":1}", NonFunctionalRequirement.class).getItem())
                .isEqualTo("i");
    }
}
