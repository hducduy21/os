package com.orivo.OS.entity;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orivo.OS.entity.enums.EntityType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests the JSON round trip Hibernate performs on {@link ProjectEntityInfo}.
 *
 * @author Claude Code
 */
class ProjectEntityInfoTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void serialize_doesNotWriteEmptyProperty() throws Exception {
        String json = mapper.writeValueAsString(ProjectEntityInfo.builder().name("Test Company").build());

        assertThat(json).doesNotContain("empty");
    }

    @Test
    void deserialize_roundTripsAllFields() throws Exception {
        ProjectEntityInfo info = ProjectEntityInfo.builder()
                .type(EntityType.small).name("Test Company").phone("+84901234567")
                .email("a@b.vn").address("HCMC").taxId("0312345678").timezone("Asia/Ho_Chi_Minh")
                .build();

        ProjectEntityInfo result = mapper.readValue(mapper.writeValueAsString(info), ProjectEntityInfo.class);

        assertThat(result).usingRecursiveComparison().isEqualTo(info);
    }

    @Test
    void deserialize_legacyEmptyKey_isIgnored() throws Exception {
        ProjectEntityInfo result = mapper.readValue("{\"name\":\"Test Company\",\"empty\":false}", ProjectEntityInfo.class);

        assertThat(result.getName()).isEqualTo("Test Company");
    }

    @Test
    void deserialize_legacyJsonWithoutUserPosition_loadsNull() throws Exception {
        ProjectEntityInfo result = mapper.readValue("{\"name\":\"Test Company\"}", ProjectEntityInfo.class);

        assertThat(result.getName()).isEqualTo("Test Company");
        assertThat(result.getUserPosition()).isNull();
    }

    @Test
    void userPosition_roundTripsThroughJson() throws Exception {
        ProjectEntityInfo info = ProjectEntityInfo.builder().userPosition("Gi\u00e1m \u0111\u1ed1c").build();

        ProjectEntityInfo result = mapper.readValue(mapper.writeValueAsString(info), ProjectEntityInfo.class);

        assertThat(result).isEqualTo(info);
    }

    @Test
    void merge_userPosition_nullKeepsAndValueOverrides() {
        ProjectEntityInfo current = ProjectEntityInfo.builder().userPosition("Director").build();

        assertThat(current.merge(new ProjectEntityInfo()).getUserPosition()).isEqualTo("Director");
        assertThat(current.merge(ProjectEntityInfo.builder().userPosition("CEO").build()).getUserPosition())
                .isEqualTo("CEO");
        assertThat(current.getUserPosition()).isEqualTo("Director");
    }

    @Test
    void isEmpty_onlyUserPosition_isFalse() {
        assertThat(ProjectEntityInfo.builder().userPosition("Director").build().isEmpty()).isFalse();
        assertThat(new ProjectEntityInfo().isEmpty()).isTrue();
    }
}
