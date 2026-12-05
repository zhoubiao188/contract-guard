package com.contractguard.agent;

public record ToolResult(
        String tool,
        boolean ok,
        String summary,
        Object data,
        long elapsedMs
) {

    public static ToolResult ok(String tool, String summary, Object data) {
        return new ToolResult(tool, true, summary, data, 0L);
    }

    public static ToolResult error(String tool, String summary) {
        return new ToolResult(tool, false, summary, null, 0L);
    }

    public ToolResult withElapsed(long elapsed) {
        return new ToolResult(tool, ok, summary, data, elapsed);
    }
}
