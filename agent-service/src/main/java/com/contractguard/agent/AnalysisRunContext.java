package com.contractguard.agent;

public record AnalysisRunContext(
        String analysisId,
        String service,
        String serviceTitle,
        String fromVersion,
        String toVersion
) {
}
