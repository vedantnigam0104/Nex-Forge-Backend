package com.aiassistant.controller;

import com.aiassistant.dto.ToolInfoDto;
import com.aiassistant.tool.ToolRegistry;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Lists the tools the assistant can use. Tools are called by the assistant
 * itself through POST /api/chat; there is no separate endpoint to run them.
 */
@RestController
@RequestMapping("/api/tools")
public class ToolController {

    private final ToolRegistry toolRegistry;

    public ToolController(ToolRegistry toolRegistry) {
        this.toolRegistry = toolRegistry;
    }

    @GetMapping
    public List<ToolInfoDto> listTools() {
        return toolRegistry.catalog();
    }
}