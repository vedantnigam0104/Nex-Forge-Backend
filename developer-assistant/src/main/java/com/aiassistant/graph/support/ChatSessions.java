package com.aiassistant.graph.support;

import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Per-conversation coordination, scoped by user AND chat id so two users
 * who happen to use the same chat id never share state.
 *
 * - Only one reply is generated at a time for a conversation.
 * - Clearing a conversation (Stop, Regenerate, Delete) increases an "epoch".
 *   A reply that was started before the clear is not saved afterwards.
 */
@Component
public class ChatSessions {

    private record Key(String userId, String chatId) {}

    private static final class Session {

        final Object generationLock = new Object();

        final Object commitLock = new Object();

        long epoch;
    }

    private final ConcurrentHashMap<Key, Session> sessions = new ConcurrentHashMap<>();

    /** Runs {@code action} while holding the conversation's generation lock. */
    public <T> T withGenerationLock(String userId, String chatId, Supplier<T> action) {

        synchronized (session(userId, chatId).generationLock) {
            return action.get();
        }
    }

    /** The current epoch, read when a run starts. */
    public long epoch(String userId, String chatId) {

        Session session = session(userId, chatId);

        synchronized (session.commitLock) {
            return session.epoch;
        }
    }

    /**
     * Runs {@code commit} only if the conversation was not cleared since
     * {@code epoch} was read.
     *
     * @return true if the commit ran
     */
    public boolean commitIfCurrent(
            String userId,
            String chatId,
            long epoch,
            Runnable commit) {

        Session session = session(userId, chatId);

        synchronized (session.commitLock) {

            if (session.epoch != epoch) {
                return false;
            }

            commit.run();
            return true;
        }
    }

    /** Clears the conversation and invalidates replies still being generated. */
    public void clear(String userId, String chatId, Runnable clearAction) {

        Session session = session(userId, chatId);

        synchronized (session.commitLock) {
            session.epoch++;
            clearAction.run();
        }
    }

    private Session session(String userId, String chatId) {
        return sessions.computeIfAbsent(new Key(userId, chatId), key -> new Session());
    }
}