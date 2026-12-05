package com.contractguard.spec;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenApiSpecParserTest {

    private final OpenApiSpecParser parser = new OpenApiSpecParser();

    @Test
    void parsesYamlAndResolvesLocalRefs() {
        ParsedSpec spec = parser.parse("""
                openapi: 3.0.3
                info: {title: order, version: v1}
                paths:
                  /orders:
                    get:
                      responses:
                        '200':
                          content:
                            application/json:
                              schema:
                                type: array
                                items:
                                  $ref: '#/components/schemas/Order'
                components:
                  schemas:
                    Order:
                      type: object
                      required: [id, amount]
                      properties:
                        id: {type: string}
                        amount: {type: number}
                """);

        OperationSpec operation = spec.operation("get", "/orders");
        assertThat(operation).isNotNull();
        SchemaNode items = operation.response("200").items();
        assertThat(items.properties()).containsKeys("id", "amount");
        assertThat(items.requiredProperties()).containsExactlyInAnyOrder("id", "amount");
        assertThat(spec.version()).isEqualTo("v1");
    }

    @Test
    void mergesPathLevelParametersAndOperationOverrides() {
        ParsedSpec spec = parser.parse("""
                openapi: 3.0.3
                info: {title: order, version: v1}
                paths:
                  /orders/{id}:
                    parameters:
                      - name: id
                        in: path
                        required: true
                        schema: {type: string}
                      - name: tenant
                        in: header
                        schema: {type: string}
                    get:
                      parameters:
                        - name: tenant
                          in: header
                          required: true
                          schema: {type: string}
                      responses:
                        '200': {description: ok}
                """);

        OperationSpec operation = spec.operation("get", "/orders/{id}");
        assertThat(operation.parameters()).hasSize(2);
        ParamSpec tenant = operation.findParameter("tenant", "header");
        assertThat(tenant).isNotNull();
        assertThat(tenant.required()).isTrue();
    }

    @Test
    void parsesNestedArrayProperties() {
        ParsedSpec spec = parser.parse("""
                openapi: 3.0.3
                info: {title: order, version: v1}
                paths:
                  /orders:
                    post:
                      requestBody:
                        content:
                          application/json:
                            schema:
                              type: object
                              required: [items]
                              properties:
                                items:
                                  type: array
                                  items:
                                    type: object
                                    required: [sku]
                                    properties:
                                      sku: {type: string}
                                      qty: {type: integer}
                      responses:
                        '201': {description: created}
                """);

        SchemaNode body = spec.operation("post", "/orders").requestBody();
        assertThat(body.properties().get("items").items().properties()).containsKeys("sku", "qty");
    }

    @Test
    void rejectsDocumentWithoutPaths() {
        assertThatThrownBy(() -> parser.parse("openapi: 3.0.3\ninfo: {title: x, version: v1}"))
                .isInstanceOf(SpecParseException.class)
                .hasMessageContaining("paths");
    }
}
