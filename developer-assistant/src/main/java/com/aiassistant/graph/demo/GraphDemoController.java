package com.aiassistant.graph.demo;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Phase 1 playground: GET /api/graph/demo?text=world
 * (requires a login like every other endpoint).
 */
@RestController
@RequestMapping("/api/graph")
public class GraphDemoController {

    private final HelloGraph helloGraph;

    public GraphDemoController(HelloGraph helloGraph) {
        this.helloGraph = helloGraph;
    }

    @GetMapping("/demo")
    public Map<String, Object> demo(@RequestParam(defaultValue = "world") String text) {
        return helloGraph.run(text);
    }
}