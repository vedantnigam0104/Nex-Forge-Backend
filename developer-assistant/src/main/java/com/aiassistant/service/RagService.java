
package com.aiassistant.service;

import com.aiassistant.dto.DocumentSearchResultDto;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class RagService {

    private final InMemoryVectorStore vectorStore;

    public RagService(InMemoryVectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    public String retrieveContext(String question, int topK) {

        List<DocumentSearchResultDto> results =
                vectorStore.search(question, topK);

        if (results.isEmpty()) {
            return "";
        }

        StringBuilder context = new StringBuilder();

        for (DocumentSearchResultDto result : results) {

            context.append("\n--- Retrieved Document Chunk ---\n");
            context.append("Source: ")
                    .append(result.fileName())
                    .append("\n");

            context.append("Chunk Index: ")
                    .append(result.chunkIndex())
                    .append("\n");

            context.append("Content:\n")
                    .append(result.text())
                    .append("\n");
        }

        return context.toString();
    }
}
