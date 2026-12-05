package com.contractguard.replay;

public record ReplayViolation(
        String sampleId,
        String consumer,
        String endpoint,
        String kind,
        String field,
        String message
) {
}
