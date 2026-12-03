package com.fis.OS.entity;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fis.OS.entity.enums.EntityType;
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
}
