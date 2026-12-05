package com.contractguard.diff;

public record ApiChange(
        String id,
        ChangeType type,
        Severity severity,
        boolean breaking,
        String method,
        String path,
        String location,
        String detail,
        String oldValue,
        String newValue,
        String evidence
) {

    public ApiChange withId(String newId) {
        return new ApiChange(newId, type, severity, breaking, method, path, location,
                detail, oldValue, newValue, evidence);
    }

    public ApiChange withSeverity(Severity newSeverity) {
        return new ApiChange(id, type, newSeverity, breaking, method, path, location,
                detail, oldValue, newValue, evidence);
    }

    public String endpoint() {
        return method.toUpperCase() + " " + path;
    }

    public String label() {
        return type.label();
    }

    public String evidenceRef() {
        return evidence == null || evidence.isBlank() ? endpoint() + " · " + location : evidence;
    }
}
