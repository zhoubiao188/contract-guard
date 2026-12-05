package com.contractguard.analysis;

import com.contractguard.agent.ContractFacts;
import com.contractguard.diff.ApiChange;
import com.contractguard.diff.Severity;
import com.contractguard.spec.OpenApiSpecParser;
import com.contractguard.spec.ParsedSpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class DemoPipelineTest {

    @Autowired
    private OpenApiSpecParser parser;

    @Autowired
    private ContractAnalysisEngine engine;

    @Test
    void demoBundleProducesExpectedFacts() throws Exception {
        ContractFacts facts = prepareFacts();

        assertThat(facts.changes()).hasSize(10);
        assertThat(facts.breakingCount()).isEqualTo(7);
        assertThat(facts.changes().stream()
                .filter(change -> change.severity() == Severity.CRITICAL)).hasSize(2);

        assertThat(facts.impact().affectedConsumerCount()).isEqualTo(4);
        assertThat(facts.impact().totalRps()).isEqualTo(288);
        assertThat(facts.impact().p0Count()).isEqualTo(2);

        assertThat(facts.replay().total()).isEqualTo(6);
        assertThat(facts.replay().failed()).isEqualTo(5);
        assertThat(facts.replay().violations()).hasSize(5);

        assertThat(facts.risk().total()).isEqualTo(92);
        assertThat(facts.policy().verdict()).isEqualTo("BLOCK");
        assertThat(facts.policy().ruleIds())
                .contains("R1_CRITICAL_CHANGE", "R2_P0_BLAST_RADIUS", "R3_RISK_SCORE");
    }

    @Test
    void everyBreakingChangeHasEndpointAndEvidence() throws Exception {
        ContractFacts facts = prepareFacts();

        assertThat(facts.changes())
                .filteredOn(ApiChange::breaking)
                .allSatisfy(change -> {
                    assertThat(change.endpoint()).isNotBlank();
                    assertThat(change.evidence()).isNotBlank();
                    assertThat(change.detail()).isNotBlank();
                });
    }

    private ContractFacts prepareFacts() throws Exception {
        ParsedSpec oldSpec = parser.parse(read("demo/order-api-v2.7.0.yaml"));
        ParsedSpec newSpec = parser.parse(read("demo/order-api-v2.8.0.yaml"));
        return engine.prepare(oldSpec, newSpec).facts();
    }

    private String read(String path) throws Exception {
        return new String(new ClassPathResource(path).getInputStream().readAllBytes(),
                StandardCharsets.UTF_8);
    }
}
