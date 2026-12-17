package com.orivo.OS.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orivo.OS.entity.progress.ProgressDocument;
import com.orivo.OS.entity.progress.ProgressTask;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ProgressDocumentNormalizer} (US-62).
 *
 * @author Claude Code
 */
class ProgressDocumentNormalizerTest {

    private final ProgressDocumentNormalizer normalizer = new ProgressDocumentNormalizer();

    @Test
    void missingAndNullArraysBecomeEmpty() throws Exception {
        ProgressDocument doc = normalizer.normalize(
                new ObjectMapper().readTree("{\"schemaVersion\":1,\"backlog\":null}"));

        assertThat(doc.schemaVersion()).isEqualTo(1);
        assertThat(doc.sprint()).isNull();
        assertThat(doc.backlog()).isEmpty();
        assertThat(doc.epics()).isEmpty();
    }

    @Test
    void trimsStringsAndNullsBlankOptionals() throws Exception {
        ProgressDocument doc = normalizer.normalize(new ObjectMapper().readTree("""
                {"schemaVersion":1,
                 "sprint":{"name":" S1 ","goal":"   ","startDate":" 2026-01-01 "},
                 "backlog":[{"id":" T ","title":" t ","status":" TODO ","description":"","points":0,
                             "crCode":" CR-01 "}],
                 "epics":[{"id":"E","title":"e","content":" # H ","status":null}]}
                """));

        assertThat(doc.sprint().name()).isEqualTo("S1");
        assertThat(doc.sprint().goal()).isNull();
        assertThat(doc.sprint().startDate()).isEqualTo("2026-01-01");
        assertThat(doc.sprint().endDate()).isNull();
        assertThat(doc.sprint().tasks()).isEmpty();
        assertThat(doc.backlog()).containsExactly(
                new ProgressTask("T", "t", "TODO", null, null, null, 0, null, null, "CR-01"));
        assertThat(doc.epics().get(0).content()).isEqualTo("# H");
        assertThat(doc.epics().get(0).status()).isNull();
    }
}
