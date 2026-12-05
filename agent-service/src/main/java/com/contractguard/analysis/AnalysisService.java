package com.contractguard.analysis;

import com.contractguard.agent.AgentEvent;
import com.contractguard.agent.AgentEventPublisher;
import com.contractguard.agent.AgentOrchestrator;
import com.contractguard.agent.AgentProperties;
import com.contractguard.agent.AnalysisRunContext;
import com.contractguard.agent.ChatModel;
import com.contractguard.agent.ContractFacts;
import com.contractguard.agent.LlmProperties;
import com.contractguard.api.AnalysisStart;
import com.contractguard.api.CatalogResponse;
import com.contractguard.api.ServiceCatalog;
import com.contractguard.api.StartAnalysisRequest;
import com.contractguard.api.VersionInfo;
import com.contractguard.spec.OpenApiSpecParser;
import com.contractguard.spec.ParsedSpec;
import jakarta.annotation.PreDestroy;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Service
public class AnalysisService {

    private static final String SERVICE_ID = "order-api";
    private static final List<VersionInfo> VERSIONS = List.of(
            new VersionInfo("v2.7.0", "2026-11-18", "当前线上版本"),
            new VersionInfo("v2.8.0", "2026-12-05", "候选发布版本"));

    private final OpenApiSpecParser parser;
    private final ContractAnalysisEngine engine;
    private final AgentOrchestrator orchestrator;
    private final AgentProperties agentProperties;
    private final LlmProperties llmProperties;
    private final ChatModel chatModel;

