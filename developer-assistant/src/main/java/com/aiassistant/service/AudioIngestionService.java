package com.aiassistant.service;

import com.aiassistant.dto.AudioUploadResponse;
import com.aiassistant.dto.DocumentStatusResponse;
import com.aiassistant.dto.TranscriptResponse;
import com.aiassistant.dto.TranscriptSegmentDto;
import com.aiassistant.dto.TranscriptionResponse;
import com.aiassistant.entity.AudioTranscriptEntity;
import com.aiassistant.entity.DocumentEntity;
import com.aiassistant.enums.DocumentStatus;
import com.aiassistant.repository.AudioTranscriptRepository;
import com.aiassistant.repository.DocumentChunkRepository;
import com.aiassistant.repository.DocumentRepository;

import dev.langchain4j.data.segment.TextSegment;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Adds a recording to the same RAG store the PDFs use:
 *
 *   upload -> (background) Whisper transcript -> timed chunks
 *          -> embeddings -> documents + document_chunks tables
 *
 * The upload request returns right away with status PROCESSING. The
 * frontend polls {@link #getStatus} until the document is READY.
 */
@Service
public class AudioIngestionService {

    private static final Logger log =
            LoggerFactory.getLogger(AudioIngestionService.class);

    private static final int EMBEDDING_BATCH_SIZE = 32;

    private static final String STAGE_QUEUED = "QUEUED";
    private static final String STAGE_TRANSCRIBING = "TRANSCRIBING";
    private static final String STAGE_INDEXING = "INDEXING";

    private final AudioTranscriptionService transcriptionService;
    private final WhisperClient whisperClient;
    private final AudioChunkingService chunkingService;
    private final EmbeddingService embeddingService;
    private final AudioDocumentWriter writer;
    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository chunkRepository;
    private final int maxPendingPerUser;
    private final MediaStorageService mediaStorage;
    private final AudioTranscriptRepository transcriptRepository;
    private final long maxStoredBytesPerUser;

    /*
     * One recording is processed at a time: Whisper already uses every CPU
     * core, so parallel jobs would only slow each other down. Extra uploads
     * wait in a small queue.
     */
    private final ThreadPoolExecutor executor;

    /* What each running job is doing right now (lost on restart, on purpose). */
    private final Map<String, String> stages = new ConcurrentHashMap<>();

    public AudioIngestionService(
            AudioTranscriptionService transcriptionService,
            WhisperClient whisperClient,
            AudioChunkingService chunkingService,
            EmbeddingService embeddingService,
            AudioDocumentWriter writer,
            DocumentRepository documentRepository,
            DocumentChunkRepository chunkRepository,
            @Value("${app.audio.queue-capacity:10}") int queueCapacity,
            @Value("${app.audio.max-pending-per-user:3}") int maxPendingPerUser,
            MediaStorageService mediaStorage,
            AudioTranscriptRepository transcriptRepository,
            @Value("${app.audio.max-stored-mb-per-user:2048}") long maxStoredMbPerUser) {

        this.transcriptionService = transcriptionService;
        this.whisperClient = whisperClient;
        this.chunkingService = chunkingService;
        this.embeddingService = embeddingService;
        this.writer = writer;
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.maxPendingPerUser = Math.max(1, maxPendingPerUser);
        this.mediaStorage = mediaStorage;
        this.transcriptRepository = transcriptRepository;
        this.maxStoredBytesPerUser = Math.max(1, maxStoredMbPerUser) * 1024L * 1024L;

        this.executor = new ThreadPoolExecutor(
                1,
                1,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(Math.max(1, queueCapacity)),
                runnable -> {
                    Thread thread = new Thread(runnable, "audio-ingest");
                    thread.setDaemon(true);
                    return thread;
                }
        );
    }

    @EventListener(ApplicationReadyEvent.class)
    public void failInterruptedJobs() {

        deleteStaleTempFiles();

        AudioDocumentWriter.InterruptedJobs interrupted = writer.failInterrupted();

        // Their files will never be used: free the disk space.
        interrupted.storedFiles().forEach(mediaStorage::delete);

        if (interrupted.count() > 0) {
            log.warn(
                    "Marked {} unfinished audio upload(s) as failed after restart",
                    interrupted.count()
            );
        }
    }

    /*
     * A crash or restart can leave the temporary copy of a recording
     * (up to 100 MB each) behind. Nothing is running yet at this point,
     * so every such file is stale.
     */
    private void deleteStaleTempFiles() {

        Path tempDir = Path.of(System.getProperty("java.io.tmpdir"));

        int deleted = 0;

        try (DirectoryStream<Path> stale =
                     Files.newDirectoryStream(tempDir, "nexforge-audio-*")) {

            for (Path file : stale) {

                try {

                    if (Files.isRegularFile(file) && Files.deleteIfExists(file)) {
                        deleted++;
                    }

                } catch (IOException ex) {
                    log.warn("Could not delete old temp file {}", file);
                }
            }

        } catch (IOException | RuntimeException ex) {

            log.warn("Could not scan for old audio temp files: {}", ex.getMessage());
        }

        if (deleted > 0) {
            log.info("Deleted {} leftover audio temp file(s)", deleted);
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    // =========================================================
    // UPLOAD
    // =========================================================

    /** Accepts a recording and starts processing it in the background. */
    public AudioUploadResponse start(MultipartFile file, String userId) {

        if (!whisperClient.isEnabled()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Audio transcription is turned off on this server"
            );
        }

        String extension = transcriptionService.validate(file);

        String fileName = transcriptionService.safeFileName(
                file.getOriginalFilename()
        );

        // Fail now, not minutes later, if the speech engine is not running.
        if (!whisperClient.isOnline()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "The speech engine is not running. "
                            + "Start whisper-server and try again."
            );
        }

        // One user should not fill the whole queue.
        long pending = documentRepository.countByOwner_IdAndStatus(
                userId,
                DocumentStatus.PROCESSING
        );

        if (pending >= maxPendingPerUser) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "You already have " + pending + " recordings being "
                            + "processed. Wait for one to finish."
            );
        }

        // Each user may keep a limited amount of media on this computer.
        long usedBytes = documentRepository.sumMediaBytesByOwner(userId);

        if (usedBytes + file.getSize() > maxStoredBytesPerUser) {
            throw new ResponseStatusException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "Your stored recordings already use "
                            + (usedBytes / (1024 * 1024)) + " MB of the "
                            + (maxStoredBytesPerUser / (1024 * 1024))
                            + " MB allowed. Delete some recordings and try again."
            );
        }

        String documentId = UUID.randomUUID().toString();

        // The original is kept (on disk, not in the database) so it can be played back.
        String storedFileName = mediaStorage.storedName(documentId, extension);

        Path audioFile = mediaStorage.store(file, documentId, extension);

        try {
            writer.createPending(
                    documentId,
                    userId,
                    fileName,
                    storedFileName,
                    file.getSize(),
                    AudioTranscriptionService.isVideoExtension(extension)
            );
        } catch (RuntimeException ex) {
            mediaStorage.delete(storedFileName);
            throw ex;
        }

        stages.put(documentId, STAGE_QUEUED);

        try {

            executor.execute(() -> process(documentId, audioFile, fileName, storedFileName));

        } catch (RejectedExecutionException ex) {

            stages.remove(documentId);
            mediaStorage.delete(storedFileName);
            writer.discard(documentId);

            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Too many recordings are waiting. Try again in a few minutes."
            );
        }

        return new AudioUploadResponse(
                documentId,
                fileName,
                DocumentStatus.PROCESSING.name(),
                "Audio received. Transcribing in the background."
        );
    }

    // =========================================================
    // STATUS
    // =========================================================

    public DocumentStatusResponse getStatus(String documentId, String userId) {

        DocumentEntity document = documentRepository
                .findByIdAndOwner_Id(documentId, userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Document not found"
                ));

        DocumentStatus status = document.getStatus();

        String stage = status == DocumentStatus.PROCESSING
                ? stages.getOrDefault(documentId, STAGE_QUEUED)
                : null;

        long chunkCount = status == DocumentStatus.READY
                ? chunkRepository.countByDocument_Id(documentId)
                : 0L;

        return new DocumentStatusResponse(
                document.getId(),
                document.getFileName(),
                document.getSourceType().name(),
                status.name(),
                stage,
                document.getDurationSeconds(),
                document.getCharacterCount(),
                chunkCount,
                document.getErrorMessage(),
                document.hasVideo(),
                mediaStorage.exists(document.getStoredFileName())
        );
    }

    // =========================================================
    // PLAYBACK AND TRANSCRIPT
    // =========================================================

    /** A stored original, ready to be sent to the browser. */
    public record MediaFile(Path path, String contentType, String fileName) {
    }

    public MediaFile openMedia(String documentId, String userId) {

        DocumentEntity document = findOwned(documentId, userId);

        String storedFileName = document.getStoredFileName();

        if (!mediaStorage.exists(storedFileName)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "The original file was not kept for this recording"
            );
        }

        return new MediaFile(
                mediaStorage.resolve(storedFileName),
                MediaStorageService.contentTypeFor(storedFileName),
                document.getFileName()
        );
    }

    /** The timed transcript, one entry per sentence. */
    public TranscriptResponse getTranscript(String documentId, String userId) {

        DocumentEntity document = findOwned(documentId, userId);

        AudioTranscriptEntity stored = transcriptRepository
                .findById(documentId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "No timed transcript is stored for this recording"
                ));

        List<TranscriptSegmentDto> segments =
                TranscriptCodec.decode(stored.getContent());

        double lastEnd = segments.isEmpty()
                ? 0.0
                : segments.get(segments.size() - 1).endSeconds();

        double duration = document.getDurationSeconds() != null
                ? document.getDurationSeconds()
                : lastEnd;

        return new TranscriptResponse(
                document.getId(),
                document.getFileName(),
                duration,
                document.hasVideo(),
                mediaStorage.exists(document.getStoredFileName()),
                TranscriptCodec.speakerCount(segments),
                segments
        );
    }

    private DocumentEntity findOwned(String documentId, String userId) {

        return documentRepository
                .findByIdAndOwner_Id(documentId, userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Document not found"
                ));
    }

    // =========================================================
    // DELETE
    // =========================================================

    /**
     * Deletes a recording and its transcript. If it is still being
     * processed, the background job notices and drops its result.
     */
    public void delete(String documentId, String userId) {

        AudioDocumentWriter.Deleted deleted = writer
                .delete(documentId, userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Document not found"
                ));

        mediaStorage.delete(deleted.storedFileName());

        stages.remove(documentId);
    }

    // =========================================================
    // BACKGROUND JOB
    // =========================================================

    private void process(
            String documentId,
            Path audioFile,
            String fileName,
            String storedFileName) {

        long startedAt = System.currentTimeMillis();

        // The original is only kept when the recording ends up indexed.
        boolean keepFile = false;

        try {

            // Deleted while it waited in the queue: do not spend minutes on it.
            if (!documentRepository.existsById(documentId)) {

                log.info("Audio {} was deleted before it started, skipping", documentId);

                return;
            }

            stages.put(documentId, STAGE_TRANSCRIBING);

            TranscriptionResponse transcript =
                    transcriptionService.transcribe(audioFile, fileName);

            stages.put(documentId, STAGE_INDEXING);

            List<AudioChunkingService.AudioChunk> chunks =
                    chunkingService.chunk(transcript.segments());

            if (chunks.isEmpty()) {
                throw new ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "No speech was found in this recording"
                );
            }

            List<float[]> embeddings = embed(chunks);

            keepFile = writer.complete(
                    documentId,
                    transcript.durationSeconds(),
                    transcript.characterCount(),
                    chunks,
                    embeddings,
                    transcript.segments()
            );

            log.info(
                    "Audio {} indexed: {} chunks, {}s of audio, {} ms",
                    documentId,
                    chunks.size(),
                    String.format("%.0f", transcript.durationSeconds()),
                    System.currentTimeMillis() - startedAt
            );

        } catch (ResponseStatusException ex) {

            log.warn("Audio {} failed: {}", documentId, ex.getReason());

            markFailed(documentId, ex.getReason());

        } catch (Exception ex) {

            log.error("Audio {} failed unexpectedly", documentId, ex);

            markFailed(
                    documentId,
                    "Processing failed. Please try again."
            );

        } finally {

            stages.remove(documentId);

            // Failed, empty or deleted meanwhile: the file is no use to anyone.
            if (!keepFile) {
                mediaStorage.delete(storedFileName);
            }
        }
    }

    /** Embeds the chunks a few at a time so Ollama never gets a huge request. */
    private List<float[]> embed(List<AudioChunkingService.AudioChunk> chunks) {

        List<float[]> embeddings = new ArrayList<>(chunks.size());

        for (int from = 0; from < chunks.size(); from += EMBEDDING_BATCH_SIZE) {

            int to = Math.min(from + EMBEDDING_BATCH_SIZE, chunks.size());

            List<TextSegment> batch = new ArrayList<>(to - from);

            for (AudioChunkingService.AudioChunk chunk : chunks.subList(from, to)) {
                batch.add(TextSegment.from(chunk.text()));
            }

            embeddings.addAll(embeddingService.generateEmbeddings(batch));
        }

        return embeddings;
    }

    private void markFailed(String documentId, String reason) {

        try {
            writer.fail(documentId, reason);
        } catch (RuntimeException ex) {
            log.error("Could not mark audio {} as failed", documentId, ex);
        }
    }

    private void deleteQuietly(Path file) {

        try {
            Files.deleteIfExists(file);
        } catch (IOException ex) {
            log.warn("Could not delete temp file {}", file);
        }
    }
}