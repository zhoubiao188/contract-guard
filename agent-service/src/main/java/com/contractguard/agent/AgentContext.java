package com.contractguard.agent;

import java.util.ArrayList;
import java.util.List;

public class AgentContext {

    private final String analysisId;
    private final String service;
    private final String serviceTitle;
    private final String fromVersion;
    private final String toVersion;
    private final ContractFacts facts;
    private final List<ToolResult> results = new ArrayList<>();
    private int step;

    public AgentContext(String analysisId,
                        String service,
                        String serviceTitle,
                        String fromVersion,
                        String toVersion,
                        ContractFacts facts) {
        this.analysisId = analysisId;
        this.service = service;
        this.serviceTitle = serviceTitle;
        this.fromVersion = fromVersion;
        this.toVersion = toVersion;
        this.facts = facts;
    }

    public String analysisId() {
        return analysisId;
    }

    public String service() {
        return service;
    }

    public String serviceTitle() {
        return serviceTitle;
    }

    public String fromVersion() {
        return fromVersion;
    }

    public String toVersion() {
        return toVersion;
    }

    public ContractFacts facts() {
        return facts;
    }

    public int step() {
        return step;
    }

    public void setStep(int step) {
        this.step = step;
    }

    public void record(ToolResult result) {
        results.add(result);
    }

    public List<ToolResult> results() {
        return List.copyOf(results);
    }

    public ToolResult lastResult(String tool) {
        for (int i = results.size() - 1; i >= 0; i--) {
            if (results.get(i).tool().equals(tool)) {
                return results.get(i);
            }
        }
        return null;
    }
}
