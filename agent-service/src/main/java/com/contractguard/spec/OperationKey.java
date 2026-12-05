package com.contractguard.spec;

public record OperationKey(String method, String path) {

    public OperationKey {
        method = method == null ? "" : method.toLowerCase();
    }

    public String display() {
        return method.toUpperCase() + " " + path;
    }
}
