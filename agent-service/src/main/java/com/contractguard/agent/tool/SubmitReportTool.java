package com.contractguard.agent.tool;

import com.contractguard.agent.AgentContext;
import com.contractguard.agent.AgentTool;
import com.contractguard.agent.ReportDraft;
import com.contractguard.agent.ToolResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class SubmitReportTool implements AgentTool {

    private final ObjectMapper objectMapper;

    public SubmitReportTool(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public String name() {
        return "submit_report";
    }

    @Override
    public String description() {
        return "提交最终分析报告。verdict 只能是 PASS / WARN / BLOCK，findings 必须引用变更 ID 作为证据。";
    }

    @Override
    public Map<String, Object> inputSchema() {
        Map<String, Object> finding = Map.of(
                "type", "object",
                "properties", Map.of(
                        "id", Map.of("type", "string"),
                        "severity", Map.of("type", "string",
                                "enum", List.of("CRITICAL", "HIGH", "MEDIUM", "LOW", "INFO")),
                        "title", Map.of("type", "string"),
                        "detail", Map.of("type", "string"),
                        "evidence", Map.of("type", "array", "items", Map.of("type", "string"))),
                "required", List.of("title", "detail", "evidence"));

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("type", "object");
        report.put("properties", Map.of(
                "verdict", Map.of("type", "string", "enum", List.of("PASS", "WARN", "BLOCK")),
                "summary", Map.of("type", "string"),
                "findings", Map.of("type", "array", "items", finding),
                "migrationSteps", Map.of("type", "array", "items", Map.of("type", "string")),
                "rolloutPlan", Map.of("type", "array", "items", Map.of("type", "string"))));
        report.put("required", List.of("verdict", "summary"));

        return Map.of(
                "type", "object",
                "properties", Map.of("report", report),
                "required", List.of("report"));
    }

    @Override
    public ToolResult execute(Map<String, Object> args, AgentContext context) {
        Object raw = args.get("report") == null ? args : args.get("report");
        ReportDraft draft;
        try {
            draft = objectMapper.convertValue(raw, ReportDraft.class);
        } catch (Exception e) {
            return ToolResult.error(name(), "报告结构不合法: " + e.getMessage());
        }
        if (draft.verdict() == null || draft.verdict().isBlank()) {
            return ToolResult.error(name(), "报告缺少 verdict");
        }
        String verdict = draft.verdict().toUpperCase();
        if (!List.of("PASS", "WARN", "BLOCK").contains(verdict)) {
            return ToolResult.error(name(), "verdict 只能是 PASS/WARN/BLOCK: " + draft.verdict());
        }
        ReportDraft normalized = new ReportDraft(
                verdict,
                draft.summary(),
                draft.findings(),
                draft.migrationSteps(),
                draft.rolloutPlan());
        return ToolResult.ok(name(), "报告已提交：" + verdict, normalized);
    }
}
