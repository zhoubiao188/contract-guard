package com.contractguard.agent.tool;

import com.contractguard.agent.AgentContext;
import com.contractguard.agent.AgentTool;
import com.contractguard.agent.ToolResult;
import com.contractguard.diff.ApiChange;
import com.contractguard.diff.Severity;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class DiffSpecsTool implements AgentTool {

    @Override
    public String name() {
        return "diff_specs";
    }

    @Override
    public String description() {
        return "返回规则引擎计算出的契约变更列表，可按 severity 过滤。这是唯一可信的变更清单。";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "severity", Map.of(
                                "type", "string",
                                "enum", List.of("CRITICAL", "HIGH", "MEDIUM", "LOW", "INFO"),
                                "description", "可选，只返回指定严重级别")),
                "required", List.of());
    }

    @Override
    public ToolResult execute(Map<String, Object> args, AgentContext context) {
        String severityFilter = args.get("severity") == null
                ? null
                : String.valueOf(args.get("severity")).toUpperCase();

        List<ApiChange> changes = context.facts().changes().stream()
                .filter(change -> severityFilter == null
                        || change.severity().name().equals(severityFilter))
                .toList();

        Map<String, Integer> bySeverity = new LinkedHashMap<>();
        for (Severity severity : Severity.values()) {
            bySeverity.put(severity.name(), 0);
        }
        int breaking = 0;
        for (ApiChange change : changes) {
            bySeverity.merge(change.severity().name(), 1, Integer::sum);
            if (change.breaking()) {
                breaking++;
            }
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", changes.size());
        data.put("breaking", breaking);
        data.put("bySeverity", bySeverity);
        data.put("changes", changes);

        String summary = changes.size() + " 处变更，其中 " + breaking + " 处破坏兼容性"
                + "（CRITICAL " + bySeverity.get("CRITICAL") + " / HIGH " + bySeverity.get("HIGH")
                + " / MEDIUM " + bySeverity.get("MEDIUM") + "）";
        return ToolResult.ok(name(), summary, data);
    }
}
