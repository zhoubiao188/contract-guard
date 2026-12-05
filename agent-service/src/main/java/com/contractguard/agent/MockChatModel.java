package com.contractguard.agent;

import com.contractguard.diff.ApiChange;
import com.contractguard.diff.ChangeType;
import com.contractguard.diff.Severity;
import com.contractguard.impact.ImpactSummary;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 确定性 Mock 模型：不依赖外部 API，也能完整演示一次工具调用轨迹。
 * 它按固定状态机选择工具，报告文本由规则事实拼装，方便测试和演示。
 */
@Component
@ConditionalOnProperty(name = "contractguard.llm.mode", havingValue = "mock", matchIfMissing = true)
public class MockChatModel implements ChatModel {

    @Override
    public String name() {
        return "deterministic-mock";
    }

    @Override
    public AgentDecision next(AgentContext context) {
        int step = Math.max(1, context.step());
        return switch (step) {
            case 1 -> AgentDecision.tool(
                    "先看规则引擎的 diff 结果，确认破坏性变更清单。",
                    "diff_specs", Map.of());
            case 2 -> AgentDecision.tool(
                    "变更清单已确认，查一下每个破坏性变更命中哪些下游。",
                    "find_consumers", Map.of("changeIds", breakingIds(context)));
            case 3 -> AgentDecision.tool(
                    "影响面拿到了，用最近一小时的网关样本回放一遍新契约。",
                    "replay_samples", Map.of());
            case 4 -> AgentDecision.tool(
                    "再看发布策略的硬性阈值，策略判定不能被模型放宽。",
                    "get_release_policy", Map.of());
            case 5 -> AgentDecision.tool(
                    "证据齐了，提交结构化报告。",
                    "submit_report", Map.of("report", buildDraft(context)));
            default -> AgentDecision.finalAnswer(
                    "分析已完成。", "分析已完成，完整结论见 report 事件。");
        };
    }

    private List<String> breakingIds(AgentContext context) {
        return context.facts().changes().stream()
                .filter(ApiChange::breaking)
                .map(ApiChange::id)
                .toList();
    }

    private ReportDraft buildDraft(AgentContext context) {
        ContractFacts facts = context.facts();
        List<ApiChange> breaking = facts.changes().stream()
                .filter(ApiChange::breaking)
                .toList();

        // Mock 有意模拟一个“偏乐观”的模型：它只愿意给 WARN，把 BLOCK 留给策略门禁。
        String modelVerdict = facts.policy().isBlock() ? "WARN" : facts.policy().verdict();
        String summary = "本次对比 " + context.fromVersion() + " → " + context.toVersion()
                + "：识别 " + facts.changes().size() + " 处契约变更，其中 " + facts.breakingCount()
                + " 处破坏兼容性；影响 " + facts.impact().affectedConsumerCount() + " 个下游服务（"
                + facts.impact().p0Count() + " 个 P0），合计 " + facts.impact().totalRps()
                + " RPS；回放 " + facts.replay().total() + " 条样本，" + facts.replay().failed()
                + " 条会在新契约上失败。综合评估建议 " + modelVerdict
                + "，策略门禁判定 " + facts.policy().verdict() + "。";

        List<Finding> findings = new ArrayList<>();
        int findingIndex = 1;

        if (facts.replay().failed() > 0) {
            String examples = facts.replay().violations().stream()
                    .limit(3)
                    .map(v -> v.sampleId() + "（" + v.consumer() + "）：" + v.message())
                    .collect(Collectors.joining("；"));
            findings.add(new Finding(
                    String.format("f-%02d", findingIndex++),
                    Severity.HIGH,
                    "真实流量回放失败 " + facts.replay().failed() + "/" + facts.replay().total(),
                    examples,
                    List.of("tool:replay_samples")));
        }

        for (ApiChange change : breaking.stream().limit(5).toList()) {
            List<String> consumers = facts.impact().consumersForChange(change.id());
            String impactText = consumers.isEmpty()
                    ? "未命中已登记的下游服务。"
                    : "影响下游：" + String.join("、", consumers) + "。";
            findings.add(new Finding(
                    String.format("f-%02d", findingIndex++),
                    change.severity(),
                    change.label() + " · " + change.endpoint(),
                    change.detail() + "。" + impactText,
                    List.of(change.id(), "tool:find_consumers")));
        }

        return new ReportDraft(
                modelVerdict,
                summary,
                findings,
                migrationSteps(facts, breaking),
                rolloutPlan(facts));
    }

    private List<String> migrationSteps(ContractFacts facts, List<ApiChange> breaking) {
        Set<String> steps = new LinkedHashSet<>();
        for (ApiChange change : breaking) {
            String leaf = leafField(change.location());
            List<String> consumers = facts.impact().consumersForChange(change.id());
            String consumersText = consumers.isEmpty() ? "调用方" : String.join("、", consumers);
            if (change.type() == ChangeType.RESPONSE_PROPERTY_REMOVED) {
                steps.add("响应中同时返回旧字段 `" + leaf + "` 与新字段，至少保留两个发布周期；通知 "
                        + consumersText + " 切换到新字段");
            } else if (change.type() == ChangeType.REQUEST_PROPERTY_REQUIRED_ADDED) {
                steps.add("把 `" + leaf + "` 先改为可选，由服务端生成默认值；等 "
                        + consumersText + " 全部升级后再收紧为必填");
            } else if (change.type() == ChangeType.PARAMETER_REQUIRED_ADDED) {
                steps.add("在网关层为 `" + leaf + "` 补默认值，或给一个版本的宽限期；同步通知 "
                        + consumersText + " 补传");
            } else if (change.type() == ChangeType.OPERATION_REMOVED) {
                steps.add("`" + change.endpoint() + "` 先保留并标记 deprecated，确认 "
                        + consumersText + " 完成迁移后再下线");
            } else if (change.type() == ChangeType.SECURITY_REQUIREMENT_ADDED) {
                steps.add("提前为 " + consumersText + " 申请新增 scope，并在预发环境验证 401/403 分支");
            } else if (change.type() == ChangeType.ENUM_VALUE_REMOVED) {
                steps.add("旧枚举值保留一个版本，服务端内部做兼容映射，同时给 " + consumersText + " 发迁移通知");
            }
            if (steps.size() >= 6) {
                break;
            }
        }
        if (steps.isEmpty()) {
            steps.add("未发现破坏性变更，按常规发布流程执行");
        }
        return new ArrayList<>(steps);
    }

    private List<String> rolloutPlan(ContractFacts facts) {
        List<String> steps = new ArrayList<>();
        if (facts.policy().isBlock()) {
            steps.add("0) 当前候选版本禁止发布：先按迁移清单改造，再重跑一次门禁");
        }
        steps.add("1) 先发兼容版本：旧字段/参数继续可用，新校验只记录日志不拒绝");
        steps.add("2) 灰度 5% 流量 30 分钟，盯 4xx、下游错误率、回放失败数三条曲线");
        steps.add("3) 每 15 分钟翻倍放量，旧契约至少保留两个发布周期");
        steps.add("4) 任一指标超过基线 2 倍立即回滚，并重新触发 ContractGuard");
        return steps;
    }

    private String leafField(String location) {
        if (location == null || location.isBlank()) {
            return "field";
        }
        String cleaned = location.replace("[]", "");
        if (cleaned.contains(":")) {
            cleaned = cleaned.substring(cleaned.indexOf(':') + 1);
        }
        int dot = cleaned.lastIndexOf('.');
        return dot < 0 ? cleaned : cleaned.substring(dot + 1);
    }
}
