package com.contractguard.policy;

import com.contractguard.diff.ApiChange;
import com.contractguard.diff.ChangeType;
import com.contractguard.diff.Severity;
import com.contractguard.impact.ConsumerImpact;
import com.contractguard.impact.EndpointImpact;
import com.contractguard.impact.ImpactSummary;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReleasePolicyTest {

    private final ReleasePolicy policy = new ReleasePolicy();
    private final RiskScorer riskScorer = new RiskScorer();
    private final PolicyConfig config = new PolicyConfig(60, true, true, 50,
            List.of("diff_specs", "find_consumers", "replay_samples"));

    @Test
    void criticalChangeBlocks() {
        List<ApiChange> changes = List.of(change(Severity.CRITICAL, "c-001"));
        ImpactSummary impact = impact(0, 0);
        RiskAssessment risk = riskScorer.assess(changes, impact);

        PolicyDecision decision = policy.evaluate(changes, impact, risk, config);

        assertThat(decision.verdict()).isEqualTo("BLOCK");
        assertThat(decision.ruleIds()).contains("R1_CRITICAL_CHANGE");
    }

    @Test
    void p0BlastRadiusBlocksEvenWithoutCritical() {
        List<ApiChange> changes = List.of(change(Severity.HIGH, "c-001"));
        ImpactSummary impact = impact(2, 200);
        RiskAssessment risk = riskScorer.assess(changes, impact);

        PolicyDecision decision = policy.evaluate(changes, impact, risk, config);

        assertThat(decision.verdict()).isEqualTo("BLOCK");
        assertThat(decision.ruleIds()).contains("R2_P0_BLAST_RADIUS");
    }

    @Test
    void highWithoutP0Warns() {
        List<ApiChange> changes = List.of(change(Severity.HIGH, "c-001"));
        ImpactSummary impact = impact(0, 10);
        RiskAssessment risk = riskScorer.assess(changes, impact);

        PolicyDecision decision = policy.evaluate(changes, impact, risk, config);

        assertThat(decision.verdict()).isEqualTo("WARN");
        assertThat(decision.ruleIds()).isEmpty();
    }

    @Test
    void cleanChangePasses() {
        List<ApiChange> changes = List.of(change(Severity.INFO, "c-001"));
        ImpactSummary impact = impact(0, 0);
        RiskAssessment risk = riskScorer.assess(changes, impact);

        PolicyDecision decision = policy.evaluate(changes, impact, risk, config);

        assertThat(decision.verdict()).isEqualTo("PASS");
    }

    @Test
    void riskScoreCapsAtHundred() {
        List<ApiChange> changes = List.of(
                change(Severity.CRITICAL, "c-001"),
                change(Severity.CRITICAL, "c-002"),
                change(Severity.CRITICAL, "c-003"),
                change(Severity.CRITICAL, "c-004"),
                change(Severity.CRITICAL, "c-005"));
        RiskAssessment risk = riskScorer.assess(changes, impact(2, 1000));

        assertThat(risk.total()).isEqualTo(100);
        assertThat(risk.formula()).contains("min(15, RPS/30)");
    }

    private ApiChange change(Severity severity, String id) {
        return new ApiChange(id, ChangeType.RESPONSE_PROPERTY_REMOVED, severity, true,
                "get", "/orders/{id}", "responses.200.x", "detail", "a", "b", "evidence");
    }

    private ImpactSummary impact(int p0Count, int rps) {
        List<ConsumerImpact> consumers = p0Count == 0
                ? List.of()
                : List.of(new ConsumerImpact("p0-service", "team", "P0", rps, "@owner",
                List.of(new EndpointImpact("GET /orders/{id}",
                        List.of("c-001"), List.of()))));
        return new ImpactSummary("test", "now", consumers, rps, p0Count, 1, List.of());
    }
}
