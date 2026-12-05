package com.contractguard.agent.tool;

import com.contractguard.agent.AgentContext;
import com.contractguard.agent.AgentTool;
import com.contractguard.agent.ToolResult;
import com.contractguard.replay.ReplaySummary;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class ReplaySamplesTool implements AgentTool {

    @Override
    public String name() {
        return "replay_samples";
    }

    @Override
    public String description() {
        return "把网关录制的真实请求样本按新契约重新校验，返回会被拒绝的请求与原因。";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of("type", "object", "properties", Map.of(), "required", List.of());
    }

    @Override
    public ToolResult execute(Map<String, Object> args, AgentContext context) {
        ReplaySummary replay = context.facts().replay();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("summary", replay);
        data.put("violations", replay.violations());

        String summary = "回放 " + replay.total() + " 条样本，" + replay.failed()
                + " 条会在新契约上失败，共 " + replay.violations().size() + " 个违规";
        return ToolResult.ok(name(), summary, data);
    }
}
