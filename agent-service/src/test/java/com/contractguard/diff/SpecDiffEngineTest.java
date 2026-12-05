package com.contractguard.diff;

import com.contractguard.spec.OpenApiSpecParser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SpecDiffEngineTest {

    private final OpenApiSpecParser parser = new OpenApiSpecParser();
    private final SpecDiffEngine engine = new SpecDiffEngine(new SchemaFlattener());

    @Test
    void removedOperationIsCriticalAndBreaking() {
        DiffResult result = diff("""
                openapi: 3.0.3
                info: {title: order, version: v1}
                paths:
                  /orders/{id}:
                    delete:
                      responses:
                        '204': {description: no content}
                """, """
                openapi: 3.0.3
                info: {title: order, version: v2}
                paths:
                  /orders/{id}:
                    get:
                      responses:
                        '200': {description: ok}
                """);

        ApiChange change = only(result, ChangeType.OPERATION_REMOVED);
        assertThat(change.severity()).isEqualTo(Severity.CRITICAL);
        assertThat(change.breaking()).isTrue();
        assertThat(change.path()).isEqualTo("/orders/{id}");
    }

    @Test
    void newRequiredHeaderIsBreaking() {
        DiffResult result = diff(getOrderSpec(""),
                getOrderSpec(param("X-Tenant-Id", "header", true, "string")));

        ApiChange change = only(result, ChangeType.PARAMETER_REQUIRED_ADDED);
        assertThat(change.severity()).isEqualTo(Severity.HIGH);
        assertThat(change.location()).isEqualTo("header:X-Tenant-Id");
        assertThat(change.breaking()).isTrue();
    }

    @Test
    void optionalParameterUpgradedToRequiredIsBreaking() {
        DiffResult result = diff(
                getOrderSpec(param("tenant", "query", false, "string")),
                getOrderSpec(param("tenant", "query", true, "string")));

        ApiChange change = only(result, ChangeType.PARAMETER_REQUIRED_UPGRADED);
        assertThat(change.breaking()).isTrue();
        assertThat(change.severity()).isEqualTo(Severity.HIGH);
    }

    @Test
    void parameterTypeChangeIsBreaking() {
        DiffResult result = diff(
                getOrderSpec(param("page", "query", false, "integer")),
                getOrderSpec(param("page", "query", false, "string")));

        ApiChange change = only(result, ChangeType.PARAMETER_TYPE_CHANGED);
        assertThat(change.oldValue()).isEqualTo("integer");
        assertThat(change.newValue()).isEqualTo("string");
    }

    @Test
    void removedResponseFieldIsDetected() {
        DiffResult result = diff("""
                openapi: 3.0.3
                info: {title: order, version: v1}
                paths:
                  /orders/{id}:
                    get:
                      responses:
                        '200':
                          content:
                            application/json:
                              schema:
                                type: object
                                properties:
                                  id: {type: string}
                                  totalAmount: {type: number}
                """, """
                openapi: 3.0.3
                info: {title: order, version: v2}
                paths:
                  /orders/{id}:
                    get:
                      responses:
                        '200':
                          content:
                            application/json:
                              schema:
                                type: object
                                properties:
                                  id: {type: string}
                """);

        ApiChange change = only(result, ChangeType.RESPONSE_PROPERTY_REMOVED);
        assertThat(change.location()).isEqualTo("responses.200.totalAmount");
        assertThat(change.breaking()).isTrue();
    }

    @Test
    void newRequiredRequestBodyFieldIsDetected() {
        DiffResult result = diff(
                createOrderSpec(List.of("customerId"), Map.of("customerId", "string")),
                createOrderSpec(List.of("customerId", "idempotencyKey"),
                        Map.of("customerId", "string", "idempotencyKey", "string")));

        ApiChange change = only(result, ChangeType.REQUEST_PROPERTY_REQUIRED_ADDED);
        assertThat(change.location()).isEqualTo("request.idempotencyKey");
        assertThat(change.breaking()).isTrue();
    }

    @Test
    void optionalRequestBodyFieldIsAdditive() {
        DiffResult result = diff(
                createOrderSpec(List.of("customerId"), Map.of("customerId", "string")),
                createOrderSpec(List.of("customerId"),
                        Map.of("customerId", "string", "channel", "string")));

        ApiChange change = only(result, ChangeType.REQUEST_PROPERTY_OPTIONAL_ADDED);
        assertThat(change.breaking()).isFalse();
        assertThat(change.severity()).isEqualTo(Severity.INFO);
    }

    @Test
    void removedEnumValueIsDetected() {
        DiffResult result = diff(
                getOrderSpec(paramEnum("status", "query", "CREATED, CANCELLED")),
                getOrderSpec(paramEnum("status", "query", "CREATED, CLOSED")));

        ApiChange change = only(result, ChangeType.ENUM_VALUE_REMOVED);
        assertThat(change.oldValue()).isEqualTo("CREATED,CANCELLED");
        assertThat(change.newValue()).isEqualTo("CREATED,CLOSED");
        assertThat(change.detail()).contains("CANCELLED");
    }

    @Test
    void addedSecurityRequirementIsBreaking() {
        DiffResult result = diff("""
                openapi: 3.0.3
                info: {title: order, version: v1}
                paths:
                  /refund:
                    post:
                      responses:
                        '202': {description: accepted}
                """, """
                openapi: 3.0.3
                info: {title: order, version: v2}
                paths:
                  /refund:
                    post:
                      security:
                        - bearerAuth: []
                      responses:
                        '202': {description: accepted}
                """);

        ApiChange change = only(result, ChangeType.SECURITY_REQUIREMENT_ADDED);
        assertThat(change.breaking()).isTrue();
        assertThat(change.severity()).isEqualTo(Severity.HIGH);
    }

    @Test
    void assignsSequentialIdsAfterSorting() {
        DiffResult result = diff(getOrderSpec(""), getOrderSpec(
                param("X-Tenant-Id", "header", true, "string")
                        + param("traceId", "query", false, "string")));

        assertThat(result.changes()).hasSize(2);
        assertThat(result.changes().get(0).id()).isEqualTo("c-001");
        assertThat(result.changes().get(0).severity()).isEqualTo(Severity.HIGH);
        assertThat(result.changes().get(1).id()).isEqualTo("c-002");
        assertThat(result.changes().get(1).severity()).isEqualTo(Severity.INFO);
    }

    private DiffResult diff(String oldSpec, String newSpec) {
        return engine.diff(parser.parse(oldSpec), parser.parse(newSpec));
    }

    private ApiChange only(DiffResult result, ChangeType type) {
        List<ApiChange> matches = result.changes().stream()
                .filter(change -> change.type() == type)
                .toList();
        assertThat(matches).hasSize(1);
        return matches.get(0);
    }

    private String getOrderSpec(String parameters) {
        return "openapi: 3.0.3\n"
                + "info: {title: order, version: v1}\n"
                + "paths:\n"
                + "  /orders/{id}:\n"
                + "    get:\n"
                + (parameters.isBlank() ? "" : "      parameters:\n" + parameters)
                + "      responses:\n"
                + "        '200':\n"
                + "          content:\n"
                + "            application/json:\n"
                + "              schema:\n"
                + "                type: object\n"
                + "                properties:\n"
                + "                  id: {type: string}\n";
    }

    private String param(String name, String in, boolean required, String type) {
        return "        - {name: " + name + ", in: " + in + ", required: " + required
                + ", schema: {type: " + type + "}}\n";
    }

    private String paramEnum(String name, String in, String values) {
        return "        - {name: " + name + ", in: " + in
                + ", schema: {type: string, enum: [" + values + "]}}\n";
    }

    private String createOrderSpec(List<String> required, Map<String, String> properties) {
        StringBuilder yaml = new StringBuilder();
        yaml.append("openapi: 3.0.3\n")
                .append("info: {title: order, version: v1}\n")
                .append("paths:\n")
                .append("  /orders:\n")
                .append("    post:\n")
                .append("      requestBody:\n")
                .append("        content:\n")
                .append("          application/json:\n")
                .append("            schema:\n")
                .append("              type: object\n")
                .append("              required: [").append(String.join(", ", required)).append("]\n")
                .append("              properties:\n");
        for (Map.Entry<String, String> entry : properties.entrySet()) {
            yaml.append("                ").append(entry.getKey())
                    .append(": {type: ").append(entry.getValue()).append("}\n");
        }
        yaml.append("      responses:\n")
                .append("        '201': {description: created}\n");
        return yaml.toString();
    }
}
