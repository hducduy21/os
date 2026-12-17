package com.orivo.OS.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orivo.OS.dto.request.AssignLeadRequest;
import com.orivo.OS.dto.request.CreateProjectRequest;
import com.orivo.OS.dto.request.PriceConfirmationRequest;
import com.orivo.OS.dto.request.SetPriceRequest;
import com.orivo.OS.dto.request.UpdateProjectRequest;
import com.orivo.OS.dto.response.ProjectDetailResponse;
import com.orivo.OS.dto.response.ProjectSummaryResponse;
import com.orivo.OS.entity.ProjectLinks;
import com.orivo.OS.entity.enums.PriceDecision;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.GlobalExceptionHandler;
import com.orivo.OS.repository.ProjectActivityRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.service.ProjectService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.ArgumentMatchers.argThat;

/**
 * Bean Validation tests (US-10, BE-1) for the project request bodies, run through {@link ProjectController} and
 * {@link AdminController} with the real validator and {@link GlobalExceptionHandler} in a standalone MockMvc
 * (no Spring context, no DB).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ProjectRequestValidationTest {

    private static final UUID ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Mock
    private ProjectService projectService;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ProjectActivityRepository projectActivityRepository;

    private MockMvc projectMvc;
    private MockMvc adminMvc;
    private final ObjectMapper om = new ObjectMapper();

    @BeforeEach
    void setUp() {
        projectMvc = MockMvcBuilders.standaloneSetup(
                        new ProjectController(projectService, projectRepository, projectActivityRepository))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        adminMvc = MockMvcBuilders.standaloneSetup(new AdminController(projectService, null, null, null))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    // ------------------------------------------------------------ helpers

    private Map<String, Object> validCreate() {
        Map<String, Object> m = new HashMap<>();
        m.put("name", "Shop");
        m.put("type", "WEBSITE");
        m.put("description", "Sell things");
        return m;
    }

    private RequestBuilder create(Map<String, Object> body) throws Exception {
        return multipart("/api/projects").file(new MockMultipartFile("data", "", MediaType.APPLICATION_JSON_VALUE,
                om.writeValueAsBytes(body)));
    }

    private MockHttpServletRequestBuilder adminPatch(Map<String, Object> body) throws Exception {
        return patch("/api/admin/projects/{id}", ID).contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsBytes(body));
    }

    private JsonNode expect400(MockMvc mvc, RequestBuilder req) throws Exception {
        MvcResult r = mvc.perform(req).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR")).andReturn();
        return om.readTree(r.getResponse().getContentAsString());
    }

    private String err(JsonNode body, String field) {
        return body.at("/data/fieldErrors/" + field).asText();
    }

    private void stubCreateOk() {
        when(projectService.createProject(any(), any())).thenReturn(new ProjectSummaryResponse());
    }

    private void stubUpdateOk() {
        when(projectService.updateProject(any(), any())).thenReturn(new ProjectDetailResponse());
    }

    // ------------------------------------------------------------ create: required

    @Test
    void create_valid_returns201() throws Exception {
        stubCreateOk();
        projectMvc.perform(create(validCreate())).andExpect(status().isCreated());
        verify(projectService).createProject(any(CreateProjectRequest.class), any());
    }

    @Test
    void create_withoutNameTypeDescription_listsAllThreeFields() throws Exception {
        JsonNode body = expect400(projectMvc, create(new HashMap<>()));

        assertThat(err(body, "name")).isEqualTo("is required");
        assertThat(err(body, "type")).isEqualTo("is required");
        assertThat(err(body, "description")).isEqualTo("is required");
        assertThat(body.at("/data/fieldErrors")).hasSize(3);
        verifyNoInteractions(projectService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t"})
    void create_blankNameAndDescription_rejected(String blank) throws Exception {
        Map<String, Object> m = validCreate();
        m.put("name", blank);
        m.put("description", blank);

        JsonNode body = expect400(projectMvc, create(m));

        assertThat(err(body, "name")).isEqualTo("is required");
        assertThat(err(body, "description")).isEqualTo("is required");
        verifyNoInteractions(projectService);
    }

    // ------------------------------------------------------------ create: lengths

    @ParameterizedTest
    @ValueSource(strings = {"name:255", "entityName:255", "entityEmail:255", "entityAddress:500", "entityTaxId:50",
            "entityTimezone:64", "currentWebsiteUrl:2048", "styleReferenceUrl:2048", "styleDescription:5000",
            "expectedUsers:500", "description:10000"})
    void create_textFieldBoundary_nAccepted_nPlusOneRejected(String spec) throws Exception {
        String field = spec.split(":")[0];
        int max = Integer.parseInt(spec.split(":")[1]);
        stubCreateOk();

        Map<String, Object> ok = validCreate();
        ok.put(field, field.equals("entityEmail") ? email(max) : "x".repeat(max));
        projectMvc.perform(create(ok)).andExpect(status().isCreated());

        Map<String, Object> bad = validCreate();
        bad.put(field, field.equals("entityEmail") ? email(max + 1) : "x".repeat(max + 1));
        JsonNode body = expect400(projectMvc, create(bad));
        assertThat(err(body, field)).isEqualTo("must be at most " + max + " characters");
        assertThat(body.at("/data/fieldErrors")).hasSize(1);
    }

    /** Builds a syntactically valid email of exactly n characters (local part 64, labels of 60). */
    private static String email(int n) {
        StringBuilder domain = new StringBuilder();
        int remaining = n - 65;
        while (remaining > 0) {
            int len = Math.min(60, remaining);
            if (remaining - len == 1) {
                len--;
            }
            if (domain.length() > 0) {
                domain.append('.');
                remaining--;
                len = Math.min(len, remaining);
            }
            domain.append("d".repeat(len));
            remaining -= len;
        }
        return "a".repeat(64) + "@" + domain;
    }

    @Test
    void create_invalidEmailAndPhone_rejected() throws Exception {
        Map<String, Object> m = validCreate();
        m.put("entityEmail", "not-an-email");
        m.put("entityPhone", "12ab");

        JsonNode body = expect400(projectMvc, create(m));

        assertThat(err(body, "entityEmail")).isEqualTo("must be a valid email address");
        assertThat(err(body, "entityPhone")).isEqualTo(
                "must be 8 to 20 digits, spaces, dots or hyphens, optionally starting with +");
    }

    @ParameterizedTest
    @ValueSource(strings = {"+84901234567", "0901 234 567", "090.123.4567", "090-123-4567", "12345678"})
    void create_validPhone_accepted(String phone) throws Exception {
        stubCreateOk();
        Map<String, Object> m = validCreate();
        m.put("entityPhone", phone);

        projectMvc.perform(create(m)).andExpect(status().isCreated());
    }

    // ------------------------------------------------------------ create: budget

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.00", "100.5", "9999999999.99"})
    void create_budgetInRange_accepted(String budget) throws Exception {
        stubCreateOk();
        mockBudget(budget);
    }

    private void mockBudget(String budget) throws Exception {
        String json = "{\"name\":\"Shop\",\"type\":\"WEBSITE\",\"description\":\"d\",\"budget\":" + budget + "}";
        projectMvc.perform(multipart("/api/projects").file(new MockMultipartFile("data", "",
                MediaType.APPLICATION_JSON_VALUE, json.getBytes()))).andExpect(status().isCreated());
    }

    private JsonNode createBudget400(String budget) throws Exception {
        String json = "{\"name\":\"Shop\",\"type\":\"WEBSITE\",\"description\":\"d\",\"budget\":" + budget + "}";
        return expect400(projectMvc, multipart("/api/projects").file(new MockMultipartFile("data", "",
                MediaType.APPLICATION_JSON_VALUE, json.getBytes())));
    }

    @Test
    void create_budgetNegative_rejected() throws Exception {
        assertThat(err(createBudget400("-0.01"), "budget")).isEqualTo("must be greater than or equal to 0");
        assertThat(err(createBudget400("-5"), "budget")).isEqualTo("must be greater than or equal to 0");
    }

    @Test
    void create_budgetThreeDecimals_rejected() throws Exception {
        assertThat(err(createBudget400("10.123"), "budget"))
                .isEqualTo("must have at most 10 integer digits and 2 decimals");
    }

    @Test
    void create_budgetAboveRange_rejected() throws Exception {
        assertThat(err(createBudget400("10000000000"), "budget")).isNotBlank();
        assertThat(err(createBudget400("9999999999.995"), "budget")).isNotBlank();
        verifyNoInteractions(projectService);
    }

    // ------------------------------------------------------------ create: features

    @Test
    void create_features50Accepted_51Rejected() throws Exception {
        stubCreateOk();
        Map<String, Object> ok = validCreate();
        ok.put("features", features(50));
        projectMvc.perform(create(ok)).andExpect(status().isCreated());

        Map<String, Object> bad = validCreate();
        bad.put("features", features(51));
        assertThat(err(expect400(projectMvc, create(bad)), "features")).isEqualTo("must contain at most 50 items");
    }

    @Test
    void create_blankFeature_rejectedAndReportedUnderFeatures() throws Exception {
        Map<String, Object> m = validCreate();
        m.put("features", List.of("Blog", " ", "Shop"));

        JsonNode body = expect400(projectMvc, create(m));

        assertThat(err(body, "features")).isEqualTo("items must not be blank");
        assertThat(body.at("/data/fieldErrors").has("features[1]")).isFalse();
    }

    @Test
    void create_featureLength255Accepted_256Rejected() throws Exception {
        stubCreateOk();
        Map<String, Object> ok = validCreate();
        ok.put("features", List.of("f".repeat(255)));
        projectMvc.perform(create(ok)).andExpect(status().isCreated());

        Map<String, Object> bad = validCreate();
        bad.put("features", List.of("f".repeat(256)));
        assertThat(err(expect400(projectMvc, create(bad)), "features"))
                .isEqualTo("items must be at most 255 characters");
    }

    private static List<String> features(int n) {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            l.add("feature " + i);
        }
        return l;
    }

    // ------------------------------------------------------------ admin PATCH

    @Test
    void patch_blankOptionalFields_clearWithoutValidationError() throws Exception {
        stubUpdateOk();
        Map<String, Object> m = new LinkedHashMap<>();
        for (String f : List.of("entityName", "entityPhone", "entityEmail", "entityAddress", "entityTaxId",
                "entityTimezone", "description", "currentWebsiteUrl", "styleDescription", "styleReferenceUrl",
                "expectedUsers")) {
            m.put(f, "");
        }
        m.put("entityType", "");
        m.put("timeline", "");
        m.put("budget", "");
        m.put("dueDate", "");

        adminMvc.perform(adminPatch(m)).andExpect(status().isOk());

        ArgumentCaptor<UpdateProjectRequest> cap = ArgumentCaptor.forClass(UpdateProjectRequest.class);
        verify(projectService).updateProject(eq(ID), cap.capture());
        UpdateProjectRequest r = cap.getValue();
        assertThat(r.getEntityPhone()).isEmpty();
        assertThat(r.getEntityEmail()).isEmpty();
        assertThat(r.getDescription()).isEmpty();
        assertThat(r.isBudgetCleared()).isTrue();
        assertThat(r.isEntityTypeCleared()).isTrue();
        assertThat(r.isTimelineCleared()).isTrue();
        assertThat(r.isDueDateCleared()).isTrue();
    }

    @Test
    void patch_whitespaceOnlyPhoneAndFeatures_blankAccepted() throws Exception {
        stubUpdateOk();
        Map<String, Object> m = new HashMap<>();
        m.put("entityPhone", "   ");
        m.put("features", List.of("a", " "));

        adminMvc.perform(adminPatch(m)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"   ", " ", "\t", " \n "})
    void patch_whitespaceOnlyEmail_acceptedAndBoundAsClear(String blank) throws Exception {
        stubUpdateOk();
        Map<String, Object> m = new HashMap<>();
        m.put("entityEmail", blank);

        adminMvc.perform(adminPatch(m)).andExpect(status().isOk());

        ArgumentCaptor<UpdateProjectRequest> cap = ArgumentCaptor.forClass(UpdateProjectRequest.class);
        verify(projectService).updateProject(eq(ID), cap.capture());
        assertThat(cap.getValue().getEntityEmail()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-an-email", " a@b.com x", "a@"})
    void patch_invalidEmail_stillRejected(String email) throws Exception {
        JsonNode body = expect400(adminMvc, adminPatch(Map.of("entityEmail", email)));

        assertThat(err(body, "entityEmail")).isEqualTo("must be a valid email address");
        verifyNoInteractions(projectService);
    }

    @Test
    void patch_validEmail_boundUnchanged() throws Exception {
        stubUpdateOk();

        adminMvc.perform(adminPatch(Map.of("entityEmail", "ops@example.com"))).andExpect(status().isOk());

        ArgumentCaptor<UpdateProjectRequest> cap = ArgumentCaptor.forClass(UpdateProjectRequest.class);
        verify(projectService).updateProject(eq(ID), cap.capture());
        assertThat(cap.getValue().getEntityEmail()).isEqualTo("ops@example.com");
    }

    @Test
    void patch_emailAbsentOrNull_keepsValue() throws Exception {
        stubUpdateOk();
        Map<String, Object> m = new HashMap<>();
        m.put("entityEmail", null);

        adminMvc.perform(adminPatch(m)).andExpect(status().isOk());

        ArgumentCaptor<UpdateProjectRequest> cap = ArgumentCaptor.forClass(UpdateProjectRequest.class);
        verify(projectService).updateProject(eq(ID), cap.capture());
        assertThat(cap.getValue().getEntityEmail()).isNull();
    }

    @Test
    void patch_emptyEmailAndPhone_clear() throws Exception {
        stubUpdateOk();
        Map<String, Object> m = new HashMap<>();
        m.put("entityEmail", "");
        m.put("entityPhone", "");

        adminMvc.perform(adminPatch(m)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"name:255", "entityName:255", "entityAddress:500", "entityTaxId:50",
            "entityTimezone:64", "currentWebsiteUrl:2048", "styleReferenceUrl:2048", "styleDescription:5000",
            "expectedUsers:500", "description:10000"})
    void patch_textBoundary_nAccepted_nPlusOneRejected(String spec) throws Exception {
        String field = spec.split(":")[0];
        int max = Integer.parseInt(spec.split(":")[1]);
        stubUpdateOk();
        adminMvc.perform(adminPatch(Map.of(field, "x".repeat(max)))).andExpect(status().isOk());

        JsonNode body = expect400(adminMvc, adminPatch(Map.of(field, "x".repeat(max + 1))));
        assertThat(err(body, field)).isEqualTo("must be at most " + max + " characters");
    }

    @Test
    void patch_invalidPhoneAndOverLengthEmail_rejected() throws Exception {
        Map<String, Object> m = new HashMap<>();
        m.put("entityPhone", "abc");
        m.put("entityEmail", email(256));

        JsonNode body = expect400(adminMvc, adminPatch(m));

        assertThat(err(body, "entityPhone")).contains("8 to 20 digits");
        assertThat(err(body, "entityEmail")).isNotBlank();
    }

    @Test
    void patch_budgetRules_rejectNegativeThreeDecimalsAndAboveRange() throws Exception {
        for (String b : List.of("-1", "1.234", "10000000000")) {
            MockHttpServletRequestBuilder req = patch("/api/admin/projects/{id}", ID)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"budget\":" + b + "}");
            assertThat(err(expect400(adminMvc, req), "budget")).isNotBlank();
        }
        verifyNoInteractions(projectService);
    }

    @Test
    void patch_features50Accepted_51AndOverLongItemRejected_blankItemAllowed() throws Exception {
        stubUpdateOk();
        adminMvc.perform(adminPatch(Map.of("features", features(50)))).andExpect(status().isOk());

        assertThat(err(expect400(adminMvc, adminPatch(Map.of("features", features(51)))), "features"))
                .isEqualTo("must contain at most 50 items");
        assertThat(err(expect400(adminMvc, adminPatch(Map.of("features", List.of("f".repeat(256))))), "features"))
                .isEqualTo("items must be at most 255 characters");
    }

    @Test
    void patch_linksOverLength_reportedUnderLinksKey() throws Exception {
        Map<String, Object> links = Map.of("designLink", "h".repeat(2049));

        JsonNode body = expect400(adminMvc, adminPatch(Map.of("links", links)));

        assertThat(err(body, "links.designLink")).isEqualTo("must be at most 2048 characters");
    }

    @Test
    void patch_emptyBody_accepted() throws Exception {
        stubUpdateOk();
        adminMvc.perform(adminPatch(new HashMap<>())).andExpect(status().isOk());
    }

    // ------------------------------------------------------------ blank name (TC-US10-018)

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", "\t", " \n "})
    void patch_blankName_rejected(String blank) throws Exception {
        JsonNode body = expect400(adminMvc, adminPatch(Map.of("name", blank)));

        assertThat(err(body, "name")).isEqualTo("must not be blank");
        assertThat(body.at("/data/fieldErrors")).hasSize(1);
        verifyNoInteractions(projectService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"A", "  Shop  "})
    void patch_nonBlankName_accepted(String name) throws Exception {
        stubUpdateOk();

        adminMvc.perform(adminPatch(Map.of("name", name))).andExpect(status().isOk());
    }

    @Test
    void patch_nullName_keepsValue() throws Exception {
        stubUpdateOk();
        Map<String, Object> m = new HashMap<>();
        m.put("name", null);

        adminMvc.perform(adminPatch(m)).andExpect(status().isOk());
    }

    // ------------------------------------------------------------ email needs a dot in the domain (TC-US9-006)

    @ParameterizedTest
    @ValueSource(strings = {"a@b", "user@localhost"})
    void createAndPatch_emailWithoutDomainDot_rejected(String email) throws Exception {
        Map<String, Object> m = validCreate();
        m.put("entityEmail", email);

        JsonNode created = expect400(projectMvc, create(m));
        JsonNode patched = expect400(adminMvc, adminPatch(Map.of("entityEmail", email)));

        assertThat(err(created, "entityEmail")).isEqualTo("must be a valid email address");
        assertThat(err(patched, "entityEmail")).isEqualTo("must be a valid email address");
        verifyNoInteractions(projectService);
    }

    @Test
    void createAndPatch_shortestEmailWithDomainDot_accepted() throws Exception {
        stubCreateOk();
        stubUpdateOk();
        Map<String, Object> m = validCreate();
        m.put("entityEmail", "a@b.co");

        projectMvc.perform(create(m)).andExpect(status().isCreated());
        adminMvc.perform(adminPatch(Map.of("entityEmail", "a@b.co"))).andExpect(status().isOk());
    }

    @Test
    void create_emptyEmail_stillAccepted() throws Exception {
        stubCreateOk();
        Map<String, Object> m = validCreate();
        m.put("entityEmail", "");

        projectMvc.perform(create(m)).andExpect(status().isCreated());
    }

    // ------------------------------------------------------------ links PATCH

    @ParameterizedTest
    @ValueSource(strings = {"designLink", "documentsLink", "repoLink", "meetingLink", "boardLink"})
    void links_2048Accepted_2049Rejected(String field) throws Exception {
        when(projectService.updateProjectLinks(any(), any())).thenReturn(new ProjectDetailResponse());
        patchLinks(Map.of(field, "h".repeat(2048)), true);

        JsonNode body = expect400(projectMvc, linksReq(Map.of(field, "h".repeat(2049))));
        assertThat(err(body, field)).isEqualTo("must be at most 2048 characters");
    }

    @Test
    void links_blankValuesAccepted() throws Exception {
        when(projectService.updateProjectLinks(any(), any())).thenReturn(new ProjectDetailResponse());
        patchLinks(Map.of("designLink", "", "repoLink", "  "), true);
        verify(projectService).updateProjectLinks(eq(ID), any(ProjectLinks.class));
    }

    private MockHttpServletRequestBuilder linksReq(Map<String, Object> body) throws Exception {
        return patch("/api/projects/{id}/links", ID).contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsBytes(body));
    }

    private void patchLinks(Map<String, Object> body, boolean ok) throws Exception {
        projectMvc.perform(linksReq(body)).andExpect(status().isOk());
    }

    // ------------------------------------------------------------ price confirmation

    @Test
    void priceConfirmation_nullOrMissingStatus_returnsValidationErrorOnStatus() throws Exception {
        for (String json : List.of("{}", "{\"status\":null}")) {
            JsonNode body = expect400(projectMvc, post("/api/projects/{id}/price-confirmation", ID)
                    .contentType(MediaType.APPLICATION_JSON).content(json));
            assertThat(err(body, "status")).isEqualTo("is required");
        }
        verifyNoInteractions(projectService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONFIRMED", "RE_ESTIMATE"})
    void priceConfirmation_validStatus_reachesService(String status) throws Exception {
        when(projectService.submitPriceDecision(any(), any())).thenReturn(new ProjectDetailResponse());

        projectMvc.perform(post("/api/projects/{id}/price-confirmation", ID)
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + status + "\"}"))
                .andExpect(status().isOk());

        ArgumentCaptor<PriceConfirmationRequest> cap = ArgumentCaptor.forClass(PriceConfirmationRequest.class);
        verify(projectService).submitPriceDecision(eq(ID), cap.capture());
        assertThat(cap.getValue().getStatus()).isEqualTo(PriceDecision.valueOf(status));
    }

    @ParameterizedTest
    @ValueSource(strings = {"MAYBE", "", "confirmed", " CONFIRMED"})
    void priceConfirmation_unknownStatus_reachesServiceAsNull_answeredInvalidStatus(String status)
            throws Exception {
        when(projectService.submitPriceDecision(any(), argThat(r -> r.getStatus() == null)))
                .thenThrow(new AppException(ErrorCode.INVALID_PRICE_CONFIRMATION_STATUS));

        projectMvc.perform(post("/api/projects/{id}/price-confirmation", ID)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + status + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PRICE_CONFIRMATION_STATUS"));

        verify(projectService).submitPriceDecision(eq(ID), any());
    }

    @Test
    void priceConfirmationRequest_programmaticSetter_roundTrips() {
        PriceConfirmationRequest r = new PriceConfirmationRequest();
        r.setStatus(PriceDecision.RE_ESTIMATE);
        assertThat(r.getStatus()).isEqualTo(PriceDecision.RE_ESTIMATE);
        r.setStatus(null);
        assertThat(r.getStatus()).isNull();
        r.setRawStatus("MAYBE");
        assertThat(r.getStatus()).isNull();
    }

    // ------------------------------------------------------------ assign lead

    @Test
    void assignLead_nullOrMissingLeadId_rejected() throws Exception {
        for (String json : List.of("{}", "{\"leadId\":null}")) {
            JsonNode body = expect400(adminMvc, post("/api/admin/projects/{id}/lead", ID)
                    .contentType(MediaType.APPLICATION_JSON).content(json));
            assertThat(err(body, "leadId")).isEqualTo("is required");
        }
        verifyNoInteractions(projectService);
    }

    @Test
    void assignLead_validLeadId_reachesService() throws Exception {
        UUID lead = UUID.randomUUID();
        when(projectService.assignLead(any(), any())).thenReturn(new ProjectSummaryResponse());

        adminMvc.perform(post("/api/admin/projects/{id}/lead", ID).contentType(MediaType.APPLICATION_JSON)
                .content("{\"leadId\":\"" + lead + "\"}")).andExpect(status().isOk());

        ArgumentCaptor<AssignLeadRequest> cap = ArgumentCaptor.forClass(AssignLeadRequest.class);
        verify(projectService).assignLead(eq(ID), cap.capture());
        assertThat(cap.getValue().getLeadId()).isEqualTo(lead);
    }

    // ------------------------------------------------------------ set price: unchanged

    @Test
    void setPriceRequest_hasNoConstraintAnnotations() {
        for (Field f : SetPriceRequest.class.getDeclaredFields()) {
            assertThat(f.getAnnotations()).as(f.getName()).allSatisfy(a ->
                    assertThat(a.annotationType().getName()).doesNotStartWith("jakarta.validation"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"PRICE_NOT_POSITIVE", "PRICE_OUT_OF_RANGE", "INVALID_DEVELOPMENT_DAYS"})
    void setPrice_serviceCodesStillMappedTo400(String code) throws Exception {
        when(projectService.setPrice(any(), any())).thenThrow(new AppException(ErrorCode.valueOf(code)));

        adminMvc.perform(patch("/api/admin/projects/{id}/price", ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"price\":-1,\"developmentDays\":5}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void setPrice_nullPriceBody_isNotRejectedByBeanValidation() throws Exception {
        when(projectService.setPrice(any(), any())).thenReturn(new ProjectSummaryResponse());

        adminMvc.perform(patch("/api/admin/projects/{id}/price", ID).contentType(MediaType.APPLICATION_JSON)
                .content("{\"price\":null,\"developmentDays\":null}")).andExpect(status().isOk());

        ArgumentCaptor<SetPriceRequest> cap = ArgumentCaptor.forClass(SetPriceRequest.class);
        verify(projectService).setPrice(eq(ID), cap.capture());
        assertThat(cap.getValue().getPrice()).isNull();
    }

    // ------------------------------------------------------------ non-UUID id

    @Test
    void nonUuidPathId_returns400InvalidRequestParameter() throws Exception {
        projectMvc.perform(patch("/api/projects/{id}/links", "not-a-uuid").contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST_PARAMETER"));
        projectMvc.perform(post("/api/projects/{id}/price-confirmation", "123").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST_PARAMETER"));
        adminMvc.perform(patch("/api/admin/projects/{id}", "abc").contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST_PARAMETER"));
        adminMvc.perform(post("/api/admin/projects/{id}/lead", "abc").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"leadId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST_PARAMETER"));
        verifyNoInteractions(projectService);
    }
}
