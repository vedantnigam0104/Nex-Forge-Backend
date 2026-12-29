package com.aiassistant.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * The timed transcript of a recording: one line per sentence-sized segment
 * (start, end, speaker, text), kept so the transcript viewer can show every
 * sentence at its exact time and jump the player to it.
 *
 * It sits in its own table because the document row is read often and a long
 * transcript is not needed there. See {@link com.aiassistant.service.TranscriptCodec}
 * for the line format.
 */
@Entity
@Table(name = "audio_transcripts")
public class AudioTranscriptEntity {

    @Id
    @Column(name = "document_id", length = 36)
    private String documentId;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "speaker_count")
    private Integer speakerCount;

    protected AudioTranscriptEntity() {}

    public AudioTranscriptEntity(
            String documentId,
            String content,
            Integer speakerCount) {

        this.documentId = documentId;
        this.content = content;
        this.speakerCount = speakerCount;
    }

    public String getDocumentId() {
        return documentId;
    }

    public String getContent() {
        return content;
    }

    public Integer getSpeakerCount() {
        return speakerCount;
    }
}