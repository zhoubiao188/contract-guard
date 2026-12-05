package com.contractguard.agent.tool;

import com.contractguard.agent.AgentContext;
import com.contractguard.agent.AgentTool;
import com.contractguard.agent.ToolResult;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class GetPolicyTool implements AgentTool {

    @Override
    public String name() {
        return "get_release_policy";
    }

    @Override
    public String description() {
        return "返回发布策略阈值、规则引擎算出的风险分与强制判定。模型不能覆盖该判定。";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of("type", "object", "properties", Map.of(), "required", List.of());
    }

    @Override
    public ToolResult execute(Map<String, Object> args, AgentContext context) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("config", context.facts().policyConfig());
        data.put("risk", context.facts().risk());
        data.put("decision", context.facts().policy());

        String summary = "策略判定 " + context.facts().policy().verdict()
                + "，风险分 " + context.facts().risk().total();
        return ToolResult.ok(name(), summary, data);
    }
}
