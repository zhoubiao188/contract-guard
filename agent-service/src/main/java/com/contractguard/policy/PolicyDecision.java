package com.contractguard.policy;

import java.util.List;

public record PolicyDecision(
        String verdict,
        List<String> reasons,
        List<String> ruleIds,
        int riskScore
) {

    public PolicyDecision {
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
        ruleIds = ruleIds == null ? List.of() : List.copyOf(ruleIds);
    }

    public boolean isBlock() {
        return "BLOCK".equals(verdict);
    }
}
