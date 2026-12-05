package com.contractguard.agent;

import com.contractguard.analysis.AnalysisReport;
import com.contractguard.diff.Severity;
import com.contractguard.policy.PolicyDecision;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class AgentOrchestrator {

    private static final Set<String> VERDICTS = Set.of("PASS", "WARN", "BLOCK");

    private final ToolRegistry toolRegistry;
    private final ChatModel chatModel;
    private final AgentProperties properties;

    public AgentOrchestrator(ToolRegistry toolRegistry, ChatModel chatModel, AgentProperties properties) {
        this.toolRegistry = toolRegistry;
        this.chatModel = chatModel;
        this.properties = properties;
    }

    public AnalysisReport run(AnalysisRunContext run, ContractFacts facts, AgentEventPublisher publisher) {
        AgentContext context = new AgentContext(
                run.analysisId(), run.service(), run.serviceTitle(),
                run.fromVersion(), run.toVersion(), facts);

        publisher.emit("analysis.started",
                "开始分析 " + run.service() + " " + run.fromVersion() + " → " + run.toVersion(),
                "模型：" + chatModel.name() + "，工具：" + String.join(", ", toolRegistry.names()),
                Map.of("analysisId", run.analysisId(), "model", chatModel.name()));

        for (int step = 1; step <= properties.getMaxSteps(); step++) {
            context.setStep(step);
            AgentDecision decision = chatModel.next(context);
            if (decision == null) {
                throw new AgentException("模型返回了空决策");
            }
            if (decision.thought() != null && !decision.thought().isBlank()) {
                publisher.emit("model.thought", "第 " + step + " 步 · 模型判断",
                        decision.thought(), Map.of("step", step));
            }

            if (decision.type() == AgentDecision.Type.TOOL_CALL) {
                String argsPreview = abbreviate(String.valueOf(decision.toolArgs()), 400);
                publisher.emit("tool.call", "调用工具 " + decision.toolName(), argsPreview,
                        Map.of("tool", decision.toolName(), "args", decision.toolArgs()));

                ToolResult result = toolRegistry.execute(
                        decision.toolName(), decision.toolArgs(), context);
                context.record(result);

                publisher.emit("tool.result",
                        "工具返回 · " + decision.toolName(),
                        result.summary(),
                        Map.of("tool", decision.toolName(),
                                "ok", result.ok(),
                                "elapsedMs", result.elapsedMs(),
                                "data", result.data()));

                if (!result.ok()) {
                    continue;
                }
                if ("submit_report".equals(decision.toolName()) && result.data() instanceof ReportDraft draft) {
                    return finalizeReport(context, draft, publisher);
                }
                continue;
            }

            return finalizeReport(context, fallbackDraft(context, decision.finalAnswer()), publisher);
        }
        throw new AgentException("Agent 达到最大步数 " + properties.getMaxSteps() + "，仍未提交报告");
    }

    private AnalysisReport finalizeReport(AgentContext context,
                                          ReportDraft draft,
                                          AgentEventPublisher publisher) {
        ContractFacts facts = context.facts();
        PolicyDecision policy = facts.policy();

        String rawVerdict = draft.verdict() == null ? "" : draft.verdict().toUpperCase();
        String modelVerdict = VERDICTS.contains(rawVerdict) ? rawVerdict : policy.verdict();
        String source = VERDICTS.contains(rawVerdict) ? "MODEL" : "POLICY_FALLBACK";

        String finalVerdict = modelVerdict;
        if (verdictRank(policy.verdict()) > verdictRank(modelVerdict)) {
            finalVerdict = policy.verdict();
            source = "POLICY_OVERRIDE";
            publisher.emit("policy.override", "发布策略否决了模型结论",
                    "模型给出 " + modelVerdict + "，策略要求 " + policy.verdict() + "："
                            + String.join("；", policy.reasons()),
                    Map.of("modelVerdict", modelVerdict,
                            "policyVerdict", policy.verdict(),
                            "reasons", policy.reasons(),
                            "ruleIds", policy.ruleIds()));
        }

        List<Finding> findings = new ArrayList<>();
        if (policy.isBlock() || "POLICY_OVERRIDE".equals(source)) {
            findings.add(new Finding(
                    "policy-01",
                    Severity.CRITICAL,
                    "发布策略一票否决（模型不可降级）",
                    String.join("；", policy.reasons()),
                    List.of("tool:get_release_policy")));
        }
        for (Finding finding : draft.findings()) {
            if (finding == null || finding.title() == null || finding.title().isBlank()) {
                continue;
            }
            findings.add(new Finding(
                    finding.id() == null || finding.id().isBlank()
                            ? "f-" + (findings.size() + 1)
                            : finding.id(),
                    finding.severity() == null ? Severity.HIGH : finding.severity(),
                    finding.title(),
                    finding.detail(),
                    finding.evidence()));
        }

        String summary = draft.summary() == null || draft.summary().isBlank()
                ? canonicalSummary(context, finalVerdict)
                : draft.summary();
        List<String> migrationSteps = draft.migrationSteps().isEmpty()
                ? List.of("按变更清单逐项与下游确认迁移时间表")
                : draft.migrationSteps();
        List<String> rolloutPlan = draft.rolloutPlan().isEmpty()
                ? List.of("先灰度 5% 流量，观察 4xx 与下游错误率后再放量")
                : draft.rolloutPlan();

        AnalysisReport report = new AnalysisReport(
                context.analysisId(),
                context.service(),
                context.serviceTitle(),
                context.fromVersion(),
                context.toVersion(),
                finalVerdict,
                source,
                facts.risk().total(),
                facts.risk().formula(),
                summary,
                facts.changes(),
                facts.impact(),
                facts.replay(),
                policy,
                findings,
                migrationSteps,
                rolloutPlan,
                chatModel.name(),
                Instant.now().toString());

        publisher.emit("report.ready", "分析报告已生成",
                finalVerdict + " · 风险分 " + facts.risk().total() + " · " + source,
                Map.of("report", report));
        return report;
    }

    private ReportDraft fallbackDraft(AgentContext context, String finalAnswer) {
        return new ReportDraft(
                context.facts().policy().verdict(),
                finalAnswer == null || finalAnswer.isBlank()
                        ? canonicalSummary(context, context.facts().policy().verdict())
                        : finalAnswer,
                List.of(),
                List.of(),
                List.of());
    }

    private String canonicalSummary(AgentContext context, String verdict) {
        ContractFacts facts = context.facts();
        return "本次对比 " + context.fromVersion() + " → " + context.toVersion()
                + "：识别 " + facts.changes().size() + " 处契约变更，其中 "
                + facts.breakingCount() + " 处破坏兼容性；影响 "
                + facts.impact().affectedConsumerCount() + " 个下游服务，合计 "
                + facts.impact().totalRps() + " RPS；回放 " + facts.replay().total()
                + " 条样本有 " + facts.replay().failed() + " 条失败。最终判定 " + verdict + "。";
    }

    private int verdictRank(String verdict) {
        return switch (verdict == null ? "" : verdict.toUpperCase()) {
            case "BLOCK" -> 2;
            case "WARN" -> 1;
            default -> 0;
        };
    }

    private String abbreviate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }
}
