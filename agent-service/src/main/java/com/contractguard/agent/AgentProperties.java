package com.contractguard.agent;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "contractguard.agent")
public class AgentProperties {

    private int maxSteps = 8;
    private long stepDelayMs = 90;

    public int getMaxSteps() {
        return maxSteps;
    }

    public void setMaxSteps(int maxSteps) {
        this.maxSteps = maxSteps;
    }

    public long getStepDelayMs() {
        return stepDelayMs;
    }

    public void setStepDelayMs(long stepDelayMs) {
        this.stepDelayMs = stepDelayMs;
    }
}
