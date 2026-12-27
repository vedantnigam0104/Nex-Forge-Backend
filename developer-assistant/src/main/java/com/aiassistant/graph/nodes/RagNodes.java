package com.aiassistant.graph.nodes;

import com.aiassistant.graph.AgentOutput;
import com.aiassistant.graph.AssistantState;
import com.aiassistant.graph.BaseNode;
import com.aiassistant.graph.NodeIds;
import com.aiassistant.graph.ToolCallInfo;
import com.aiassistant.graph.support.LlmGateway;
import com.aiassistant.graph.support.PromptComposer;
import com.aiassistant.graph.support.QuerySplitter;
import com.aiassistant.service.RagService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Nodes for questions about the user's PDFs and audio recordings.
 */
public final class RagNodes {

    private RagNodes() {
    }

    /** Questions about the document as a whole. */
    private static final Pattern OVERVIEW_PATTERN = Pattern.compile(
            "\\b(summar\\w*|overview|tl;?dr|key points|main points|"
                    + "(what is|what's|about|describe|explain|tell me about)"
                    + "\\s+(this|the|my|that)\\s+"
                    + "(pdf|document|file|paper|report|recording|audio|"
                    + "transcript|meeting|lecture|podcast|interview|"
                    + "voice note|voice memo)|"
                    + "what (was|were) (discussed|covered|said)|"
                    + "what did (they|he|she|we|the speakers?) "
                    + "(talk|say|discuss|cover))\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final String CHUNK_MARKER = "--- Retrieved Document Chunk ---";

    /**
     * Phase 2 and 3: fetches the PDF excerpts with the existing RagService.
     * Retrieval runs before memory is touched, as it always did.
     */
    @Component
    public static class RetrieveNode extends BaseNode {

        private static final Logger log = LoggerFactory.getLogger(RetrieveNode.class);

        private final RagService ragService;

        public RetrieveNode(RagService ragService) {
            this.ragService = ragService;
        }

        @Override
        public String id() {
            return NodeIds.RETRIEVE;
        }

        @Override
        protected void run(AssistantState state, Map<String, Object> out) {

            boolean overview = OVERVIEW_PATTERN.matcher(state.message()).find();

            List<String> documentIds = state.documentIds();

            String context = overview
                    ? ragService.retrieveOverviewContext(documentIds, state.userId())
                    : ragService.retrieveContext(
                    state.message(), 5, documentIds, state.userId());

            log.info("RAG: userId={}, mode={}, documents={}, contextChars={}",
                    state.userId(),
                    overview ? "overview" : "semantic",
                    documentIds.isEmpty() ? "all" : documentIds.size(),
                    context.length());

            out.put(AssistantState.RAG_CONTEXT, context);
            out.put(AssistantState.RAG_MODE, overview ? "overview" : "semantic");
        }
    }

    /** Nothing relevant in the documents: answer without calling a model. */
    @Component
    public static class EmptyRagNode extends BaseNode {

        private final RagService ragService;

        public EmptyRagNode(RagService ragService) {
            this.ragService = ragService;
        }

        @Override
        public String id() {
            return NodeIds.EMPTY_RAG;
        }

        @Override
        protected void run(AssistantState state, Map<String, Object> out) {

            // A recording that is still being transcribed has no text yet.
            String notice = ragService.unavailableDocumentsNotice(
                    state.documentIds(), state.userId());

            out.put(AssistantState.REPLY, notice != null
                    ? notice
                    : "I couldn't find information about this in the "
                    + "uploaded PDF or recording. Try rephrasing the "
                    + "question, or ask for a summary.");
            out.put(AssistantState.AGENT, "NONE");
            out.put(AssistantState.SAVE_REPLY, false);
            out.put(AssistantState.STATUS, AssistantState.STATUS_COMPLETED);
        }
    }

    /**
     * Phase 5, RAG Research Agent: a question that asks several things gets
     * one extra search per part, the excerpts are merged, and the answer
     * must cover each part and cite its source.
     */
    @Component
    public static class ResearcherAgentNode extends BaseNode {

        private static final Logger log =
                LoggerFactory.getLogger(ResearcherAgentNode.class);

        private static final String RESEARCH_INSTRUCTIONS = """
                RESEARCH MODE:

                - The question may ask several things. Answer each part
                  separately under a short heading.
                - Cite the source after each claim as (file name, page N)
                  for a PDF or (file name, mm:ss) for a recording, when the
                  excerpt gives them.
                - If one part is not covered by the excerpts, say so for
                  that part instead of guessing.
                """;

        private final RagService ragService;

        private final LlmGateway gateway;

        private final PromptComposer composer;

        private final int maxContextChars;

        public ResearcherAgentNode(
                RagService ragService,
                LlmGateway gateway,
                PromptComposer composer,
                @Value("${graph.research.max-context-chars:5000}") int maxContextChars) {

            this.ragService = ragService;
            this.gateway = gateway;
            this.composer = composer;
            this.maxContextChars = maxContextChars;
        }

        @Override
        public String id() {
            return NodeIds.RESEARCHER_AGENT;
        }

        @Override
        protected void run(AssistantState state, Map<String, Object> out) {

            String context = state.ragContext();

            // A summary already holds a sample of the whole document
            if (!"overview".equals(state.ragMode())) {

                List<String> subQueries = QuerySplitter.split(state.message());

                if (!subQueries.isEmpty()) {
                    context = merge(state, context, subQueries);
                    log.info("Research agent searched {} sub-queries, "
                            + "contextChars={}", subQueries.size(), context.length());
                }
            }

            String roleId = state.role() == null ? "general-developer" : state.role();

            String system = composer.systemPrompt(roleId, state, RESEARCH_INSTRUCTIONS);
            String user = composer.userContent(state, context, "");

            String text = gateway.generate(system, state.memory(), user);

            ArrayList<AgentOutput> outputs = new ArrayList<>();
            outputs.add(new AgentOutput("RESEARCHER", text));

            out.put(AssistantState.RAG_CONTEXT, context);
            out.put(AssistantState.REPLY, text);
            out.put(AssistantState.AGENT, "RESEARCHER");
            out.put(AssistantState.PRODUCER, NodeIds.RESEARCHER_AGENT);
            out.put(AssistantState.AGENT_OUTPUTS, outputs);
            out.put(AssistantState.TOOL_CALLS, new ArrayList<ToolCallInfo>());
        }

        private String merge(
                AssistantState state,
                String base,
                List<String> subQueries) {

            Set<String> blocks = new LinkedHashSet<>(split(base));

            for (String query : subQueries) {
                blocks.addAll(split(ragService.retrieveContext(
                        query, 3, state.documentIds(), state.userId())));
            }

            StringBuilder merged = new StringBuilder();

            for (String block : blocks) {

                String entry = "\n" + CHUNK_MARKER + "\n" + block + "\n";

                if (merged.length() + entry.length() > maxContextChars
                        && merged.length() > 0) {
                    break;
                }

                merged.append(entry);
            }

            return merged.toString();
        }

        private List<String> split(String context) {

            List<String> blocks = new ArrayList<>();

            if (context == null) {
                return blocks;
            }

            for (String part : context.split(Pattern.quote(CHUNK_MARKER))) {

                String trimmed = part.trim();

                if (!trimmed.isEmpty()) {
                    blocks.add(trimmed);
                }
            }

            return blocks;
        }
    }
}