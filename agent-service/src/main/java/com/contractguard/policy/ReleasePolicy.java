package com.contractguard.policy;

import com.contractguard.diff.ApiChange;
import com.contractguard.diff.Severity;
import com.contractguard.impact.ImpactSummary;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class ReleasePolicy {

    public PolicyDecision evaluate(List<ApiChange> changes,
                                   ImpactSummary impact,
                                   RiskAssessment assessment,
                                   PolicyConfig config) {
        List<String> reasons = new ArrayList<>();
        List<String> ruleIds = new ArrayList<>();

        long criticalCount = changes.stream()
                .filter(change -> change.severity() == Severity.CRITICAL)
                .count();
        long highCount = changes.stream()
                .filter(change -> change.severity() == Severity.HIGH)
                .count();

        if (config.blockOnCritical() && criticalCount > 0) {
            ruleIds.add("R1_CRITICAL_CHANGE");
            reasons.add("存在 " + criticalCount + " 处 CRITICAL 级契约变更");
        }
        if (config.blockIfP0ConsumerAffected()
                && impact.p0Count() > 0
                && impact.totalRps() >= config.blockP0RpsThreshold()) {
            ruleIds.add("R2_P0_BLAST_RADIUS");
            reasons.add("影响 " + impact.p0Count() + " 个 P0 服务，合计 " + impact.totalRps()
                    + " RPS（阈值 " + config.blockP0RpsThreshold() + "）");
        }
        if (assessment.total() >= config.maxRiskScore()) {
            ruleIds.add("R3_RISK_SCORE");
            reasons.add("风险分 " + assessment.total() + " 达到阻断阈值 "
                    + config.maxRiskScore());
        }

        String verdict;
        if (!reasons.isEmpty()) {
            verdict = "BLOCK";
        } else if (highCount > 0) {
            verdict = "WARN";
            reasons.add("存在 " + highCount + " 处 HIGH 级变更，需要灰度与回滚预案");
        } else {
            verdict = "PASS";
            reasons.add("未发现破坏性契约变更");
        }
        return new PolicyDecision(verdict, reasons, ruleIds, assessment.total());
    }
}
