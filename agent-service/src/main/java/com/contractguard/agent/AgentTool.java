package com.contractguard.agent;

import java.util.Map;

public interface AgentTool {

    String name();

    String description();

    Map<String, Object> inputSchema();

    ToolResult execute(Map<String, Object> args, AgentContext context);
}
