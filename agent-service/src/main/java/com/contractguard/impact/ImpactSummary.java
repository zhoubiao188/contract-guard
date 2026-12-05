package com.contractguard.impact;

import java.util.List;

public record ImpactSummary(
        String source,
        String generatedAt,
        List<ConsumerImpact> consumers,
        int totalRps,
        int p0Count,
        int affectedEndpoints,
        List<String> notes
) {

    public ImpactSummary {
        consumers = consumers == null ? List.of() : List.copyOf(consumers);
        notes = notes == null ? List.of() : List.copyOf(notes);
    }

    public int affectedConsumerCount() {
        return consumers.size();
    }

    public List<String> affectedServices() {
        return consumers.stream().map(ConsumerImpact::service).toList();
    }

    public List<String> consumersForChange(String changeId) {
        return consumers.stream()
                .filter(consumer -> consumer.endpoints().stream()
                        .anyMatch(endpoint -> endpoint.changeIds().contains(changeId)))
                .map(ConsumerImpact::service)
                .toList();
    }
}
