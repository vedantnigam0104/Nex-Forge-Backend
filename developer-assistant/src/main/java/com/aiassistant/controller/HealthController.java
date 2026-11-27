package com.aiassistant.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lightweight status endpoint used by the frontend's System settings
 * and context panel. Reports whether this backend is up, whether Ollama
 * is reachable and whether the configured model has been pulled.
 */
@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final String baseUrl;

    private final String modelName;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();

    public HealthController(
            @Value("${ollama.base-url}") String baseUrl,
            @Value("${ollama.model-name}") String modelName) {

        this.baseUrl = baseUrl.endsWith("/")
                ? baseUrl.substring(0, baseUrl.length() - 1)
                : baseUrl;
        this.modelName = modelName;
    }

    @GetMapping
    public Map<String, Object> health() {

        boolean ollamaOnline = false;
        boolean modelAvailable = false;

        try {
            HttpRequest request = HttpRequest
                    .newBuilder(URI.create(baseUrl + "/api/tags"))
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
            );

            if (response.statusCode() == 200) {
                ollamaOnline = true;
                modelAvailable = isModelListed(response.body());
            }

        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException ex) {
            // Ollama not reachable: reported as offline below
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("backend", "online");
        body.put("ollama", ollamaOnline ? "online" : "offline");
        body.put("model", modelName);
        body.put("modelAvailable", modelAvailable);

        return body;
    }

    private boolean isModelListed(String tagsJson) {

        if (tagsJson == null) {
            return false;
        }

        if (tagsJson.contains("\"" + modelName + "\"")) {
            return true;
        }

        // "llama3" is listed by Ollama as "llama3:latest"
        return !modelName.contains(":")
                && tagsJson.contains("\"" + modelName + ":latest\"");
    }
}
