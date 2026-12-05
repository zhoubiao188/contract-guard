package com.contractguard.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 可选的 OpenAI 兼容模型（OpenAI / DeepSeek / 通义 / vLLM 等）。
 * 通过 contractguard.llm.mode=openai 开启；默认仍走确定性 Mock。
 */
@Component
@ConditionalOnProperty(name = "contractguard.llm.mode", havingValue = "openai")
public class OpenAiCompatibleChatModel implements ChatModel {

    private final LlmProperties properties;
    private final ToolRegistry toolRegistry;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public OpenAiCompatibleChatModel(LlmProperties properties,
                                     ToolRegistry toolRegistry,
                                     ObjectMapper objectMapper) {
        this.properties = properties;
        this.toolRegistry = toolRegistry;
        this.objectMapper = objectMapper;

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(90));
        String baseUrl = properties.getBaseUrl().endsWith("/")
                ? properties.getBaseUrl().substring(0, properties.getBaseUrl().length() - 1)
                : properties.getBaseUrl();
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
    }

    @Override
    public String name() {
        return "openai:" + properties.getModel();
    }

    @Override
    public AgentDecision next(AgentContext context) {
        if (properties.getApiKey() == null || properties.getApiKey().isBlank()) {
            throw new AgentException("contractguard.llm.mode=openai 但未配置 api-key");
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.getModel());
        body.put("temperature", properties.getTemperature());
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt()),
                Map.of("role", "user", "content", userPrompt(context))));
        body.put("tools", toolRegistry.schemas());
        body.put("tool_choice", "auto");

        try {
            JsonNode response = restClient.post()
                    .uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("Authorization", "Bearer " + properties.getApiKey())
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);

            if (response == null) {
                throw new AgentException("模型返回空响应");
            }
            JsonNode message = response.path("choices").path(0).path("message");
            String content = message.path("content").asText("");
            JsonNode toolCalls = message.path("tool_calls");
            if (toolCalls.isArray() && toolCalls.size() > 0) {
                JsonNode call = toolCalls.get(0);
                String toolName = call.path("function").path("name").asText();
                JsonNode arguments = call.path("function").path("arguments");
                Map<String, Object> args;
                if (arguments.isTextual()) {
                    args = objectMapper.readValue(arguments.asText(), Map.class);
                } else {
                    args = objectMapper.convertValue(arguments, Map.class);
                }
                return AgentDecision.tool(content, toolName, args);
            }
            return AgentDecision.finalAnswer(content, content);
        } catch (AgentException e) {
            throw e;
        } catch (Exception e) {
            throw new AgentException("调用模型失败: " + e.getMessage(), e);
        }
    }

    private String systemPrompt() {
        return """
                你是 ContractGuard，一个接口契约变更守卫 Agent。
                你的职责：基于工具返回的事实在发布前解释破坏性变更、影响面与迁移动作。
                硬性规则：
                1. 不得编造工具未返回的接口、字段、调用方或流量数字。
                2. submit_report 中的 findings 必须带 evidence：变更 ID（如 c-001）或 tool:<name>。
                3. get_release_policy 的判定是硬约束：如果策略判定 BLOCK，你的 verdict 不能是 PASS 或 WARN。
                4. verdict 只能是 PASS / WARN / BLOCK。
                5. 先调用 diff_specs，再调用 find_consumers 与 replay_samples，然后 get_release_policy，最后 submit_report。
                6. 不要在纯文本里输出 Markdown 代码块；结论通过 submit_report 提交。
                """;
    }

    private String userPrompt(AgentContext context) {
        ContractFacts facts = context.facts();
        StringBuilder sb = new StringBuilder();
        sb.append("目标服务：").append(context.service())
                .append("（").append(context.serviceTitle()).append("）\n");
        sb.append("版本：").append(context.fromVersion()).append(" -> ")
                .append(context.toVersion()).append("\n\n");
        sb.append("规则引擎预计算结果：\n");
        sb.append("- 变更总数：").append(facts.changes().size()).append("\n");
        sb.append("- 破坏性变更：").append(facts.breakingCount()).append("\n");
        sb.append("- 影响下游：").append(facts.impact().affectedConsumerCount())
                .append(" 个，合计 ").append(facts.impact().totalRps()).append(" RPS，")
                .append(facts.impact().p0Count()).append(" 个 P0\n");
        sb.append("- 回放样本：").append(facts.replay().total()).append(" 条，失败 ")
                .append(facts.replay().failed()).append(" 条\n");
        sb.append("- 策略判定：").append(facts.policy().verdict()).append("\n\n");

        sb.append("已执行的工具调用与结果：\n");
        if (context.results().isEmpty()) {
            sb.append("（暂无）\n");
        }
        for (ToolResult result : context.results()) {
            sb.append("\n[").append(result.tool()).append("] ").append(result.summary()).append("\n");
            sb.append(truncate(toJson(result.data()), 6000)).append("\n");
        }
        sb.append("\n请继续下一步。证据足够后必须调用 submit_report，报告中只能引用上述事实与变更 ID。");
        return sb.toString();
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    private String truncate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max) + "…(truncated)";
    }
}
