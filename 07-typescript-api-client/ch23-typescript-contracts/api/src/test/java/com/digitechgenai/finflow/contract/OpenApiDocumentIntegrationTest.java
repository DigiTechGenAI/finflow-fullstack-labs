package com.digitechgenai.finflow.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.digitechgenai.finflow.PostgresTestcontainersConfig;
import com.digitechgenai.finflow.account.domain.AccountStatus;
import com.digitechgenai.finflow.ledger.domain.EntryDirection;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Chapter 23. The OpenAPI document is a contract with the TypeScript client, so it is checked like code:
 * the document this build serves must equal the committed copy, ../contract/openapi.json, byte for byte.
 * A change to a controller or a record that changes the contract fails here until the copy is updated on
 * purpose, and the diff shows the change in review:
 *
 *   ./mvnw verify -Dit.test=OpenApiDocumentIntegrationTest -Dfinflow.contract.update=true
 */
@SpringBootTest(properties = "springdoc.api-docs.enabled=true")
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfig.class)
@ActiveProfiles("test")
class OpenApiDocumentIntegrationTest {

    static final Path COMMITTED = Path.of("..", "contract", "openapi.json");

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JsonMapper json;

    static String served;

    @BeforeAll
    static void clear() {
        served = null;
    }

    private String served() throws Exception {
        if (served == null) {
            var response = mvc.get().uri("/v3/api-docs").exchange().getResponse();
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentType()).startsWith("application/json");
            served = response.getContentAsString(StandardCharsets.UTF_8).replace("\r\n", "\n") + "\n";
        }
        return served;
    }

    @Test
    void theServedDocumentIsTheCommittedContract() throws Exception {
        if (Boolean.getBoolean("finflow.contract.update")) {
            Files.writeString(COMMITTED, served(), StandardCharsets.UTF_8);
        }
        assertThat(served()).as("contract/openapi.json is out of date: see this class's comment")
                .isEqualTo(Files.readString(COMMITTED, StandardCharsets.UTF_8).replace("\r\n", "\n"));
    }

    @Test
    void transfersAreDocumentedAsTheyBehave() throws Exception {
        JsonNode post = json.readTree(served()).at("/paths/~1api~1v1~1transfers/post");
        assertThat(post.at("/operationId").asString()).isEqualTo("createTransfer");
        assertThat(post.at("/parameters/0/name").asString()).isEqualTo("Idempotency-Key");
        assertThat(post.at("/parameters/0/required").asBoolean()).isTrue();
        assertThat(names(post.at("/responses"))).containsExactlyInAnyOrder("201", "400", "401", "403", "404", "409", "422", "500", "503");
        assertThat(post.at("/responses/201/headers/Idempotent-Replayed/schema/enum").toString()).isEqualTo("[\"true\",\"false\"]");
        assertThat(post.at("/responses/201/content/application~1json/schema/$ref").asString()).endsWith("/TransferResponse");
        assertThat(post.at("/responses/503/headers/Retry-After").isMissingNode()).isFalse();
        assertThat(post.at("/responses/422/content/application~1problem+json/schema/$ref").asString()).endsWith("/ProblemDetails");
    }

    @Test
    void amountsAreStringsAndNothingIsServedAsAnything() throws Exception {
        JsonNode doc = json.readTree(served());
        JsonNode schemas = doc.at("/components/schemas");
        assertThat(schemas.at("/TransferResponse/properties/amount/type").asString()).isEqualTo("string");
        assertThat(schemas.at("/AccountResponse/properties/balance/type").asString()).isEqualTo("string");
        assertThat(schemas.at("/StatementEntry/properties/amount/type").asString()).isEqualTo("string");
        assertThat(schemas.at("/CreateTransferRequest/properties/amount/pattern").asString()).isEqualTo("\\d{1,15}(\\.\\d{1,4})?");
        assertThat(served()).doesNotContain("\"*/*\"");
    }

    @Test
    void listedValuesMatchTheEnumsBehindTheStrings() throws Exception {
        JsonNode schemas = json.readTree(served()).at("/components/schemas");
        assertThat(texts(schemas.at("/AccountResponse/properties/status/enum")))
                .containsExactly(Stream.of(AccountStatus.values()).map(Enum::name).toArray(String[]::new));
        assertThat(texts(schemas.at("/StatementEntry/properties/direction/enum")))
                .containsExactly(Stream.of(EntryDirection.values()).map(Enum::name).toArray(String[]::new));
    }

    @Test
    void responseFieldsTheClientReadsAreAlwaysPresentAndOnlyTwoMayBeNull() throws Exception {
        JsonNode schemas = json.readTree(served()).at("/components/schemas");
        assertThat(texts(schemas.at("/TransferResponse/required"))).containsExactly("amount", "createdAt", "currency",
                "destinationAccountId", "id", "reference", "sourceAccountId", "status");
        assertThat(schemas.at("/TransferResponse/properties/reference/type").toString()).isEqualTo("[\"string\",\"null\"]");
        assertThat(schemas.at("/TransactionPageResponse/properties/nextCursor/type").toString()).isEqualTo("[\"string\",\"null\"]");
        assertThat(schemas.at("/TransferResponse/properties/amount/type").asString()).isEqualTo("string");
    }

    @Test
    void everyOperationDocumentsTheErrorsEveryCallerCanGet() throws Exception {
        List<String> missing = new ArrayList<>();
        json.readTree(served()).at("/paths").properties().forEach(path -> path.getValue().properties().forEach(op -> {
            for (String status : List.of("401", "403", "500")) {
                if (op.getValue().at("/responses/" + status).isMissingNode()) {
                    missing.add(op.getKey().toUpperCase() + " " + path.getKey() + " " + status);
                }
            }
        }));
        assertThat(missing).isEmpty();
    }

    private static List<String> texts(JsonNode array) {
        List<String> texts = new ArrayList<>();
        array.forEach(item -> texts.add(item.asString()));
        return texts;
    }

    private static List<String> names(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.propertyNames().forEach(names::add);
        return names;
    }
}
