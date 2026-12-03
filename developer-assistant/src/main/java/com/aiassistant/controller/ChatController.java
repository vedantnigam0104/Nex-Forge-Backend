package com.aiassistant.controller;

import com.aiassistant.dto.ChatRequestDto;
import com.aiassistant.dto.ChatResponseDto;
import com.aiassistant.service.ChatService;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }


    @PostMapping
    public ChatResponseDto chat(
            @RequestBody ChatRequestDto request) {

        return chatService.chat(
                request.chatId(),
                request.message(),
                request.role(),
                request.programmingLanguage(),
                request.experienceLevel(),
                request.responseStyle(),
                request.memoryEnabled(),
                request.history(),
                request.useRag(),
                request.documentIds(),
                request.useTools()
        );
    }

    @DeleteMapping("/{chatId}")
    public String clearChat(@PathVariable String chatId) {

        chatService.clearChat(chatId);

        return "Conversation cleared successfully";
    }
}
