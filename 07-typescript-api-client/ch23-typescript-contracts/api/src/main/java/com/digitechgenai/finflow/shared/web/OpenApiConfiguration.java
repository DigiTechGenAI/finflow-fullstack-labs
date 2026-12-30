package com.digitechgenai.finflow.shared.web;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.JsonSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;

/**
 * Chapter 23. The OpenAPI document that the TypeScript client is generated from (contract/openapi.json).
 *
 * <p>springdoc builds most of it from the controllers and records. What it cannot see is completed here, in one
 * place, so that a reviewer can read every hand-written part of the contract together:
 * <ul>
 *   <li>the Problem Details body (RFC 9457) that every error response of this API carries;</li>
 *   <li>which errors each operation can return, from ApiExceptionHandler and the security handlers;</li>
 *   <li>the media type: springdoc writes {@code *}{@code /*} for responses whose type it cannot infer;</li>
 *   <li>the {@code Retry-After} header on 503;</li>
 *   <li>which response fields are always present and which may be null. Java records say neither, so springdoc
 *       marks every field optional, and a generated client would have to check every field for undefined.
 *       The responses recorded from the API (Chapter 4's fixtures) show every field present, and only
 *       nextCursor (last page) and reference (none given) sent as null.</li>
 * </ul>
 * Facts that belong to one operation (TransferController's 201 and its headers) are annotations on that method.
 * OpenApiDocumentIntegrationTest fails if the document served differs from the committed copy.
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfiguration {

    static final String PROBLEM_JSON = "application/problem+json";
    static final String PROBLEM_REF = "#/components/schemas/ProblemDetails";

    /** Errors any authenticated operation can return (security handlers, the catch-all handler). */
    private static final Map<String, String> COMMON_ERRORS = Map.of(
            "401", "No valid access token (authentication-required).",
            "403", "The caller may not do this (access-denied, or a missing customer profile or teller scope).",
            "500", "Unexpected error (internal-error). The traceId identifies it in the server's logs.");

    /** Errors particular to an operation, by operationId: status -> when. */
    private static final Map<String, Map<String, String>> OPERATION_ERRORS = Map.of(
            "createTransfer", ordered(
                    "400", "The request is invalid: validation-error (with errors[]), invalid-amount, invalid-idempotency-key.",
                    "404", "An account does not exist or is not the caller's (account-not-found).",
                    "409", "concurrent-update: the accounts are busy. Retry with the same Idempotency-Key.",
                    "422", "A business rule said no: insufficient-funds, transfer-limit-exceeded, currency-mismatch, "
                            + "currency-not-supported, same-account-transfer, account-not-active, account-closed, "
                            + "destination-account-invalid, transfer-declined, idempotency-key-reused.",
                    "503", "risk-check-unavailable: nothing was moved. Retry after Retry-After seconds, same key."),
            "getTransfer", ordered("404", "No such transfer for this caller (transfer-not-found)."),
            "getAccount", ordered("404", "No such account for this caller (account-not-found)."),
            "listTransactions", ordered(
                    "400", "invalid-cursor: use nextCursor from the previous page.",
                    "404", "No such account for this caller (account-not-found)."));

    /**
     * Response schemas the browser client reads: every property is always sent; these may be null. The teller
     * and admin schemas are left as springdoc writes them until a client needs them.
     */
    private static final Map<String, Set<String>> ALWAYS_PRESENT = Map.of(
            "AccountResponse", Set.of(),
            "StatementEntry", Set.of(),
            "TransactionPageResponse", Set.of("nextCursor"),
            "TransferResponse", Set.of("reference"),
            "TransferPolicyResponse", Set.of(),
            "CurrencyLimit", Set.of());

    @Bean
    OpenAPI finflowOpenApi() {
        return new OpenAPI().info(new Info()
                .title("FinFlow API")
                .version("v1")
                .description("FinFlow is an educational simulation, not banking software. Amounts are decimal "
                        + "strings, never JSON numbers. Every error is Problem Details (RFC 9457) with a traceId."));
    }

    @Bean
    OpenApiCustomizer finflowContract() {
        return openApi -> {
            openApi.getComponents().addSchemas("FieldError", object(Map.of(
                    "field", string(null), "message", string(null)), List.of("field", "message")));
            openApi.getComponents().addSchemas("ProblemDetails", object(ordered(
                    "type", string("uri").description("https://finflow.example/problems/{code}. The code after the "
                            + "last slash is stable; clients switch on it."),
                    "title", string(null),
                    "status", new JsonSchema().types(Set.of("integer")).format("int32"),
                    "detail", string(null).description("For developers. May contain internal IDs: never show it to users."),
                    "instance", string(null),
                    "traceId", string(null).pattern("^[0-9a-f]{32}$"),
                    "errors", new JsonSchema().types(Set.of("array")).items(new JsonSchema().$ref("#/components/schemas/FieldError"))),
                    List.of("type", "title", "status", "traceId")));

            ALWAYS_PRESENT.forEach((name, nullable) -> {
                Schema<?> schema = openApi.getComponents().getSchemas().get(name);
                if (schema == null) {
                    throw new IllegalStateException("No schema " + name + ": was a record renamed?");
                }
                schema.setRequired(schema.getProperties().keySet().stream().sorted().toList());
                nullable.forEach(property -> schema.getProperties().get(property).addType("null"));
            });

            openApi.getPaths().values().forEach(path -> path.readOperations().forEach(operation -> {
                jsonInsteadOfAnything(operation.getResponses());
                Map<String, String> errors = new LinkedHashMap<>(COMMON_ERRORS);
                errors.putAll(OPERATION_ERRORS.getOrDefault(operation.getOperationId(), Map.of()));
                errors.forEach((status, when) -> operation.getResponses().addApiResponse(status, problem(status, when)));
            }));
        };
    }

    /** springdoc writes "*" + "/*" when a method returns a type without saying the media type; FinFlow answers JSON. */
    private static void jsonInsteadOfAnything(ApiResponses responses) {
        responses.values().forEach(response -> {
            Content content = response.getContent();
            if (content != null && content.containsKey("*/*")) {
                MediaType anything = content.remove("*/*");
                content.addMediaType("application/json", anything);
            }
        });
    }

    private static ApiResponse problem(String status, String when) {
        ApiResponse response = new ApiResponse().description(when)
                .content(new Content().addMediaType(PROBLEM_JSON, new MediaType().schema(new JsonSchema().$ref(PROBLEM_REF))));
        if ("503".equals(status)) {
            response.addHeaderObject("Retry-After", new Header()
                    .description("Seconds to wait before retrying with the same Idempotency-Key.")
                    .schema(new JsonSchema().types(Set.of("integer"))));
        }
        return response;
    }

    private static Schema<?> string(String format) {
        Schema<?> schema = new JsonSchema().types(Set.of("string"));
        return format == null ? schema : schema.format(format);
    }

    private static Schema<?> object(Map<String, Schema<?>> properties, List<String> required) {
        Schema<?> schema = new JsonSchema().types(Set.of("object")).required(required);
        properties.forEach(schema::addProperty);
        return schema;
    }

    @SuppressWarnings("unchecked")
    private static <V> Map<String, V> ordered(Object... pairs) {
        Map<String, V> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], (V) pairs[i + 1]);
        }
        return map;
    }
}
