package com.contractguard.impact;

import com.contractguard.diff.ApiChange;
import com.contractguard.diff.ChangeType;
import com.contractguard.diff.DiffResult;
import com.contractguard.diff.Severity;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class ImpactAnalyzer {

    private final EndpointMatcher matcher;

    public ImpactAnalyzer(EndpointMatcher matcher) {
        this.matcher = matcher;
    }

    public ImpactResult analyze(DiffResult diff, ConsumerCatalog catalog) {
        List<ApiChange> effectiveChanges = new ArrayList<>();
        Map<String, ConsumerHit> hits = new LinkedHashMap<>();
        Set<String> summaryNotes = new LinkedHashSet<>();

        for (ApiChange change : diff.changes()) {
            if (!change.breaking()) {
                effectiveChanges.add(change);
                continue;
            }

            boolean upgradeToCritical = false;
            String leaf = leafField(change.location());

            for (Consumer consumer : catalog.consumers()) {
                for (ConsumerEndpoint endpoint : consumer.endpoints()) {
                    if (!endpoint.method().equalsIgnoreCase(change.method())) {
                        continue;
                    }
                    if (!matcher.matches(change.path(), endpoint.path())) {
                        continue;
                    }

                    ConsumerHit hit = hits.computeIfAbsent(
                            consumer.service(), key -> new ConsumerHit(consumer));
                    hit.add(change.id(), endpoint.endpoint());

                    if (change.type() == ChangeType.RESPONSE_PROPERTY_REMOVED && endpoint.reads().contains(leaf)) {
                        upgradeToCritical = true;
                        hit.addNote(endpoint.endpoint(),
                                "读取字段 `" + leaf + "`，响应字段删除会直接造成空值/解析异常");
                        summaryNotes.add(consumer.service() + " 依赖响应字段 `" + leaf + "`");
                    }
                    if (change.type() == ChangeType.REQUEST_PROPERTY_REQUIRED_ADDED
                            && !endpoint.writes().isEmpty()
                            && !endpoint.writes().contains(leaf)) {
                        hit.addNote(endpoint.endpoint(),
                                "当前请求未携带新必填字段 `" + leaf + "`");
                        summaryNotes.add(consumer.service() + " 未发送新必填字段 `" + leaf + "`");
                    }
                    if (change.type() == ChangeType.REQUEST_BODY_REMOVED) {
                        hit.addNote(endpoint.endpoint(), "请求体定义被删除，原调用方式失效");
                    }
                }
            }

            if (upgradeToCritical) {
                summaryNotes.add("响应字段 `" + leaf + "` 被下游代码读取，严重级别由 HIGH 升级为 CRITICAL");
                effectiveChanges.add(change.withSeverity(Severity.CRITICAL));
            } else {
                effectiveChanges.add(change);
            }
        }

        List<ConsumerImpact> consumerImpacts = hits.values().stream()
                .map(ConsumerHit::toImpact)
                .sorted(Comparator
                        .comparingInt((ConsumerImpact c) -> criticalityRank(c.criticality()))
                        .thenComparing(ConsumerImpact::rps, Comparator.reverseOrder()))
                .toList();

        int totalRps = consumerImpacts.stream().mapToInt(ConsumerImpact::rps).sum();
        int p0Count = (int) consumerImpacts.stream()
                .filter(c -> "P0".equalsIgnoreCase(c.criticality()))
                .count();
        int affectedEndpoints = consumerImpacts.stream()
                .mapToInt(c -> c.endpoints().size())
                .sum();

        ImpactSummary summary = new ImpactSummary(
                catalog.source(),
                catalog.generatedAt(),
                consumerImpacts,
                totalRps,
                p0Count,
                affectedEndpoints,
                new ArrayList<>(summaryNotes));

        return new ImpactResult(List.copyOf(effectiveChanges), summary);
    }

    private int criticalityRank(String criticality) {
        if (criticality == null) {
            return 9;
        }
        return switch (criticality.toUpperCase()) {
            case "P0" -> 0;
            case "P1" -> 1;
            case "P2" -> 2;
            default -> 9;
        };
    }

    private String leafField(String location) {
        if (location == null || location.isBlank()) {
            return "";
        }
        String cleaned = location.replace("[]", "");
        int dot = cleaned.lastIndexOf('.');
        return dot < 0 ? cleaned : cleaned.substring(dot + 1);
    }

    private static final class ConsumerHit {

        private final Consumer consumer;
        private final Map<String, EndpointHit> endpoints = new LinkedHashMap<>();

        private ConsumerHit(Consumer consumer) {
            this.consumer = consumer;
        }

        private void add(String changeId, String endpoint) {
            endpoints.computeIfAbsent(endpoint, EndpointHit::new).changeIds.add(changeId);
        }

        private void addNote(String endpoint, String note) {
            endpoints.computeIfAbsent(endpoint, EndpointHit::new).notes.add(note);
        }

        private ConsumerImpact toImpact() {
            List<EndpointImpact> endpointImpacts = endpoints.values().stream()
                    .map(hit -> new EndpointImpact(
                            hit.endpoint,
                            new ArrayList<>(hit.changeIds),
                            new ArrayList<>(hit.notes)))
                    .toList();
            return new ConsumerImpact(
                    consumer.service(),
                    consumer.team(),
                    consumer.criticality(),
                    consumer.rps(),
                    consumer.owner(),
                    endpointImpacts);
        }
    }

    private static final class EndpointHit {

        private final String endpoint;
        private final Set<String> changeIds = new LinkedHashSet<>();
        private final Set<String> notes = new LinkedHashSet<>();

        private EndpointHit(String endpoint) {
            this.endpoint = endpoint;
        }
    }
}
