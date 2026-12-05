package com.contractguard.agent;

import com.contractguard.agent.tool.DiffSpecsTool;
import com.contractguard.agent.tool.FindConsumersTool;
import com.contractguard.agent.tool.GetPolicyTool;
import com.contractguard.agent.tool.ReplaySamplesTool;
import com.contractguard.agent.tool.SubmitReportTool;
import com.contractguard.analysis.AnalysisReport;
import com.contractguard.diff.ApiChange;
import com.contractguard.diff.ChangeType;
import com.contractguard.diff.Severity;
import com.contractguard.impact.ImpactSummary;
import com.contractguard.policy.PolicyConfig;
import com.contractguard.policy.PolicyDecision;
import com.contractguard.policy.RiskAssessment;
import com.contractguard.replay.ReplaySummary;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AgentOrchestratorTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void policyOverridesOptimisticModelVerdict() {
        ContractFacts facts = facts("BLOCK", Severity.CRITICAL);
        RecordingChatModel model = new RecordingChatModel((context, step) ->
                AgentDecision.tool("looks acceptable to me",
                        "submit_report", Map.of("report", Map.of(
                                "verdict", "PASS",
                                "summary", "模型认为可以灰度发布",
                                "findings", List.of(),
                                "migrationSteps", List.of(),
                                "rolloutPlan", List.of()))));

        List<AgentEvent> events = new ArrayList<>();
        AnalysisReport report = orchestrator(facts, model, 4)
                .run(runContext(), facts, new AgentEventPublisher(events::add, 0));

        assertThat(report.verdict()).isEqualTo("BLOCK");
        assertThat(report.verdictSource()).isEqualTo("POLICY_OVERRIDE");
        assertThat(report.findings()).anyMatch(f -> f.title().contains("一票否决"));
        assertThat(events).anyMatch(e -> "policy.override".equals(e.type()));
    }

    @Test
    void recordsEveryToolCallAndResult() {
        ContractFacts facts = facts("WARN", Severity.HIGH);
        RecordingChatModel model = new RecordingChatModel((context, step) ->
                switch (step) {
                    case 1 -> AgentDecision.tool("diff", "diff_specs", Map.of());
                    case 2 -> AgentDecision.tool("impact", "find_consumers", Map.of());
                    case 3 -> AgentDecision.tool("replay", "replay_samples", Map.of());
                    case 4 -> AgentDecision.tool("policy", "get_release_policy", Map.of());
                    default -> AgentDecision.tool("report", "submit_report", Map.of(
                            "report", Map.of(
                                    "verdict", "WARN",
                                    "summary", "需要灰度观察",
                                    "findings", List.of(Map.of(
                                            "id", "f-01",
                                            "severity", "HIGH",
                                            "title", "新增必填字段",
                                            "detail", "调用方未升级会被拒绝",
                                            "evidence", List.of("c-001"))))));
                });

        List<AgentEvent> events = new ArrayList<>();
        AnalysisReport report = orchestrator(facts, model, 6)
                .run(runContext(), facts, new AgentEventPublisher(events::add, 0));

        assertThat(report.verdict()).isEqualTo("WARN");
        assertThat(report.verdictSource()).isEqualTo("MODEL");
        assertThat(events.stream().filter(e -> "tool.call".equals(e.type()))).hasSize(5);
        assertThat(events.stream().filter(e -> "tool.result".equals(e.type()))).hasSize(5);
        assertThat(events).anyMatch(e -> "report.ready".equals(e.type()));
        assertThat(report.findings()).anyMatch(f -> f.evidence().contains("c-001"));
    }

    @Test
    void failsWhenMaxStepsExceeded() {
        ContractFacts facts = facts("BLOCK", Severity.CRITICAL);
        RecordingChatModel model = new RecordingChatModel((context, step) ->
                AgentDecision.tool("again", "diff_specs", Map.of()));

        assertThatThrownBy(() -> orchestrator(facts, model, 2)
                .run(runContext(), facts, new AgentEventPublisher(event -> {
                }, 0)))
                .isInstanceOf(AgentException.class)
                .hasMessageContaining("最大步数");
    }

    private AgentOrchestrator orchestrator(ContractFacts facts, ChatModel model, int maxSteps) {
        ToolRegistry registry = new ToolRegistry(List.of(
                new DiffSpecsTool(),
                new FindConsumersTool(),
                new ReplaySamplesTool(),
                new GetPolicyTool(),
                new SubmitReportTool(objectMapper)));
        AgentProperties properties = new AgentProperties();
        properties.setMaxSteps(maxSteps);
        properties.setStepDelayMs(0);
        return new AgentOrchestrator(registry, model, properties);
    }

    private AnalysisRunContext runContext() {
        return new AnalysisRunContext("a-1", "order-api", "订单服务", "v2.7.0", "v2.8.0");
    }

    private ContractFacts facts(String verdict, Severity severity) {
        ApiChange change = new ApiChange("c-001", ChangeType.RESPONSE_PROPERTY_REMOVED,
                severity, true, "get", "/orders/{id}", "responses.200.totalAmount",
                "响应字段被删除", "number", "removed", "evidence");
        return new ContractFacts(
                List.of(change),
                new ImpactSummary("test", "now", List.of(), 0, 0, 0, List.of()),
                new ReplaySummary("test", "now", 2, 1, 1, List.of()),
                new RiskAssessment(92, 83, 9, "formula"),
                new PolicyDecision(verdict, List.of("策略原因"), List.of("R1"), 92),
                new PolicyConfig(60, true, true, 50, List.of()));
    }

    private static final class RecordingChatModel implements ChatModel {

        private interface StepHandler {
            AgentDecision decide(AgentContext context, int step);
        }

        private final StepHandler handler;

        private RecordingChatModel(StepHandler handler) {
            this.handler = handler;
        }

        @Override
        public String name() {
            return "recording-test-model";
        }

        @Override
        public AgentDecision next(AgentContext context) {
            return handler.decide(context, context.step());
        }
    }
}
