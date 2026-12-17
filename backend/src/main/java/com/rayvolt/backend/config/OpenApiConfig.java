package com.rayvolt.backend.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Configuration
public class OpenApiConfig {
    static final String PROBLEM_JSON = "application/problem+json";
    private static final String PROBLEM_SCHEMA = "ProblemDetail";

    @Bean
    public OpenAPI rayVoltOpenApi() {
        return new OpenAPI()
                .info(new Info().title("RayVolt API").version("v1").description("REST API of the RayVolt e-scooter "
                        + "service. Log in with POST /api/auth/login and send the token as \"Authorization: Bearer "
                        + "TOKEN\" (or use Authorize). Errors use RFC 9457 problem details (application/problem+json)."))
                .servers(List.of(new Server().url("/")))
                .tags(List.of(
                        tag("auth", "Log in and read the logged-in account"),
                        tag("users", "Accounts and roles, for admins"),
                        tag("hubs", "Hubs where scooters are parked"),
                        tag("scooters", "Fleet, live scooter state and the scooters a rider can take"),
                        tag("bookings", "Ten-minute scooter bookings of riders"),
                        tag("trips", "Trip start, end, terms and outcome of riders"),
                        tag("tickets", "Maintenance tickets of operators and technicians"),
                        tag("rules", "Trip rules and rider category rules, for client managers"),
                        tag("metrics", "Tech metrics against the SLOs, for admins"),
                        tag("kpis", "Business KPIs, for client managers"),
                        tag("wallet", "Company card and sandbox balance of workers"),
                        tag("billing", "Monthly revenue and the client price per km"),
                        tag("health", "Liveness check")))
                .components(new Components()
                        .addSecuritySchemes("bearer",
                                new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));
    }

    /**
     * Error responses are documented on each endpoint with a code and a description only; this gives them all the
     * problem detail body that ApiExceptionHandler and SecurityConfig return, with an example built from the
     * description. The description is the detail the API really returns; when one code has several causes, each
     * goes on its own line and becomes its own example. A 204 has no body, and a request body without its own
     * description takes the one of its schema.
     */
    @Bean
    public OpenApiCustomizer problemResponses() {
        return openApi -> {
            // Added here, not in rayVoltOpenApi: springdoc drops schemas that nothing references before customizers run.
            openApi.getComponents().addSchemas(PROBLEM_SCHEMA, problemSchema());
            openApi.getPaths().forEach((path, item) -> item.readOperations().forEach(operation -> {
            operation.getResponses().forEach((code, response) -> {
                if ("204".equals(code)) response.setContent(null);
                if (code.startsWith("2")) return;
                MediaType media = new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + PROBLEM_SCHEMA));
                List<String> cases = cases(response.getDescription());
                if (cases.size() == 1) media.example(problemExample(Integer.parseInt(code), cases.getFirst(), path));
                else for (String detail : cases) {
                    media.addExamples(detail, new Example().summary(detail)
                            .value(problemExample(Integer.parseInt(code), detail, path)));
                }
                response.setContent(new Content().addMediaType(PROBLEM_JSON, media));
            });
            RequestBody body = operation.getRequestBody();
            if (body != null && body.getDescription() == null) body.setDescription(schemaDescription(openApi, body));
            }));
        };
    }

    /** The details of one error response: one per line of its description. */
    static List<String> cases(String description) {
        return description == null ? List.of("") : description.lines().map(String::strip).filter(line -> !line.isEmpty())
                .toList();
    }

    private static Tag tag(String name, String description) {
        return new Tag().name(name).description(description);
    }

    private static Schema<?> problemSchema() {
        return new ObjectSchema().description("RFC 9457 problem detail")
                .addProperty("type", new StringSchema().description("Problem type, about:blank for plain HTTP errors"))
                .addProperty("title", new StringSchema().description("HTTP reason phrase"))
                .addProperty("status", new IntegerSchema().description("HTTP status code"))
                .addProperty("detail", new StringSchema().description("What went wrong, safe to show to the user"))
                .addProperty("instance", new StringSchema().description("Path of the request"));
    }

    private static Map<String, Object> problemExample(int status, String detail, String path) {
        Map<String, Object> example = new LinkedHashMap<>();
        example.put("type", "about:blank");
        example.put("title", HttpStatus.valueOf(status).getReasonPhrase());
        example.put("status", status);
        example.put("detail", detail);
        example.put("instance", path.replace("{category}", "WORKER").replaceAll("\\{[^}]+}", "12"));
        return example;
    }

    private static String schemaDescription(OpenAPI openApi, RequestBody body) {
        return body.getContent().values().stream().map(MediaType::getSchema)
                .map(schema -> schema.get$ref() == null ? schema
                        : openApi.getComponents().getSchemas().get(schema.get$ref().substring(schema.get$ref().lastIndexOf('/') + 1)))
                .map(Schema::getDescription).filter(description -> description != null).findFirst().orElse(null);
    }
}
