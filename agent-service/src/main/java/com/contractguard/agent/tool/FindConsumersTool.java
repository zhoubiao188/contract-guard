package com.contractguard.agent.tool;

import com.contractguard.agent.AgentContext;
import com.contractguard.agent.AgentTool;
import com.contractguard.agent.ToolResult;
import com.contractguard.diff.ApiChange;
import com.contractguard.impact.ImpactSummary;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class FindConsumersTool implements AgentTool {

    @Override
    public String name() {
        return "find_consumers";
    }

    @Override
    public String description() {
        return "查询每个破坏性变更影响哪些已登记的下游服务、对应的 RPS 与 P0 级别。";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "changeIds", Map.of(
                                "type", "array",
                                "items", Map.of("type", "string"),
                                "description", "可选，只查询指定变更 ID")),
                "required", List.of());
    }

    @Override
    public ToolResult execute(Map<String, Object> args, AgentContext context) {
        @SuppressWarnings("unchecked")
        List<String> requestedIds = args.get("changeIds") instanceof List<?> list
                ? (List<String>) list
                : List.of();

        ImpactSummary impact = context.facts().impact();
        Map<String, List<String>> changeToConsumers = new LinkedHashMap<>();
        for (ApiChange change : context.facts().changes()) {
            if (!change.breaking()) {
                continue;
            }
            if (!requestedIds.isEmpty() && !requestedIds.contains(change.id())) {
                continue;
            }
            List<String> consumers = impact.consumersForChange(change.id());
            changeToConsumers.put(change.id(), new ArrayList<>(consumers));
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("summary", impact);
        data.put("changeToConsumers", changeToConsumers);

        String summary = "命中 " + impact.affectedConsumerCount() + " 个下游服务，合计 "
                + impact.totalRps() + " RPS，其中 " + impact.p0Count() + " 个 P0";
        return ToolResult.ok(name(), summary, data);
    }
}
