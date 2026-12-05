package com.contractguard.replay;

import com.contractguard.diff.SchemaFlattener;
import com.contractguard.impact.EndpointMatcher;
import com.contractguard.spec.OpenApiSpecParser;
import com.contractguard.spec.ParsedSpec;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TrafficReplayServiceTest {

    private final TrafficReplayService service =
            new TrafficReplayService(new SchemaFlattener(), new EndpointMatcher());
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ParsedSpec spec = new OpenApiSpecParser().parse("""
            openapi: 3.0.3
            info: {title: order, version: v2}
            paths:
              /orders:
                get:
                  parameters:
                    - {name: status, in: query, schema: {type: string, enum: [A, B]}}
                    - {name: tenant, in: query, required: true, schema: {type: string}}
                  responses:
                    '200': {description: ok}
                post:
                  parameters:
                    - {name: X-Key, in: header, required: true, schema: {type: string}}
                  requestBody:
                    content:
                      application/json:
                        schema:
                          type: object
                          required: [idempotencyKey, items]
                          properties:
                            idempotencyKey: {type: string}
                            items:
                              type: array
                              items:
                                type: object
                                required: [sku]
                                properties:
                                  sku: {type: string}
                  responses:
                    '201': {description: created}
            """);

    @Test
    void validSamplePasses() throws Exception {
        TrafficSample sample = sample("GET", "/orders",
                Map.of("X-Key", "k"), Map.of("status", "A", "tenant", "t"), null);

        ReplaySummary summary = service.replay(bundle(sample), spec);

        assertThat(summary.total()).isEqualTo(1);
        assertThat(summary.passed()).isEqualTo(1);
        assertThat(summary.failed()).isZero();
    }

    @Test
    void missingHeaderAndRequiredFieldAreReported() throws Exception {
        TrafficSample sample = sample("POST", "/orders", Map.of(), Map.of(),
                "{\"items\":[{}]}");

        ReplaySummary summary = service.replay(bundle(sample), spec);

        assertThat(summary.failed()).isEqualTo(1);
        assertThat(summary.violations())
                .extracting(ReplayViolation::field)
                .contains("header:X-Key", "idempotencyKey", "items[].sku");
    }

    @Test
    void removedOptionalEnumValueIsReported() throws Exception {
        TrafficSample sample = sample("GET", "/orders", Map.of(), Map.of("status", "C", "tenant", "t"), null);

        ReplaySummary summary = service.replay(bundle(sample), spec);

        assertThat(summary.failed()).isEqualTo(1);
        assertThat(summary.violations().get(0).kind()).isEqualTo("ENUM_NOT_ALLOWED");
    }

    @Test
    void unknownEndpointIsReported() throws Exception {
        TrafficSample sample = sample("DELETE", "/orders/1", Map.of(), Map.of(), null);

        ReplaySummary summary = service.replay(bundle(sample), spec);

        assertThat(summary.failed()).isEqualTo(1);
        assertThat(summary.violations().get(0).kind()).isEqualTo("UNKNOWN_ENDPOINT");
    }

    private TrafficSample sample(String method, String path, Map<String, Object> headers,
                                 Map<String, Object> query, String body) throws Exception {
        JsonNode bodyNode = body == null ? null : objectMapper.readTree(body);
        return new TrafficSample("s-1", "test-consumer", method, path, headers, query, bodyNode);
    }

    private TrafficSampleBundle bundle(TrafficSample... samples) {
        return new TrafficSampleBundle("test", "now", List.of(samples));
    }
}
