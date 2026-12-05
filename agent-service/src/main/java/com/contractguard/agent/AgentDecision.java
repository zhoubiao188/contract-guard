package com.contractguard.agent;

import java.util.Map;

public record AgentDecision(
        Type type,
        String thought,
        String toolName,
        Map<String, Object> toolArgs,
        String finalAnswer
) {

    public enum Type {
        TOOL_CALL,
        FINAL
    }

    public static AgentDecision tool(String thought, String toolName, Map<String, Object> args) {
        return new AgentDecision(Type.TOOL_CALL, thought, toolName, args, null);
    }

    public static AgentDecision finalAnswer(String thought, String answer) {
        return new AgentDecision(Type.FINAL, thought, null, null, answer);
    }
}
