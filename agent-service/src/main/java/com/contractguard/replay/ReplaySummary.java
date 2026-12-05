package com.contractguard.replay;

import java.util.List;

public record ReplaySummary(
        String source,
        String window,
        int total,
        int passed,
        int failed,
        List<ReplayViolation> violations
) {

    public ReplaySummary {
        violations = violations == null ? List.of() : List.copyOf(violations);
    }
}
