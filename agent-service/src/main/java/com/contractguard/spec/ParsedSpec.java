package com.contractguard.spec;

import java.util.Map;

public record ParsedSpec(
        String title,
        String version,
        Map<OperationKey, OperationSpec> operations
) {

    public OperationSpec operation(String method, String path) {
        return operations.get(new OperationKey(method, path));
    }
}
