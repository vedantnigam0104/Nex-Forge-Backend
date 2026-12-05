package com.aiassistant.controller;

import com.aiassistant.auth.CurrentUser;
import com.aiassistant.dto.ConversationResponse;
import com.aiassistant.entity.ConversationEntity;
import com.aiassistant.repository.ConversationRepository;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/conversations")
public class ConversationController {

    private final ConversationRepository repository;
    private final CurrentUser currentUser;

    public ConversationController(
            ConversationRepository repository,
            CurrentUser currentUser) {

        this.repository = repository;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<ConversationResponse> list() {

        return repository
                .findAllByOwner_IdOrderByUpdatedAtDesc(
                        currentUser.id()
                )
                .stream()
                .map(c -> new ConversationResponse(
                        c.getId(),
                        c.getCreatedAt(),
                        c.getUpdatedAt()
                ))
                .toList();
    }
}