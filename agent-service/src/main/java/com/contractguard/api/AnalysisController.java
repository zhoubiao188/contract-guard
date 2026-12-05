package com.contractguard.api;

import com.contractguard.analysis.AnalysisService;
import com.contractguard.analysis.AnalysisSummary;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@RestController
@RequestMapping("/api")
public class AnalysisController {

    private final AnalysisService analysisService;

    public AnalysisController(AnalysisService analysisService) {
        this.analysisService = analysisService;
    }

    @GetMapping("/catalog")
    public CatalogResponse catalog() {
        return analysisService.catalog();
    }

    @PostMapping("/analyses")
    public ResponseEntity<AnalysisStart> start(@Valid @RequestBody StartAnalysisRequest request) {
        return ResponseEntity.accepted().body(analysisService.start(request));
    }

    @GetMapping("/analyses")
    public List<AnalysisSummary> list() {
        return analysisService.list();
    }

    @GetMapping("/analyses/{id}")
    public Object view(@PathVariable String id) {
        return analysisService.view(id);
    }

    @GetMapping(value = "/analyses/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@PathVariable String id) {
        return analysisService.subscribe(id);
    }
}
