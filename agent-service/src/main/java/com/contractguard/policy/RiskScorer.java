package com.contractguard.policy;

import com.contractguard.diff.ApiChange;
import com.contractguard.impact.ImpactSummary;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 风险分是固定公式，不让模型自由发挥：
 * 变更分 = CRITICAL*22 + HIGH*9 + MEDIUM*3 + LOW*1
 * 影响面分 = min(15, 下游 RPS / 30)
 */
@Component
public class RiskScorer {

    public RiskAssessment assess(List<ApiChange> changes, ImpactSummary impact) {
        int critical = 0;
        int high = 0;
        int medium = 0;
        int low = 0;
        for (ApiChange change : changes) {
            switch (change.severity()) {
                case CRITICAL -> critical++;
                case HIGH -> high++;
                case MEDIUM -> medium++;
                case LOW -> low++;
                default -> {
                }
            }
        }
        int changeScore = critical * 22 + high * 9 + medium * 3 + low;
        int blastRadiusScore = Math.min(15, impact.totalRps() / 30);
        int total = Math.min(100, changeScore + blastRadiusScore);
        String formula = "CRITICAL×22 + HIGH×9 + MEDIUM×3 + LOW×1 + min(15, RPS/30)"
                + " = " + critical + "×22 + " + high + "×9 + " + medium + "×3 + " + low
                + " + " + blastRadiusScore + " = " + total;
        return new RiskAssessment(total, changeScore, blastRadiusScore, formula);
    }
}
