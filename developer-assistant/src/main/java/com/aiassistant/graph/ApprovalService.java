package com.aiassistant.graph;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers which workflows are waiting for a human decision.
 *
 * Every request belongs to the user who started it: nobody else can
 * approve or reject it.
 */
@Component
public class ApprovalService {

    /** What the controller needs to resume a paused workflow. */
    public record Pending(String chatId, boolean memoryEnabled) {}

    private static final class Entry {

        final String userId;

        final String chatId;

        final boolean memoryEnabled;

        final String message;

        final Instant createdAt;

        Boolean decision;

        Entry(String userId, String chatId, boolean memoryEnabled, String message, Instant createdAt) {
            this.userId = userId;
            this.chatId = chatId;
            this.memoryEnabled = memoryEnabled;
            this.message = message;
            this.createdAt = createdAt;
        }
    }

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    private final Duration timeToLive;

    private final Clock clock;

    @Autowired
    public ApprovalService(
            @Value("${graph.approval-ttl-minutes:30}") long ttlMinutes) {
        this(ttlMinutes, Clock.systemUTC());
    }

    ApprovalService(long ttlMinutes, Clock clock) {
        this.timeToLive = Duration.ofMinutes(ttlMinutes);
        this.clock = clock;
    }

    /** Called when a workflow pauses. */
    public void register(
            String threadId,
            String userId,
            String chatId,
            boolean memoryEnabled,
            String message) {

        purgeExpired();

        entries.put(threadId, new Entry(userId, chatId, memoryEnabled, message, clock.instant()));
    }

    /** The question shown to the user while the workflow waits for an answer. */
    public Optional<String> pendingMessage(String threadId) {

        Entry entry = threadId == null ? null : entries.get(threadId);

        if (entry == null || entry.decision != null || isExpired(entry)) {
            return Optional.empty();
        }

        return Optional.of(entry.message);
    }

    /** Records the user's decision. */
    public Pending decide(String threadId, String userId, boolean approved) {

        Entry entry = threadId == null ? null : entries.get(threadId);

        // Same answer for "unknown" and "belongs to someone else"
        if (entry == null || !entry.userId.equals(userId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Approval request not found");
        }

        if (isExpired(entry)) {
            entries.remove(threadId);
            throw new ResponseStatusException(
                    HttpStatus.GONE, "This approval request has expired");
        }

        synchronized (entry) {
            if (entry.decision != null) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "This request was already answered");
            }

            entry.decision = approved;
        }

        return new Pending(entry.chatId, entry.memoryEnabled);
    }

    /** Called by the graph when it resumes: returns the decision and forgets the request. */
    public Optional<Boolean> consume(String threadId) {

        Entry entry = threadId == null ? null : entries.remove(threadId);

        return entry == null ? Optional.empty() : Optional.ofNullable(entry.decision);
    }

    private boolean isExpired(Entry entry) {
        return entry.createdAt.plus(timeToLive).isBefore(clock.instant());
    }

    private void purgeExpired() {
        entries.values().removeIf(this::isExpired);
    }
}