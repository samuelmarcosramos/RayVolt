package com.rayvolt.backend.config;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import com.rayvolt.backend.service.AuthService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** PT-1066: every /api endpoint is fully described in the Swagger docs at /api/docs. */
@SpringBootTest
@AutoConfigureMockMvc
@Tag("PT-1066")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ApiDocsCoverageTest {
    private static final Set<String> AREAS = Set.of("auth", "users", "hubs", "scooters", "bookings", "trips",
            "tickets", "rules", "metrics", "billing", "kpis", "wallet", "health");
    /** Open to everyone in SecurityConfig.accessRules. */
    private static final Set<String> PUBLIC = Set.of("POST /api/auth/login", "GET /api/health");
    /** Any logged-in account may call these, so they never answer 403. */
    private static final Set<String> ANY_ROLE = Set.of("GET /api/auth/me", "GET /api/hubs", "GET /api/hubs/{id}");
    private static final String PROBLEM = "application/problem+json";

    @Autowired
    private MockMvc mockMvc;

    private Map<String, Object> doc;

    @BeforeAll
    @SuppressWarnings("unchecked")
    void readDoc() throws Exception {
        String body = mockMvc.perform(get("/api/docs/openapi")).andReturn().getResponse().getContentAsString();
        doc = new ObjectMapper().readValue(body, Map.class);
    }

    @Test
    void theSwaggerPageOpensWithoutLogin() throws Exception {
        mockMvc.perform(get("/api/docs"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/api/swagger-ui/index.html"));
        mockMvc.perform(get("/api/swagger-ui/index.html")).andExpect(status().isOk());
        mockMvc.perform(get("/api/docs/openapi/swagger-config")).andExpect(status().isOk());
    }

    @Test
    void everySchemaReferenceResolves() throws Exception {
        String body = new ObjectMapper().writeValueAsString(doc);
        Set<String> schemas = map(map(doc.get("components")).get("schemas")).keySet();
        List<String> missing = java.util.regex.Pattern.compile("#/components/schemas/([A-Za-z0-9_.]+)").matcher(body)
                .results().map(match -> match.group(1)).distinct().filter(name -> !schemas.contains(name)).toList();
        assertThat(missing).isEmpty();
    }

    @Test
    void everyEndpointHasASummaryADescriptionAndOneAreaTag() {
        List<String> found = gaps((name, op) -> {
            if (blank(op.get("summary"))) gaps.add(name + ": no summary");
            if (blank(op.get("description"))) gaps.add(name + ": no description");
            List<?> tags = (List<?>) op.getOrDefault("tags", List.of());
            if (tags.size() != 1 || !AREAS.contains(tags.getFirst())) gaps.add(name + ": tags " + tags);
        });
        assertThat(found).isEmpty();
    }

    @Test
    void everyParameterAndRequestBodyIsDescribedWithAnExample() {
        List<String> found = gaps((name, op) -> {
            for (Map<String, Object> parameter : list(op.get("parameters"))) {
                if (blank(parameter.get("description"))) gaps.add(name + ": parameter " + parameter.get("name"));
                if (!parameter.containsKey("example") && !map(parameter.get("schema")).containsKey("example")
                        && map(parameter.get("examples")).isEmpty()) {
                    gaps.add(name + ": parameter " + parameter.get("name") + " has no example");
                }
            }
            Map<String, Object> body = map(op.get("requestBody"));
            if (body.isEmpty()) return;
            if (blank(body.get("description"))) gaps.add(name + ": request body has no description");
            map(body.get("content")).forEach((type, media) -> checkExample(name + " request " + type, map(media)));
        });
        assertThat(found).isEmpty();
    }

    @Test
    void everySuccessResponseHasAnExample() {
        List<String> found = gaps((name, op) -> {
            Map<String, Object> responses = map(op.get("responses"));
            if (responses.keySet().stream().noneMatch(code -> code.startsWith("2"))) gaps.add(name + ": no 2xx");
            responses.forEach((code, response) -> {
                if (!code.startsWith("2")) return;
                if (blank(map(response).get("description"))) gaps.add(name + " " + code + ": no description");
                if ("204".equals(code) && response instanceof Map<?, ?> noBody && noBody.containsKey("content")) {
                    gaps.add(name + " 204: has a body");
                }
                map(map(response).get("content")).forEach((type, media) ->
                        checkExample(name + " " + code + " " + type, map(media)));
            });
        });
        assertThat(found).isEmpty();
    }

    /** The 401 and 403 examples are the details SecurityConfig really returns, not a sentence written for the docs. */
    @Test
    void theLoginAndRoleErrorsShowTheRealMessages() {
        List<String> found = gaps((name, op) -> {
            Map<String, Object> responses = map(op.get("responses"));
            if (!PUBLIC.contains(name) && !details(responses.get("401")).contains(AuthService.LOGIN_REQUIRED)) {
                gaps.add(name + " 401: " + details(responses.get("401")));
            }
            boolean roleChecked = !PUBLIC.contains(name) && !ANY_ROLE.contains(name);
            if (roleChecked && !details(responses.get("403")).contains(SecurityConfig.ACCESS_DENIED)) {
                gaps.add(name + " 403: " + details(responses.get("403")));
            }
        });
        assertThat(found).isEmpty();
    }

    @Test
    void everyEndpointListsItsErrorCodesAsProblemDetails() {
        List<String> found = gaps((name, op) -> {
            Map<String, Object> responses = map(op.get("responses"));
            boolean secured = !PUBLIC.contains(name);
            require(name, responses, "401", secured);
            require(name, responses, "403", secured && !ANY_ROLE.contains(name));
            require(name, responses, "404", name.contains("{"));
            require(name, responses, "400", op.containsKey("requestBody"));
            if (secured && list(op.get("security")).isEmpty()) gaps.add(name + ": no bearer security");
            responses.forEach((code, response) -> {
                if (code.startsWith("2")) return;
                Map<String, Object> content = map(map(response).get("content"));
                if (blank(map(response).get("description"))) gaps.add(name + " " + code + ": no description");
                if (!content.keySet().equals(Set.of(PROBLEM))) gaps.add(name + " " + code + ": " + content.keySet());
                else checkExample(name + " " + code, map(content.get(PROBLEM)));
            });
        });
        assertThat(found).isEmpty();
    }

    // ---- helpers ----

    private List<String> gaps;

    private List<String> gaps(BiConsumer<String, Map<String, Object>> check) {
        gaps = new ArrayList<>();
        map(doc.get("paths")).forEach((path, operations) -> {
            if (!path.startsWith("/api/") || path.startsWith("/api/docs")) return;
            map(operations).forEach((method, op) -> check.accept(method.toUpperCase() + " " + path, map(op)));
        });
        return gaps;
    }

    private void require(String name, Map<String, Object> responses, String code, boolean applies) {
        if (applies && !responses.containsKey(code)) gaps.add(name + ": no " + code);
    }

    /** The example sits on the media type or on the referenced schema, and only uses that schema's properties. */
    private void checkExample(String where, Map<String, Object> media) {
        Map<String, Object> schema = resolve(map(media.get("schema")));
        Object example = media.containsKey("example") ? media.get("example") : schema.get("example");
        if (example == null && !map(media.get("examples")).isEmpty()) {
            example = map(map(media.get("examples")).values().iterator().next()).get("value");
        }
        if (example == null && "array".equals(schema.get("type"))) {
            Object item = resolve(map(schema.get("items"))).get("example");
            example = item == null ? null : List.of(item);
        }
        if (example == null) {
            gaps.add(where + ": no example");
            return;
        }
        if (example instanceof String && !where.contains("text/event-stream")) {
            gaps.add(where + ": example is not JSON");
            return;
        }
        Map<String, Object> objectSchema = "array".equals(schema.get("type")) ? resolve(map(schema.get("items"))) : schema;
        Object sample = example instanceof List<?> items && !items.isEmpty() ? items.getFirst() : example;
        Set<String> properties = map(objectSchema.get("properties")).keySet();
        if (sample instanceof Map<?, ?> fields && !properties.isEmpty()) {
            for (Object field : fields.keySet()) {
                if (!properties.contains(field)) gaps.add(where + ": example field " + field + " is not in the schema");
            }
        }
    }

    /** The detail of every example of an error response. */
    private static List<String> details(Object response) {
        Map<String, Object> media = map(map(map(response).get("content")).get(PROBLEM));
        List<Object> examples = new ArrayList<>();
        if (media.containsKey("example")) examples.add(media.get("example"));
        map(media.get("examples")).values().forEach(example -> examples.add(map(example).get("value")));
        return examples.stream().map(example -> String.valueOf(map(example).get("detail"))).toList();
    }

    private Map<String, Object> resolve(Map<String, Object> schema) {
        Object ref = schema.get("$ref");
        if (ref == null) return schema;
        String name = ref.toString().substring(ref.toString().lastIndexOf('/') + 1);
        return map(map(map(doc.get("components")).get("schemas")).get(name));
    }

    private static boolean blank(Object value) {
        return value == null || value.toString().isBlank();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Object value) {
        return value instanceof List<?> list ? (List<Map<String, Object>>) list : List.of();
    }
}
