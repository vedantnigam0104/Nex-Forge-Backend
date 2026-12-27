package com.aiassistant.service;

import com.aiassistant.entity.DocumentChunkEntity;
import com.aiassistant.entity.DocumentEntity;
import com.aiassistant.entity.UserEntity;
import com.aiassistant.enums.DocumentStatus;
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

    public AudioDocumentWriter(
            UserRepository userRepository,
            DocumentRepository documentRepository,
            DocumentChunkRepository chunkRepository) {

        this.userRepository = userRepository;
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
    }

    /** Creates the document row the user's upload will fill in later. */
    @Transactional
    public void createPending(String documentId, String userId, String fileName) {

        UserEntity owner = userRepository
                .findByIdAndEnabledTrue(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "User account is unavailable"
                ));

        documentRepository.save(
                DocumentEntity.pendingAudio(documentId, owner, fileName)
        );
    }

    /** Stores the chunks and flips the document to READY in one transaction. */
    @Transactional
    public void complete(
            String documentId,
            double durationSeconds,
            int characterCount,
            List<AudioChunkingService.AudioChunk> chunks,
            List<float[]> embeddings) {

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

            return;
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

        document.markReady(durationSeconds, characterCount);

        documentRepository.save(document);
    }

    @Transactional
    public void fail(String documentId, String message) {

        documentRepository.findById(documentId).ifPresent(document -> {

            document.markFailed(trim(message));

            documentRepository.save(document);
        });
    }

    /**
     * Deletes a user's recording with all of its chunks.
     *
     * @return false when the user has no such document
     */
    @Transactional
    public boolean delete(String documentId, String userId) {

        DocumentEntity document = documentRepository
                .findByIdAndOwner_Id(documentId, userId)
                .orElse(null);

        if (document == null) {
            return false;
        }

        chunkRepository.deleteAllByDocumentId(documentId);

        documentRepository.delete(document);

        return true;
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
    public int failInterrupted() {

        List<DocumentEntity> stuck =
                documentRepository.findAllByStatus(DocumentStatus.PROCESSING);

        for (DocumentEntity document : stuck) {

            document.markFailed(
                    "Processing was interrupted when the server restarted. "
                            + "Please upload the recording again."
            );
        }

        documentRepository.saveAll(stuck);

        return stuck.size();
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