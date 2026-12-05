package com.contractguard.agent;

import com.contractguard.diff.ApiChange;
import com.contractguard.impact.ImpactSummary;
import com.contractguard.policy.PolicyConfig;
import com.contractguard.policy.PolicyDecision;
import com.contractguard.policy.RiskAssessment;
import com.contractguard.replay.ReplaySummary;

import java.util.List;

/**
 * 规则引擎预先算好的事实。Agent 只能引用这些事实，不能改写。
 */
public record ContractFacts(
        List<ApiChange> changes,
        ImpactSummary impact,
        ReplaySummary replay,
        RiskAssessment risk,
        PolicyDecision policy,
        PolicyConfig policyConfig
) {

    public ContractFacts {
        changes = changes == null ? List.of() : List.copyOf(changes);
    }

    public int breakingCount() {
        return (int) changes.stream().filter(ApiChange::breaking).count();
    }
}
