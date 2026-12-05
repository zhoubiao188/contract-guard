package com.contractguard.diff;

import com.contractguard.spec.SchemaNode;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class SchemaFlattener {

    private static final int MAX_DEPTH = 10;

    public Map<String, FlatProperty> flatten(SchemaNode root) {
        Map<String, FlatProperty> result = new LinkedHashMap<>();
        walk(root, "", true, result, 0);
        return result;
    }

    private void walk(SchemaNode node, String prefix, boolean required, Map<String, FlatProperty> out, int depth) {
        if (node == null || depth > MAX_DEPTH) {
            return;
        }
        if (node.isArray()) {
            walk(node.items(), prefix + "[]", required, out, depth + 1);
            return;
        }
        if (node.isObject() && !node.properties().isEmpty()) {
            for (Map.Entry<String, SchemaNode> entry : node.properties().entrySet()) {
                String childPath = prefix.isEmpty() ? entry.getKey() : prefix + "." + entry.getKey();
                boolean childRequired = required && node.requiredProperties().contains(entry.getKey());
                walk(entry.getValue(), childPath, childRequired, out, depth + 1);
            }
            return;
        }
        if (!prefix.isEmpty()) {
            out.put(prefix, new FlatProperty(prefix, node, required));
        }
    }
}
