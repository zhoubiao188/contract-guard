package com.contractguard.agent;

import java.util.List;

public record ReportDraft(
        String verdict,
        String summary,
        List<Finding> findings,
        List<String> migrationSteps,
        List<String> rolloutPlan
) {

    public ReportDraft {
        findings = findings == null ? List.of() : List.copyOf(findings);
        migrationSteps = migrationSteps == null ? List.of() : List.copyOf(migrationSteps);
        rolloutPlan = rolloutPlan == null ? List.of() : List.copyOf(rolloutPlan);
    }
}
