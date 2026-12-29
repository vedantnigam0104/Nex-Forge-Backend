package com.aiassistant.service;

import com.aiassistant.dto.TranscriptSegmentDto;
import com.aiassistant.entity.AudioTranscriptEntity;
import com.aiassistant.entity.DocumentChunkEntity;
import com.aiassistant.entity.DocumentEntity;
import com.aiassistant.entity.UserEntity;
import com.aiassistant.enums.DocumentStatus;
import com.aiassistant.repository.AudioTranscriptRepository;
import com.aiassistant.repository.DocumentChunkRepository;
import com.aiassistant.repository.DocumentRepository;
import com.aiassistant.repository.UserRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The database side of audio ingestion.
 *
 * Audio is processed on a background thread, so each step is its own short
 * transaction here (a call from another bean goes through Spring's
 * transaction proxy). Nothing in this class knows about Whisper.
 */
@Service
public class AudioDocumentWriter {

    private static final Logger log =
            LoggerFactory.getLogger(AudioDocumentWriter.class);

    private static final int MAX_ERROR_LENGTH = 500;

    private final UserRepository userRepository;
    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository chunkRepository;
    private final AudioTranscriptRepository transcriptRepository;

    /** A deleted recording: the stored file the caller should now remove (may be null). */
    public record Deleted(String storedFileName) {
    }

    /** Recordings cut short by a restart, and the stored files that belonged to them. */
    public record InterruptedJobs(int count, List<String> storedFiles) {
    }

    public AudioDocumentWriter(
            UserRepository userRepository,
            DocumentRepository documentRepository,
            DocumentChunkRepository chunkRepository,
            AudioTranscriptRepository transcriptRepository) {

        this.userRepository = userRepository;
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.transcriptRepository = transcriptRepository;
    }

    /** Creates the document row the user's upload will fill in later. */
    @Transactional
    public void createPending(
            String documentId,
            String userId,
            String fileName,
            String storedFileName,
            long mediaSizeBytes,
            boolean hasVideo) {

        UserEntity owner = userRepository
                .findByIdAndEnabledTrue(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "User account is unavailable"
                ));

        documentRepository.save(
                DocumentEntity.pendingMedia(
                        documentId,
                        owner,
                        fileName,
                        storedFileName,
                        mediaSizeBytes,
                        hasVideo
                )
        );
    }

    /**
     * Stores the chunks and the timed transcript and flips the document to
     * READY, all in one transaction.
     *
     * @return false when the recording was deleted while it was processing
     */
    @Transactional
    public boolean complete(
            String documentId,
            double durationSeconds,
            int characterCount,
            List<AudioChunkingService.AudioChunk> chunks,
            List<float[]> embeddings,
            List<TranscriptSegmentDto> segments) {

        if (chunks.size() != embeddings.size()) {
            throw new IllegalStateException(
                    "Chunk and embedding counts do not match"
            );
        }

        DocumentEntity document = documentRepository
                .findById(documentId)
                .orElse(null);

        if (document == null) {

            // The user deleted the recording while it was being processed.
            log.info(
                    "Audio {} was deleted while processing, dropping its transcript",
                    documentId
            );

            return false;
        }

        List<DocumentChunkEntity> entities = new ArrayList<>(chunks.size());

        for (int i = 0; i < chunks.size(); i++) {

            AudioChunkingService.AudioChunk chunk = chunks.get(i);

            entities.add(new DocumentChunkEntity(
                    document,
                    i,
                    null,
                    chunk.text(),
                    embeddings.get(i),
                    chunk.startSeconds(),
                    chunk.endSeconds()
            ));
        }

        chunkRepository.saveAll(entities);

        transcriptRepository.save(new AudioTranscriptEntity(
                documentId,
                TranscriptCodec.encode(segments),
                TranscriptCodec.speakerCount(segments)
        ));

        document.markReady(durationSeconds, characterCount);

        documentRepository.save(document);

        return true;
    }

    @Transactional
    public void fail(String documentId, String message) {

        documentRepository.findById(documentId).ifPresent(document -> {

            document.markFailed(trim(message));

            documentRepository.save(document);
        });
    }

    /**
     * Deletes a user's recording with its chunks and transcript.
     *
     * @return the stored file to remove, or empty when the user has no such document
     */
    @Transactional
    public Optional<Deleted> delete(String documentId, String userId) {

        DocumentEntity document = documentRepository
                .findByIdAndOwner_Id(documentId, userId)
                .orElse(null);

        if (document == null) {
            return Optional.empty();
        }

        String storedFileName = document.getStoredFileName();

        chunkRepository.deleteAllByDocumentId(documentId);

        transcriptRepository.deleteById(documentId);

        documentRepository.delete(document);

        return Optional.of(new Deleted(storedFileName));
    }

    /** Removes a document that was never started (for example the queue was full). */
    @Transactional
    public void discard(String documentId) {

        documentRepository.deleteById(documentId);
    }

    /**
     * Audio that was still being processed when the server stopped will never
     * finish, so it is marked failed and the user can upload it again.
     */
    @Transactional
    public InterruptedJobs failInterrupted() {

        List<DocumentEntity> stuck =
                documentRepository.findAllByStatus(DocumentStatus.PROCESSING);

        List<String> storedFiles = new ArrayList<>();

        for (DocumentEntity document : stuck) {

            document.markFailed(
                    "Processing was interrupted when the server restarted. "
                            + "Please upload the recording again."
            );

            if (document.getStoredFileName() != null) {
                storedFiles.add(document.getStoredFileName());
            }
        }

        documentRepository.saveAll(stuck);

        return new InterruptedJobs(stuck.size(), storedFiles);
    }

    private String trim(String message) {

        if (message == null || message.isBlank()) {
            return "Processing failed";
        }

        return message.length() <= MAX_ERROR_LENGTH
                ? message
                : message.substring(0, MAX_ERROR_LENGTH);
    }
}