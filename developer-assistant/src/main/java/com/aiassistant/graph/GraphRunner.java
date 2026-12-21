package com.aiassistant.graph;

import org.bsc.langgraph4j.CompileConfig;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.checkpoint.MemorySaver;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

/**
 * Compiles the assistant graph and runs it.
 *
 * It compiles two versions of the same graph:
 * - "standard": no checkpoints, used for almost every request
 * - "with approval": a checkpoint saver and a pause before the approval
 *   gate, used only when a human has to confirm tool use
 */
@Component
public class GraphRunner {

    private static final Logger log = LoggerFactory.getLogger(GraphRunner.class);

    private final CompiledGraph<AssistantState> standard;

    private final CompiledGraph<AssistantState> withApproval;

    public GraphRunner(List<GraphNode> nodes) {

        StateGraph<AssistantState> graph = AssistantGraphBuilder.build(nodes);

        try {
            this.standard = graph.compile();

            // Phase 4: checkpoints (in memory) and a pause before the gate
            this.withApproval = graph.compile(
                    CompileConfig.builder()
                            .checkpointSaver(new MemorySaver())
                            .interruptBefore(NodeIds.APPROVAL_GATE)
                            .build());

        } catch (GraphStateException ex) {
            throw new IllegalStateException("The assistant graph cannot be compiled", ex);
        }
    }

    /** A normal run from start to finish. */
    public AssistantState run(Map<String, Object> input) {

        try {
            return log(standard.invoke(input)
                    .orElseThrow(() -> new IllegalStateException("The graph returned no state")));
        } catch (RuntimeException ex) {
            throw unwrap(ex);
        }
    }

    /**
     * A run that can pause for approval. When it pauses, the returned state
     * has the status PENDING_APPROVAL and the checkpoint is kept under
     * {@code threadId}.
     */
    public AssistantState runWithApproval(String threadId, Map<String, Object> input) {

        try {
            // A paused run may not return a state; the caller then relies on
            // ApprovalService to know that the run is waiting
            return log(withApproval.invoke(input, config(threadId))
                    .orElseGet(() -> new AssistantState(input)));
        } catch (RuntimeException ex) {
            throw unwrap(ex);
        }
    }

    /** Continues a paused run from its checkpoint (no new input). */
    public AssistantState resume(String threadId) {

        try {
            Map<String, Object> noInput = null;

            return log(withApproval.invoke(noInput, config(threadId))
                    .orElseThrow(() -> new IllegalStateException("The graph returned no state")));
        } catch (RuntimeException ex) {
            throw unwrap(ex);
        }
    }

    private RunnableConfig config(String threadId) {
        return RunnableConfig.builder().threadId(threadId).build();
    }

    private AssistantState log(AssistantState state) {
        log.info("Graph finished: status={}, agent={}, path={}",
                state.status(), state.agent(), state.path());
        return state;
    }

    /** The graph wraps node exceptions; the HTTP status must survive. */
    private RuntimeException unwrap(RuntimeException ex) {

        Throwable cause = ex;

        for (int depth = 0; depth < 10 && cause != null; depth++) {

            if (cause instanceof ResponseStatusException status) {
                return status;
            }

            cause = cause.getCause();
        }

        return ex;
    }
}