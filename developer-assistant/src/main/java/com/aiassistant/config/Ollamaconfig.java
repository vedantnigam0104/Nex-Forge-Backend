package com.aiassistant.config;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.ollama.OllamaChatModel;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class Ollamaconfig {

    @Value("${ollama.base-url}")
    private String baseUrl;

    @Value("${ollama.model-name}")
    private String modelName;

    @Value("${ollama.timeout}")
    private long timeout;

    // Ollama's default context window is only 2048-4096 tokens, so a prompt
    // with document excerpts would be silently cut. Set it explicitly.
    @Value("${ollama.num-ctx:4096}")
    private int numCtx;

    // Upper limit for the length of one reply (keeps replies fast)
    @Value("${ollama.num-predict:1024}")
    private int numPredict;

    @Bean
    public ChatModel chatModel() {

        return OllamaChatModel.builder()
                .baseUrl(baseUrl)
                .modelName(modelName)
                .temperature(0.2)
                .numCtx(numCtx)
                .numPredict(numPredict)
                // A timed-out request must not be repeated: every attempt can
                // take minutes and the repeats pile up inside Ollama
                .maxRetries(1)
                .timeout(Duration.ofSeconds(timeout))
                .build();
    }
}