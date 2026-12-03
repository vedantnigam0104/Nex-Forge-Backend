package com.aiassistant.tool;

import com.aiassistant.dto.ToolInfoDto;

import dev.langchain4j.agent.tool.Tool;

import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Knows which bean implements which tool group.
 */
@Component
public class ToolRegistry {

    private final Map<ToolGroup, Object> beans = new EnumMap<>(ToolGroup.class);

    public ToolRegistry(
            MathTool mathTool,
            DateTimeTool dateTimeTool,
            EncodingTool encodingTool,
            JsonTool jsonTool,
            RegexTool regexTool,
            CronTool cronTool,
            NetworkTool networkTool,
            TextTool textTool) {

        beans.put(ToolGroup.MATH, mathTool);
        beans.put(ToolGroup.DATE_TIME, dateTimeTool);
        beans.put(ToolGroup.ENCODING, encodingTool);
        beans.put(ToolGroup.JSON, jsonTool);
        beans.put(ToolGroup.REGEX, regexTool);
        beans.put(ToolGroup.CRON, cronTool);
        beans.put(ToolGroup.NETWORK, networkTool);
        beans.put(ToolGroup.TEXT, textTool);
    }

    // The tool objects for the given groups
    public List<Object> beansFor(Collection<ToolGroup> groups) {

        List<Object> result = new ArrayList<>();

        for (ToolGroup group : groups) {
            Object bean = beans.get(group);

            if (bean != null) {
                result.add(bean);
            }
        }

        return result;
    }

    // Every tool with its description, for GET /api/tools
    public List<ToolInfoDto> catalog() {

        List<ToolInfoDto> tools = new ArrayList<>();

        for (Map.Entry<ToolGroup, Object> entry : beans.entrySet()) {
            for (Method method : entry.getValue().getClass().getDeclaredMethods()) {

                Tool tool = method.getAnnotation(Tool.class);

                if (tool == null) {
                    continue;
                }

                String name = tool.name().isBlank() ? method.getName() : tool.name();

                tools.add(new ToolInfoDto(
                        name,
                        String.join(" ", tool.value()),
                        entry.getKey().name()
                ));
            }
        }

        tools.sort(Comparator.comparing(ToolInfoDto::group)
                .thenComparing(ToolInfoDto::name));

        return tools;
    }
}