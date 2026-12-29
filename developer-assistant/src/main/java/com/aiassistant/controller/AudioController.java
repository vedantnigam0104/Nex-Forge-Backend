package com.aiassistant.controller;

import com.aiassistant.auth.CurrentUser;
import com.aiassistant.dto.AudioStatusResponse;
import com.aiassistant.dto.AudioUploadResponse;
import com.aiassistant.dto.DocumentStatusResponse;
import com.aiassistant.dto.TranscriptResponse;
import com.aiassistant.dto.TranscriptionResponse;
import com.aiassistant.service.AudioIngestionService;
import com.aiassistant.service.AudioTranscriptionService;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;

/**
 * Audio endpoints. Everything under /api needs a signed-in user
 * (SecurityConfig already enforces that).
 */
@RestController
@RequestMapping("/api/audio")
public class AudioController {

    private final AudioTranscriptionService transcriptionService;
    private final AudioIngestionService ingestionService;
    private final CurrentUser currentUser;

    public AudioController(
            AudioTranscriptionService transcriptionService,
            AudioIngestionService ingestionService,
            CurrentUser currentUser) {

        this.transcriptionService = transcriptionService;
        this.ingestionService = ingestionService;
        this.currentUser = currentUser;
    }

    /** Is the speech engine running, and what does this server accept? */
    @GetMapping("/status")
    public AudioStatusResponse status() {

        return transcriptionService.status();
    }

    /**
     * Phase 1 check: transcribes a file and returns the text with
     * timestamps. Nothing is stored.
     */
    @PostMapping(
            value = "/transcribe",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public TranscriptionResponse transcribe(
            @RequestParam("file") MultipartFile file) {

        return transcriptionService.transcribeUpload(file);
    }

    /**
     * Adds a recording to the user's searchable documents. Answers
     * immediately (202); poll the status endpoint until it is READY.
     */
    @PostMapping(
            value = "/upload",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    @ResponseStatus(HttpStatus.ACCEPTED)
    public AudioUploadResponse upload(
            @RequestParam("file") MultipartFile file) {

        return ingestionService.start(file, currentUser.id());
    }

    /** Progress of an uploaded recording. */
    @GetMapping("/{documentId}/status")
    public DocumentStatusResponse documentStatus(
            @PathVariable String documentId) {

        return ingestionService.getStatus(documentId, currentUser.id());
    }

    /**
     * Deletes a recording: its transcript and search index are removed
     * for good. Answers 204 with no body.
     */
    @DeleteMapping("/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String documentId) {

        ingestionService.delete(documentId, currentUser.id());
    }

    /**
     * The original audio or video file, for the player. Spring answers
     * "Range" requests for a file body, so seeking works without a full download.
     */
    @GetMapping("/{documentId}/media")
    public ResponseEntity<Resource> media(@PathVariable String documentId) {

        AudioIngestionService.MediaFile media =
                ingestionService.openMedia(documentId, currentUser.id());

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(media.contentType()))
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline()
                                .filename(media.fileName(), StandardCharsets.UTF_8)
                                .build()
                                .toString()
                )
                .body(new FileSystemResource(media.path()));
    }

    /** The timed transcript (one entry per sentence), for the transcript viewer. */
    @GetMapping("/{documentId}/transcript")
    public TranscriptResponse transcript(@PathVariable String documentId) {

        return ingestionService.getTranscript(documentId, currentUser.id());
    }
}