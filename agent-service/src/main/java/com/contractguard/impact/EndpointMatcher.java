package com.contractguard.impact;

import org.springframework.stereotype.Component;

/**
 * 只按 path segment 匹配，支持 {orderId} 这类模板。
 * 两边都是模板时也能工作：/orders/{id} 可以匹配 /orders/{orderId}。
 */
@Component
public class EndpointMatcher {

    public boolean matches(String template, String actual) {
        String[] templateSegments = normalize(template).split("/");
        String[] actualSegments = normalize(actual).split("/");
        if (templateSegments.length != actualSegments.length) {
            return false;
        }
        for (int i = 0; i < templateSegments.length; i++) {
            String expected = templateSegments[i];
            if (expected.startsWith("{") && expected.endsWith("}")) {
                if (actualSegments[i].isEmpty()) {
                    return false;
                }
                continue;
            }
            if (!expected.equals(actualSegments[i])) {
                return false;
            }
        }
        return true;
    }

    private String normalize(String path) {
        if (path == null) {
            return "/";
        }
        String normalized = path.trim();
        int query = normalized.indexOf('?');
        if (query >= 0) {
            normalized = normalized.substring(0, query);
        }
        if (normalized.isEmpty()) {
            return "/";
        }
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        if (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }
}
