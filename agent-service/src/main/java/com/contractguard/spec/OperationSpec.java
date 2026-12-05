package com.contractguard.spec;

import java.util.List;
import java.util.Map;

public record OperationSpec(
        String method,
        String path,
        String summary,
        List<ParamSpec> parameters,
        SchemaNode requestBody,
        Map<String, SchemaNode> responses,
        boolean secured
) {

    public OperationKey key() {
        return new OperationKey(method, path);
    }

    public ParamSpec findParameter(String name, String in) {
        for (ParamSpec p : parameters) {
            if (p.name().equals(name) && p.in().equals(in)) {
                return p;
            }
        }
        return null;
    }

    public SchemaNode response(String status) {
        return responses.get(status);
    }
}
