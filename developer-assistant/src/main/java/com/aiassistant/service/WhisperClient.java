package com.aiassistant.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Talks to a local whisper.cpp server ("whisper-server").
 *
 * Whisper is free and open source and runs on the CPU of the machine that
 * runs it, so transcribing audio costs nothing. This is the only class that
 * knows how the Whisper server is called, so another engine could replace it
 * later without touching the rest of the app.
 */
@Component
public class WhisperClient {

    private static final Logger log =
            LoggerFactory.getLogger(WhisperClient.class);

    /** One piece of speech with its position in the recording. */
    public record Segment(double start, double end, String text) {
    }

    public record Result(
            String text,
            String language,
            double durationSeconds,
            List<Segment> segments
    ) {
    }

    /*
     * Shape of whisper.cpp's "verbose_json" answer. Only the fields we need
     * are listed, everything else in the answer is ignored. When the server
     * cannot produce segments it answers with just {"text": "..."}.
     */
    public record VerboseResponse(
            String text,
            String language,
            Double duration,
            List<VerboseSegment> segments
    ) {
    }

    public record VerboseSegment(Double start, Double end, String text) {
    }

    private final boolean enabled;

    private final String baseUrl;

    private final String inferencePath;

    private final String language;

    private final RestClient restClient;

    private final HttpClient probeClient;

    /*
     * Whisper uses every CPU core it is given, so running two recordings
     * at once only makes both slower. Calls wait for their turn instead.
     */
    private final ReentrantLock turn = new ReentrantLock(true);

    public WhisperClient(
            @Value("${app.whisper.enabled:true}") boolean enabled,
            @Value("${app.whisper.base-url:http://127.0.0.1:8178}") String baseUrl,
            @Value("${app.whisper.inference-path:/inference}") String inferencePath,
            @Value("${app.whisper.language:en}") String language,
            @Value("${app.whisper.connect-timeout-seconds:3}") int connectTimeoutSeconds,
            @Value("${app.whisper.read-timeout-seconds:1800}") int readTimeoutSeconds) {

        this.enabled = enabled;

        this.baseUrl = baseUrl.endsWith("/")
                ? baseUrl.substring(0, baseUrl.length() - 1)
                : baseUrl;

        this.inferencePath = inferencePath.startsWith("/")
                ? inferencePath
                : "/" + inferencePath;

        this.language = language == null ? "" : language.trim();

        // HTTP/1.1 only: the Whisper server does not speak HTTP/2.
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(connectTimeoutSeconds))
                .build();

        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(httpClient);

        // Long recordings take minutes to transcribe on a CPU.
        requestFactory.setReadTimeout(Duration.ofSeconds(readTimeoutSeconds));

        this.restClient = RestClient.builder()
                .baseUrl(this.baseUrl)
                .requestFactory(requestFactory)
                .build();

        this.probeClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(2))
                .build();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String getLanguage() {
        return language;
    }

    /** True when the Whisper server is up and answering. */
    public boolean isOnline() {

        if (!enabled) {
            return false;
        }

        try {

            HttpRequest request = HttpRequest
                    .newBuilder(URI.create(baseUrl + "/"))
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();

            HttpResponse<Void> response = probeClient.send(
                    request,
                    HttpResponse.BodyHandlers.discarding()
            );

            return response.statusCode() < 500;

        } catch (InterruptedException ex) {

            Thread.currentThread().interrupt();
            return false;

        } catch (IOException | RuntimeException ex) {

            return false;
        }
    }

    /**
     * Transcribes one audio file. The server converts any common audio
     * format itself (it needs ffmpeg for that).
     */
    public Result transcribe(Path audioFile) {

        if (!enabled) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Audio transcription is turned off on this server"
            );
        }

        MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();

        parts.add("file", new FileSystemResource(audioFile));
        parts.add("response_format", "verbose_json");
        parts.add("temperature", "0.0");
        parts.add("temperature_inc", "0.2");

        if (!language.isEmpty()) {
            parts.add("language", language);
        }

        long startedAt = System.currentTimeMillis();

        VerboseResponse response;

        turn.lock();

        try {

            response = restClient.post()
                    .uri(inferencePath)
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(parts)
                    .retrieve()
                    .body(VerboseResponse.class);

        } catch (RestClientResponseException ex) {

            log.warn("Whisper server returned {}: {}",
                    ex.getStatusCode(), ex.getResponseBodyAsString());

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "The speech engine could not read this audio file"
            );

        } catch (ResourceAccessException ex) {

            if (isTimeout(ex)) {

                throw new ResponseStatusException(
                        HttpStatus.GATEWAY_TIMEOUT,
                        "Transcription took too long. Try a shorter "
                                + "recording or a smaller Whisper model."
                );
            }

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "The speech engine is not running. "
                            + "Start whisper-server and try again."
            );

        } finally {

            turn.unlock();
        }

        if (response == null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "The speech engine returned an empty answer"
            );
        }

        Result result = toResult(response);

        log.info(
                "Whisper transcribed {}s of audio into {} segments in {} ms",
                String.format("%.0f", result.durationSeconds()),
                result.segments().size(),
                System.currentTimeMillis() - startedAt
        );

        return result;
    }

    private Result toResult(VerboseResponse response) {

        List<Segment> segments = new ArrayList<>();

        if (response.segments() != null) {

            for (VerboseSegment raw : response.segments()) {

                if (raw == null
                        || raw.text() == null
                        || raw.start() == null
                        || raw.end() == null) {

                    continue;
                }

                segments.add(new Segment(
                        Math.max(0.0, raw.start()),
                        Math.max(0.0, raw.end()),
                        raw.text()
                ));
            }
        }

        double lastEnd = segments.isEmpty()
                ? 0.0
                : segments.get(segments.size() - 1).end();

        double duration = response.duration() != null
                ? response.duration()
                : lastEnd;

        return new Result(
                response.text() == null ? "" : response.text(),
                response.language() == null ? "" : response.language(),
                Math.max(duration, lastEnd),
                segments
        );
    }

    private boolean isTimeout(Throwable error) {

        for (Throwable t = error; t != null; t = t.getCause()) {

            if (t instanceof HttpTimeoutException
                    || t instanceof java.net.SocketTimeoutException) {

                return true;
            }
        }

        return false;
    }
}