package com.contractguard.analysis;

import com.contractguard.agent.Finding;
import com.contractguard.diff.ApiChange;
import com.contractguard.impact.ImpactSummary;
import com.contractguard.policy.PolicyDecision;
import com.contractguard.replay.ReplaySummary;

import java.util.List;

public record AnalysisReport(
        String analysisId,
        String service,
        String serviceTitle,
        String fromVersion,
        String toVersion,
        String verdict,
        String verdictSource,
        int riskScore,
        String riskFormula,
        String summary,
        List<ApiChange> changes,
        ImpactSummary impact,
        ReplaySummary replay,
        PolicyDecision policy,
        List<Finding> findings,
        List<String> migrationSteps,
        List<String> rolloutPlan,
        String model,
        String generatedAt
) {

    public AnalysisReport {
        changes = changes == null ? List.of() : List.copyOf(changes);
        findings = findings == null ? List.of() : List.copyOf(findings);
        migrationSteps = migrationSteps == null ? List.of() : List.copyOf(migrationSteps);
        rolloutPlan = rolloutPlan == null ? List.of() : List.copyOf(rolloutPlan);
    }
}
