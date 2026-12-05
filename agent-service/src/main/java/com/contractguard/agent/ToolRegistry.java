package com.contractguard.agent;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class ToolRegistry {

    private final Map<String, AgentTool> tools = new LinkedHashMap<>();

    public ToolRegistry(List<AgentTool> agentTools) {
        for (AgentTool tool : agentTools) {
            tools.put(tool.name(), tool);
        }
    }

    public ToolResult execute(String name, Map<String, Object> args, AgentContext context) {
        AgentTool tool = tools.get(name);
        if (tool == null) {
            return ToolResult.error(name, "未知工具: " + name);
        }
        long start = System.currentTimeMillis();
        try {
            ToolResult result = tool.execute(args == null ? Map.of() : args, context);
            return result.withElapsed(System.currentTimeMillis() - start);
        } catch (Exception e) {
            return new ToolResult(name, false, "工具执行失败: " + e.getMessage(),
                    null, System.currentTimeMillis() - start);
        }
    }

    public List<Map<String, Object>> schemas() {
        List<Map<String, Object>> schemas = new ArrayList<>();
        for (AgentTool tool : tools.values()) {
            Map<String, Object> function = new LinkedHashMap<>();
            function.put("name", tool.name());
            function.put("description", tool.description());
            function.put("parameters", tool.inputSchema());
            schemas.add(Map.of("type", "function", "function", function));
        }
        return schemas;
    }

    public List<String> names() {
        return new ArrayList<>(tools.keySet());
    }
}
