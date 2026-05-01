package com.test.pluralit.controller;

import com.test.pluralit.model.DocumentProcess;
import com.test.pluralit.service.DocumentProcessingService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/process")
public class ProcessController {

    private final DocumentProcessingService service;

    public ProcessController(DocumentProcessingService service) {
        this.service = service;
    }

    @PostMapping("/start")
    public ResponseEntity<Map<String, Object>> start(@RequestParam("folder") String folder) {
        Map<String, Object> body = new HashMap<>();
        try {
            DocumentProcess p = service.startProcess(folder);
            body.put("process", p);
            return ResponseEntity.ok(body);
        } catch (IllegalArgumentException e) {
            body.put("error", e.getMessage());
            return ResponseEntity.badRequest().body(body);
        } catch (Exception e) {
            body.put("error", e.getMessage());
            return ResponseEntity.status(500).body(body);
        }
    }

    @PostMapping("/stop/{process_id}")
    public ResponseEntity<Map<String, Object>> stop(@PathVariable("process_id") String id) {
        Optional<DocumentProcess> opt = service.get(id);
        if (opt.isEmpty()) {
            return ResponseEntity.<Map<String, Object>>notFound().build();
        }
        service.stop(id);
        Map<String, Object> r = new HashMap<>();
        r.put("status", "stopping");
        r.put("processId", id);
        return ResponseEntity.ok(r);
    }

    @GetMapping("/status/{process_id}")
    public ResponseEntity<DocumentProcess> status(@PathVariable("process_id") String id) {
        return service.get(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.<DocumentProcess>notFound().build());
    }

    @GetMapping("/list")
    public ResponseEntity<List<DocumentProcess>> list() {
        List<DocumentProcess> all = service.listAll();
        return ResponseEntity.ok(all);
    }

    @GetMapping("/results/{process_id}")
    public ResponseEntity<Map<String, Object>> results(@PathVariable("process_id") String id) {
        Optional<DocumentProcess> opt = service.get(id);
        if (opt.isEmpty()) {
            return ResponseEntity.<Map<String, Object>>notFound().build();
        }
        DocumentProcess p = opt.get();
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("processId", p.getId());
        r.put("state", p.getState());
        r.put("wordCount", p.getWordCount());
        r.put("lineCount", p.getLineCount());
        r.put("charCount", p.getCharCount());
        r.put("topWords", p.getTopWordsJson());
        r.put("summary", p.getSummary());
        r.put("logs", p.getActivityLog());
        return ResponseEntity.ok(r);
    }

    @GetMapping("/help")
    public Map<String, Object> help() {
        Map<String, Object> endpoints = new LinkedHashMap<>();
        endpoints.put("POST /process/start?folder={path}", "Start process for text files in folder");
        endpoints.put("POST /process/stop/{process_id}", "Stop a process");
        endpoints.put("GET /process/status/{process_id}", "Get process status");
        endpoints.put("GET /process/list", "List processes");
        endpoints.put("GET /process/results/{process_id}", "Get results and logs");
        return Map.of("endpoints", endpoints);
    }
}
