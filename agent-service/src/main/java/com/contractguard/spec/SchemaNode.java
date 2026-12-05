package com.contractguard.spec;

import java.util.Map;
import java.util.Set;

public record SchemaNode(
        String type,
        String format,
        Set<String> requiredProperties,
        Map<String, SchemaNode> properties,
        SchemaNode items,
        Set<String> enumValues,
        boolean nullable
) {

    public static final SchemaNode EMPTY = new SchemaNode(
            "object", null, Set.of(), Map.of(), null, Set.of(), true);

    public SchemaNode {
        requiredProperties = requiredProperties == null ? Set.of() : Set.copyOf(requiredProperties);
        properties = properties == null ? Map.of() : Map.copyOf(properties);
        enumValues = enumValues == null ? Set.of() : Set.copyOf(enumValues);
    }

    public boolean isObject() {
        return "object".equals(type) || !properties.isEmpty();
    }

    public boolean isArray() {
        return "array".equals(type) || items != null;
    }
}
