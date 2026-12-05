package com.contractguard.analysis;

import com.contractguard.agent.ContractFacts;
import com.contractguard.diff.DiffResult;
import com.contractguard.diff.SpecDiffEngine;
import com.contractguard.impact.ConsumerRegistry;
import com.contractguard.impact.ImpactAnalyzer;
import com.contractguard.impact.ImpactResult;
import com.contractguard.policy.PolicyDecision;
import com.contractguard.policy.PolicyRepository;
import com.contractguard.policy.ReleasePolicy;
import com.contractguard.policy.RiskAssessment;
import com.contractguard.policy.RiskScorer;
import com.contractguard.replay.ReplaySummary;
import com.contractguard.replay.TrafficReplayService;
import com.contractguard.replay.TrafficSampleRepository;
import com.contractguard.spec.ParsedSpec;
import org.springframework.stereotype.Service;

/**
 * 纯规则管线：解析 -> diff -> 影响面 -> 流量回放 -> 风险分 -> 策略判定。
 * Agent 启动前先跑完，确保模型拿到的是不可篡改的事实。
 */
@Service
public class ContractAnalysisEngine {

    private final SpecDiffEngine diffEngine;
    private final ImpactAnalyzer impactAnalyzer;
    private final ConsumerRegistry consumerRegistry;
    private final TrafficReplayService replayService;
    private final TrafficSampleRepository sampleRepository;
    private final RiskScorer riskScorer;
    private final ReleasePolicy releasePolicy;
    private final PolicyRepository policyRepository;

    public ContractAnalysisEngine(SpecDiffEngine diffEngine,
                                  ImpactAnalyzer impactAnalyzer,
                                  ConsumerRegistry consumerRegistry,
                                  TrafficReplayService replayService,
                                  TrafficSampleRepository sampleRepository,
                                  RiskScorer riskScorer,
                                  ReleasePolicy releasePolicy,
                                  PolicyRepository policyRepository) {
        this.diffEngine = diffEngine;
        this.impactAnalyzer = impactAnalyzer;
        this.consumerRegistry = consumerRegistry;
        this.replayService = replayService;
        this.sampleRepository = sampleRepository;
        this.riskScorer = riskScorer;
        this.releasePolicy = releasePolicy;
        this.policyRepository = policyRepository;
    }

    public PreparedAnalysis prepare(ParsedSpec oldSpec, ParsedSpec newSpec) {
        DiffResult diff = diffEngine.diff(oldSpec, newSpec);
        ImpactResult impact = impactAnalyzer.analyze(diff, consumerRegistry.catalog());
        ReplaySummary replay = replayService.replay(sampleRepository.bundle(), newSpec);
        RiskAssessment risk = riskScorer.assess(impact.changes(), impact.summary());
        PolicyDecision policy = releasePolicy.evaluate(
                impact.changes(), impact.summary(), risk, policyRepository.config());

        ContractFacts facts = new ContractFacts(
                impact.changes(),
                impact.summary(),
                replay,
                risk,
                policy,
                policyRepository.config());

        return new PreparedAnalysis(facts, diff, oldSpec, newSpec);
    }

    public record PreparedAnalysis(
            ContractFacts facts,
            DiffResult rawDiff,
            ParsedSpec oldSpec,
            ParsedSpec newSpec
    ) {
    }
}
