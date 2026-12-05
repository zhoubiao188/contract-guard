package com.contractguard.agent;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * 统一分配事件序号；可选地给每一步加一点节奏延迟，方便前端看到流式过程。
 */
public class AgentEventPublisher {

    private final AtomicLong sequence = new AtomicLong();
    private final Consumer<AgentEvent> consumer;
    private final long stepDelayMs;

    public AgentEventPublisher(Consumer<AgentEvent> consumer, long stepDelayMs) {
        this.consumer = consumer;
        this.stepDelayMs = Math.max(0, stepDelayMs);
    }

    public AgentEvent emit(String type, String title, String detail, Map<String, Object> data) {
        AgentEvent event = new AgentEvent(
                sequence.incrementAndGet(),
                Instant.now().toString(),
                type,
                title,
                detail,
                data == null ? Map.of() : data);
        consumer.accept(event);
        if (stepDelayMs > 0) {
            try {
                Thread.sleep(stepDelayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        return event;
    }

    public long lastSeq() {
        return sequence.get();
    }
}
