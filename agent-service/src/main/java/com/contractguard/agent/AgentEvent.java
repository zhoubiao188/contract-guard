package com.contractguard.agent;

import java.util.Map;

public record AgentEvent(
        long seq,
        String at,
        String type,
        String title,
        String detail,
        Map<String, Object> data
) {
}
