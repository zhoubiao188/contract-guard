package com.contractguard.impact;

import com.contractguard.diff.ApiChange;
import com.contractguard.diff.ChangeType;
import com.contractguard.diff.DiffResult;
import com.contractguard.diff.Severity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ImpactAnalyzerTest {

    private final ImpactAnalyzer analyzer = new ImpactAnalyzer(new EndpointMatcher());

    @Test
    void responseFieldReadByConsumerUpgradesToCritical() {
        ApiChange change = change(ChangeType.RESPONSE_PROPERTY_REMOVED,
                "responses.200.totalAmount");
        ConsumerCatalog catalog = new ConsumerCatalog("test", "now", List.of(
                new Consumer("checkout-web", "交易前端", "P0", 86, "@checkout-web",
                        List.of(new ConsumerEndpoint("GET /api/v1/orders/{orderId}",
                                List.of("totalAmount"), List.of())))));

        ImpactResult result = analyzer.analyze(new DiffResult(List.of(change)), catalog);

        assertThat(result.changes().get(0).severity()).isEqualTo(Severity.CRITICAL);
        assertThat(result.summary().totalRps()).isEqualTo(86);
        assertThat(result.summary().p0Count()).isEqualTo(1);
        assertThat(result.summary().consumersForChange("c-001")).containsExactly("checkout-web");
    }

    @Test
    void aggregatesBlastRadiusAcrossConsumers() {
        ApiChange change = change(ChangeType.PARAMETER_REQUIRED_ADDED, "header:X-Tenant-Id");
        ConsumerCatalog catalog = new ConsumerCatalog("test", "now", List.of(
                new Consumer("a", "team-a", "P0", 100, "@a",
                        List.of(new ConsumerEndpoint("GET /api/v1/orders/{orderId}",
                                List.of(), List.of()))),
                new Consumer("b", "team-b", "P1", 30, "@b",
                        List.of(new ConsumerEndpoint("GET /api/v1/orders/{orderId}",
                                List.of(), List.of()))),
                new Consumer("c", "team-c", "P2", 10, "@c",
                        List.of(new ConsumerEndpoint("GET /api/v1/orders",
                                List.of(), List.of())))));

        ImpactResult result = analyzer.analyze(new DiffResult(List.of(change)), catalog);

        assertThat(result.summary().affectedConsumerCount()).isEqualTo(2);
        assertThat(result.summary().totalRps()).isEqualTo(130);
        assertThat(result.summary().p0Count()).isEqualTo(1);
    }

    @Test
    void notesWhenConsumerDoesNotSendNewRequiredField() {
        ApiChange change = new ApiChange("c-001", ChangeType.REQUEST_PROPERTY_REQUIRED_ADDED,
                Severity.HIGH, true, "post", "/api/v1/orders", "request.idempotencyKey",
                "detail", "absent", "required", "evidence");
        ConsumerCatalog catalog = new ConsumerCatalog("test", "now", List.of(
                new Consumer("checkout-web", "交易前端", "P0", 86, "@checkout-web",
                        List.of(new ConsumerEndpoint("POST /api/v1/orders",
                                List.of(), List.of("customerId"))))));

        ImpactResult result = analyzer.analyze(new DiffResult(List.of(change)), catalog);

        ConsumerImpact impact = result.summary().consumers().get(0);
        assertThat(impact.endpoints().get(0).notes())
                .anyMatch(note -> note.contains("idempotencyKey"));
    }

    private ApiChange change(ChangeType type, String location) {
        return new ApiChange("c-001", type, type.defaultSeverity(), type.defaultBreaking(),
                "get", "/api/v1/orders/{orderId}", location, "detail", "old", "new", "evidence");
    }
}
