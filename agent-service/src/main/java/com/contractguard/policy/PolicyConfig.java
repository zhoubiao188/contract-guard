package com.contractguard.policy;

import java.util.List;

public record PolicyConfig(
        int maxRiskScore,
        boolean blockOnCritical,
        boolean blockIfP0ConsumerAffected,
        int blockP0RpsThreshold,
        List<String> requiredEvidence
) {

    public PolicyConfig {
        requiredEvidence = requiredEvidence == null ? List.of() : List.copyOf(requiredEvidence);
    }
}
