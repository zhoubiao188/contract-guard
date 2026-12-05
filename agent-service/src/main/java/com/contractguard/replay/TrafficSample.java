package com.contractguard.replay;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;

public record TrafficSample(
        String id,
        String consumer,
        String method,
        String path,
        Map<String, Object> headers,
        Map<String, Object> query,
        JsonNode body
) {

    public TrafficSample {
        headers = headers == null ? Map.of() : Map.copyOf(headers);
        query = query == null ? Map.of() : Map.copyOf(query);
    }

    public String endpoint() {
        return method.toUpperCase() + " " + path;
    }

    public boolean hasHeader(String name) {
        return headers.keySet().stream().anyMatch(key -> key.equalsIgnoreCase(name));
    }

    public Object header(String name) {
        for (Map.Entry<String, Object> entry : headers.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return null;
    }
}
