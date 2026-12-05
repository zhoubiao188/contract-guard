package com.contractguard.policy;

public record RiskAssessment(
        int total,
        int changeScore,
        int blastRadiusScore,
        String formula
) {
}
