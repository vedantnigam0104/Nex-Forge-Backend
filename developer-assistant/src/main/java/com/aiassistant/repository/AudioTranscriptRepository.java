package com.aiassistant.repository;

import com.aiassistant.entity.AudioTranscriptEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AudioTranscriptRepository
        extends JpaRepository<AudioTranscriptEntity, String> {
}