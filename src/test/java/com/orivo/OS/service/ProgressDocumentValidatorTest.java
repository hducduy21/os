package com.orivo.OS.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orivo.OS.dto.response.ProgressError;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ProgressDocumentValidator} (US-62, SD-epic-6 §5.1).
 *
 * @author Claude Code
 */
class ProgressDocumentValidatorTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final ProgressDocumentValidator validator = new ProgressDocumentValidator();

    @ParameterizedTest
    @ValueSource(strings = {
            "{'schemaVersion':1}",
            "{'schemaVersion':1,'sprint':null,'backlog':null,'epics':null}",
            "{'schemaVersion':1,'backlog':[],'epics':[]}",
            "{'schemaVersion':1,'sprint':{'name':'S','startDate':'2026-02-28','endDate':'2026-02-28'}}",
            "{'schemaVersion':1,'sprint':{'name':'S','startDate':'2028-02-29','tasks':[]}}",
            "{'schemaVersion':1,'backlog':[{'id':'T','title':'t','status':'TODO','points':0,'crCode':'CR-99'}]}",
            "{'schemaVersion':1,'backlog':[{'id':'T','title':'t','status':'DONE','points':100,'priority':'LOW',"
                    + "'epicId':'E'}],'epics':[{'id':'E','title':'e','status':'DONE'}]}"
    })
    void acceptsValidDocuments(String json) {
        assertThat(validate(json)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "1", "'x'", "null"})
    void rootMustBeAnObject(String json) {
        assertThat(paths(validate(json))).containsExactly("$");
    }

    @Test
    void nullRootIsRejected() {
        assertThat(paths(validator.validate(null))).containsExactly("$");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {}                                                   | schemaVersion
            {"schemaVersion":2}                                  | schemaVersion
            {"schemaVersion":"1"}                                | schemaVersion
            {"schemaVersion":1.0}                                | schemaVersion
            {"schemaVersion":1,"extra":1}                        | extra
            {"schemaVersion":1,"sprint":[]}                      | sprint
            {"schemaVersion":1,"sprint":{}}                      | sprint.name
            {"schemaVersion":1,"sprint":{"name":"  "}}           | sprint.name
            {"schemaVersion":1,"sprint":{"name":5}}              | sprint.name
            {"schemaVersion":1,"sprint":{"name":"S","x":1}}      | sprint.x
            {"schemaVersion":1,"sprint":{"name":"S","goal":1}}   | sprint.goal
            {"schemaVersion":1,"sprint":{"name":"S","startDate":"2026-02-30"}} | sprint.startDate
            {"schemaVersion":1,"sprint":{"name":"S","endDate":"01/02/2026"}}   | sprint.endDate
            {"schemaVersion":1,"sprint":{"name":"S","endDate":20260101}}       | sprint.endDate
            {"schemaVersion":1,"sprint":{"name":"S","startDate":"2026-01-02","endDate":"2026-01-01"}} | sprint.endDate
            {"schemaVersion":1,"sprint":{"name":"S","tasks":{}}} | sprint.tasks
            {"schemaVersion":1,"backlog":{}}                     | backlog
            {"schemaVersion":1,"backlog":[1]}                    | backlog[0]
            {"schemaVersion":1,"backlog":[{"title":"t","status":"TODO"}]}                  | backlog[0].id
            {"schemaVersion":1,"backlog":[{"id":"T","status":"TODO"}]}                     | backlog[0].title
            {"schemaVersion":1,"backlog":[{"id":"T","title":"t"}]}                         | backlog[0].status
            {"schemaVersion":1,"backlog":[{"id":"T","title":"t","status":"todo"}]}         | backlog[0].status
            {"schemaVersion":1,"backlog":[{"id":"T","title":"t","status":"TODO","priority":"URGENT"}]} | backlog[0].priority
            {"schemaVersion":1,"backlog":[{"id":"T","title":"t","status":"TODO","points":-1}]}   | backlog[0].points
            {"schemaVersion":1,"backlog":[{"id":"T","title":"t","status":"TODO","points":101}]}  | backlog[0].points
            {"schemaVersion":1,"backlog":[{"id":"T","title":"t","status":"TODO","points":1.5}]}  | backlog[0].points
            {"schemaVersion":1,"backlog":[{"id":"T","title":"t","status":"TODO","points":"3"}]}  | backlog[0].points
            {"schemaVersion":1,"backlog":[{"id":"T","title":"t","status":"TODO","epicId":"E"}]}  | backlog[0].epicId
            {"schemaVersion":1,"backlog":[{"id":"T","title":"t","status":"TODO","crCode":1}]}    | backlog[0].crCode
            {"schemaVersion":1,"backlog":[{"id":"T","title":"t","status":"TODO","foo":1}]}       | backlog[0].foo
            {"schemaVersion":1,"epics":{}}                       | epics
            {"schemaVersion":1,"epics":[null]}                   | epics[0]
            {"schemaVersion":1,"epics":[{"title":"e"}]}          | epics[0].id
            {"schemaVersion":1,"epics":[{"id":"E"}]}             | epics[0].title
            {"schemaVersion":1,"epics":[{"id":"E","title":"e","status":"BLOCKED"}]} | epics[0].status
            {"schemaVersion":1,"epics":[{"id":"E","title":"e"},{"id":" E ","title":"e"}]} | epics[1].id
            """)
    void reportsThePathOfEachViolation(String json, String path) {
        assertThat(paths(validate(json))).containsExactly(path);
    }

    @ParameterizedTest
    @CsvSource({"id,64", "title,255", "description,5000", "assignee,255", "blockedReason,1000"})
    void taskStringLimitsCountTrimmedCodePoints(String field, int max) {
        assertLimit("{'schemaVersion':1,'backlog':[{'id':'T','title':'t','status':'TODO'}]}",
                "/backlog/0", field, max, "backlog[0]." + field);
    }

    @ParameterizedTest
    @CsvSource({"id,64", "title,255", "summary,5000", "content,50000"})
    void epicStringLimits(String field, int max) {
        assertLimit("{'schemaVersion':1,'epics':[{'id':'E','title':'e'}]}",
                "/epics/0", field, max, "epics[0]." + field);
    }

    @ParameterizedTest
    @CsvSource({"name,255", "goal,5000"})
    void sprintStringLimits(String field, int max) {
        assertLimit("{'schemaVersion':1,'sprint':{'name':'S'}}", "/sprint", field, max, "sprint." + field);
    }

    @Test
    void taskIdsAreUniqueAcrossSprintAndBacklog() {
        assertThat(paths(validate("{'schemaVersion':1,'sprint':{'name':'S','tasks':[" + task("T") + "]},"
                + "'backlog':[" + task("T") + "]}"))).containsExactly("backlog[0].id");
    }

    @Test
    void taskLimitCountsSprintAndBacklogTogether() {
        String ok = "{'schemaVersion':1,'sprint':{'name':'S','tasks':[" + tasks(0, 250) + "]},'backlog':["
                + tasks(250, 500) + "]}";
        String tooMany = "{'schemaVersion':1,'sprint':{'name':'S','tasks':[" + tasks(0, 250) + "]},'backlog':["
                + tasks(250, 501) + "]}";

        assertThat(validate(ok)).isEmpty();
        assertThat(paths(validate(tooMany))).containsExactly("$");
    }

    @Test
    void epicLimit() {
        assertThat(validate("{'schemaVersion':1,'epics':[" + epics(50) + "]}")).isEmpty();
        assertThat(paths(validate("{'schemaVersion':1,'epics':[" + epics(51) + "]}"))).containsExactly("epics");
    }

    @Test
    void collectsAllErrorsButAtMostOneHundred() {
        assertThat(paths(validate("{'schemaVersion':3,'backlog':[{}]}")))
                .containsExactly("schemaVersion", "backlog[0].id", "backlog[0].title", "backlog[0].status");
        String many = "{'schemaVersion':1,'backlog':[" + "{},".repeat(59) + "{}]}";
        assertThat(validate(many)).hasSize(ProgressDocumentValidator.MAX_ERRORS);
    }

    @Test
    void messagesNeverEchoValues() {
        assertThat(validate("{'schemaVersion':1,'backlog':[{'id':'T','title':'t','status':'SECRET'}]}"))
                .allSatisfy(e -> assertThat(e.message()).doesNotContain("SECRET"));
    }

    private void assertLimit(String base, String pointer, String field, int max, String path) {
        JsonNode root = read(base);
        var node = (com.fasterxml.jackson.databind.node.ObjectNode) root.at(pointer);
        // surrogate pair = one code point; surrounding blanks do not count
        node.put(field, "  " + "😀".repeat(max) + "  ");
        assertThat(validator.validate(root)).isEmpty();
        node.put(field, "a".repeat(max + 1));
        assertThat(paths(validator.validate(root))).containsExactly(path);
    }

    private static String task(String id) {
        return "{'id':'" + id + "','title':'t','status':'TODO'}";
    }

    private static String tasks(int from, int to) {
        return IntStream.range(from, to).mapToObj(i -> task("T" + i)).collect(Collectors.joining(","));
    }

    private static String epics(int count) {
        return IntStream.range(0, count).mapToObj(i -> "{'id':'E" + i + "','title':'e'}")
                .collect(Collectors.joining(","));
    }

    private static JsonNode read(String json) {
        try {
            return MAPPER.readTree(json.replace('\'', '"'));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(e);
        }
    }

    @Test
    void nulCharacterInRequiredOrOptionalStringIsRejected() {
        // JSON escape \u0000: valid JSON, but Postgres JSONB cannot store it (US-62 fix)
        String json = "{\"schemaVersion\":1,\"sprint\":{\"name\":\"S\\u0000\",\"goal\":\"g\"},"
                + "\"backlog\":[{\"id\":\"T\",\"title\":\"t\",\"status\":\"TODO\",\"description\":\"a\\u0000b\"}],"
                + "\"epics\":[{\"id\":\"E\",\"title\":\"e\",\"content\":\"\\u0000\"}]}";

        List<ProgressError> errors = validator.validate(read(json));

        assertThat(paths(errors)).containsExactlyInAnyOrder("sprint.name", "backlog[0].description",
                "epics[0].content");
        assertThat(errors).allSatisfy(e -> assertThat(e.message()).contains("NUL"));
    }

    @Test
    void crCodeMustBeOneOfTheProjectCodes_errorsOnEachTaskPath() {
        JsonNode root = read("{'schemaVersion':1,'sprint':{'name':'S','tasks':["
                + "{'id':'A','title':'t','status':'TODO','crCode':'CR-01'},"
                + "{'id':'B','title':'t','status':'TODO','crCode':'cr-01'}]},"
                + "'backlog':[{'id':'C','title':'t','status':'TODO','crCode':'CR-02'},"
                + "{'id':'D','title':'t','status':'TODO','crCode':'  '},"
                + task("E") + "]}");

        assertThat(paths(validator.validate(root, java.util.Set.of("CR-01"))))
                .containsExactlyInAnyOrder("sprint.tasks[1].crCode", "backlog[0].crCode");
        assertThat(paths(validator.validate(root, java.util.Set.of()))).hasSize(3);
        // null = no project check
        assertThat(validator.validate(root, null)).isEmpty();
    }

    private List<ProgressError> validate(String json) {
        return validator.validate(read(json));
    }

    private static List<String> paths(List<ProgressError> errors) {
        return errors.stream().map(ProgressError::path).toList();
    }
}
