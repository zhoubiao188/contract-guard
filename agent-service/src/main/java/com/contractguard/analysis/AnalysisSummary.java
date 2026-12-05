package com.contractguard.analysis;

public record AnalysisSummary(
        String id,
        String service,
        String fromVersion,
        String toVersion,
        String status,
        String verdict,
        Integer riskScore,
        String createdAt
) {
}
