package com.aiassistant.controller;

import com.aiassistant.auth.CurrentUser;
import com.aiassistant.dto.ApprovalRequestDto;
import com.aiassistant.dto.ChatRequestDto;
import com.aiassistant.dto.ChatResponseDto;
import com.aiassistant.service.ChatService;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final ChatService chatService;

    private final CurrentUser currentUser;

    public ChatController(ChatService chatService, CurrentUser currentUser) {
        this.chatService = chatService;

        this.currentUser = currentUser;
    }


    @PostMapping
    public ChatResponseDto chat(
            @RequestBody ChatRequestDto request) {

        return chatService.chat(
                currentUser.id(),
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
                request.useTools(),
                request.requireApproval()
        );
    }

    /*
     * Answers a PENDING_APPROVAL response: approved=true lets the tools run,
     * approved=false answers without them.
     */
    @PostMapping("/approve")
    public ChatResponseDto approve(
            @RequestBody ApprovalRequestDto request) {

        return chatService.resume(
                currentUser.id(),
                request.threadId(),
                request.approved()
        );
    }

    @DeleteMapping("/{chatId}")
    public String clearChat(@PathVariable String chatId) {

        // Fixed: the arguments were swapped (chatId, userId)
        chatService.clearChat(
                currentUser.id(),
                chatId
        );

        return "Conversation cleared successfully";
    }
}