package com.contractguard.agent;

public interface ChatModel {

    String name();

    AgentDecision next(AgentContext context);
}