    private final Map<String, AnalysisRun> runs = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "contract-guard-analysis");
        thread.setDaemon(true);
        return thread;
    });

    public AnalysisService(OpenApiSpecParser parser,
                           ContractAnalysisEngine engine,
                           AgentOrchestrator orchestrator,
                           AgentProperties agentProperties,
                           LlmProperties llmProperties,
                           ChatModel chatModel) {
        this.parser = parser;
        this.engine = engine;
        this.orchestrator = orchestrator;
        this.agentProperties = agentProperties;
        this.llmProperties = llmProperties;
        this.chatModel = chatModel;
    }

    public CatalogResponse catalog() {
        ServiceCatalog service = new ServiceCatalog(
                SERVICE_ID,
                "订单服务",
                "演示用订单 OpenAPI 契约：创建、查询、取消、退款、拆单",
                VERSIONS,
                "v2.7.0",
                "v2.8.0");
        return new CatalogResponse(List.of(service), llmProperties.getMode(), chatModel.name());
    }

    public AnalysisStart start(StartAnalysisRequest request) {
        if (!SERVICE_ID.equals(request.serviceId())) {
            throw new IllegalArgumentException("未知服务: " + request.serviceId());
        }
        boolean fromValid = VERSIONS.stream().anyMatch(v -> v.version().equals(request.fromVersion()));
        boolean toValid = VERSIONS.stream().anyMatch(v -> v.version().equals(request.toVersion()));
        if (!fromValid || !toValid) {
            throw new IllegalArgumentException("版本不在演示目录中: " + request.fromVersion()
                    + " -> " + request.toVersion());
        }
        if (request.fromVersion().equals(request.toVersion())) {
            throw new IllegalArgumentException("基准版本与目标版本不能相同");
        }

        String id = UUID.randomUUID().toString();
        AnalysisRun run = new AnalysisRun(
                id, SERVICE_ID, "订单服务", request.fromVersion(), request.toVersion());
        runs.put(id, run);
        prune();
        executor.submit(() -> execute(run));
        return new AnalysisStart(id, "RUNNING", "/api/analyses/" + id + "/events");
    }

    public Object view(String id) {
        AnalysisRun run = requireRun(id);
        if (run.report != null) {
            return run.report;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", run.id);
        body.put("status", run.status);
        body.put("createdAt", run.createdAt.toString());
        if (run.error != null) {
            body.put("error", run.error);
        }
        return body;
    }

    public List<AnalysisSummary> list() {
        return runs.values().stream()
                .sorted(Comparator.comparing((AnalysisRun run) -> run.createdAt).reversed())
                .limit(20)
                .map(run -> new AnalysisSummary(
                        run.id,
                        run.service,
                        run.fromVersion,
                        run.toVersion,
                        run.status,
                        run.report == null ? null : run.report.verdict(),
                        run.report == null ? null : run.report.riskScore(),
                        run.createdAt.toString()))
                .toList();
    }

    public SseEmitter subscribe(String id) {
        return requireRun(id).subscribe();
    }

    private AnalysisRun requireRun(String id) {
        AnalysisRun run = runs.get(id);
        if (run == null) {
            throw new NoSuchElementException("分析不存在: " + id);
        }
        return run;
    }

    private void execute(AnalysisRun run) {
        AgentEventPublisher publisher = new AgentEventPublisher(
                run::publish, agentProperties.getStepDelayMs());
        try {
            ParsedSpec oldSpec = parser.parse(loadSpec(run.service, run.fromVersion));
            ParsedSpec newSpec = parser.parse(loadSpec(run.service, run.toVersion));
            ContractAnalysisEngine.PreparedAnalysis prepared = engine.prepare(oldSpec, newSpec);
            ContractFacts facts = prepared.facts();

            publisher.emit("facts.ready", "规则引擎完成预计算",
                    facts.changes().size() + " 处变更 / " + facts.breakingCount()
                            + " 处破坏性 / 风险分 " + facts.risk().total(),
                    Map.of("changeCount", facts.changes().size(),
                            "breakingCount", facts.breakingCount(),
                            "riskScore", facts.risk().total()));

            AnalysisReport report = orchestrator.run(
                    new AnalysisRunContext(run.id, run.service, run.serviceTitle,
                            run.fromVersion, run.toVersion),
                    facts,
                    publisher);

            publisher.emit("analysis.done", "分析完成",
                    report.verdict() + " · 风险分 " + report.riskScore(),
                    Map.of("verdict", report.verdict(), "riskScore", report.riskScore()));
            run.complete(report);
        } catch (Exception e) {
            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            publisher.emit("analysis.failed", "分析失败", message, Map.of("error", message));
            run.fail(message);
        }
    }

    private String loadSpec(String serviceId, String version) {
        String resource = "demo/" + serviceId + "-" + version + ".yaml";
        try (InputStream input = new ClassPathResource(resource).getInputStream()) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalArgumentException("找不到演示契约: " + resource, e);
        }
    }

    private void prune() {
        if (runs.size() <= 50) {
            return;
        }
        runs.values().stream()
                .filter(run -> !"RUNNING".equals(run.status))
                .sorted(Comparator.comparing((AnalysisRun run) -> run.createdAt))
                .limit(runs.size() - 50)
                .forEach(run -> runs.remove(run.id));
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    private static final class AnalysisRun {

        private final String id;
        private final String service;
        private final String serviceTitle;
        private final String fromVersion;
        private final String toVersion;
        private final Instant createdAt = Instant.now();
        private final List<AgentEvent> events = new CopyOnWriteArrayList<>();
        private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();

        private volatile String status = "RUNNING";
        private volatile String error;
        private volatile AnalysisReport report;

        private AnalysisRun(String id, String service, String serviceTitle,
                            String fromVersion, String toVersion) {
            this.id = id;
            this.service = service;
            this.serviceTitle = serviceTitle;
            this.fromVersion = fromVersion;
            this.toVersion = toVersion;
        }

        private synchronized void publish(AgentEvent event) {
            events.add(event);
            List<SseEmitter> dead = new ArrayList<>();
            for (SseEmitter emitter : emitters) {
                if (!trySend(emitter, event)) {
                    dead.add(emitter);
                }
            }
            emitters.removeAll(dead);
        }

        private synchronized SseEmitter subscribe() {
            SseEmitter emitter = new SseEmitter(0L);
            for (AgentEvent event : events) {
                trySend(emitter, event);
            }
            if (!"RUNNING".equals(status)) {
                sendDone(emitter);
                emitter.complete();
                return emitter;
            }
            emitters.add(emitter);
            emitter.onCompletion(() -> emitters.remove(emitter));
            emitter.onTimeout(() -> emitters.remove(emitter));
            emitter.onError(throwable -> emitters.remove(emitter));
            return emitter;
        }

        private synchronized void complete(AnalysisReport report) {
            this.report = report;
            this.status = "COMPLETED";
            for (SseEmitter emitter : emitters) {
                sendDone(emitter);
                emitter.complete();
            }
            emitters.clear();
        }

        private synchronized void fail(String message) {
            this.error = message;
            this.status = "FAILED";
            for (SseEmitter emitter : emitters) {
                sendDone(emitter);
                emitter.complete();
            }
            emitters.clear();
        }

        private static boolean trySend(SseEmitter emitter, AgentEvent event) {
            try {
                emitter.send(SseEmitter.event()
                        .name("agent-event")
                        .data(event, MediaType.APPLICATION_JSON));
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        private void sendDone(SseEmitter emitter) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("id", id);
            payload.put("status", status);
            if (report != null) {
                payload.put("verdict", report.verdict());
                payload.put("riskScore", report.riskScore());
            }
            if (error != null) {
                payload.put("error", error);
            }
            try {
                emitter.send(SseEmitter.event()
                        .name("done")
                        .data(payload, MediaType.APPLICATION_JSON));
            } catch (Exception ignored) {
                // 客户端已断开
            }
        }
    }
}
