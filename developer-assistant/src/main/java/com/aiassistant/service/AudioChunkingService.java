package com.aiassistant.service;

import com.aiassistant.dto.TranscriptSegmentDto;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Groups the timed segments of a transcript into search chunks.
 *
 * It follows the same size and overlap settings as PDF chunking
 * (rag.chunk-size and rag.chunk-overlap), but never cuts a sentence-sized
 * segment in half, so every chunk knows exactly where in the recording it
 * starts and ends. That is what lets an answer say "at 03:12".
 */
@Service
public class AudioChunkingService {

    /** A piece of transcript and where it sits in the recording. */
    public record AudioChunk(
            String text,
            double startSeconds,
            double endSeconds
    ) {
    }

    private final int chunkSize;

    private final int chunkOverlap;

    public AudioChunkingService(
            @Value("${rag.chunk-size:1200}") int chunkSize,
            @Value("${rag.chunk-overlap:200}") int chunkOverlap) {

        this.chunkSize = Math.max(200, chunkSize);

        // The overlap must stay clearly smaller than a chunk.
        this.chunkOverlap = Math.max(0, Math.min(chunkOverlap, this.chunkSize / 2));
    }

    public List<AudioChunk> chunk(List<TranscriptSegmentDto> segments) {

        List<AudioChunk> chunks = new ArrayList<>();

        int count = segments.size();

        int first = 0;

        while (first < count) {

            StringBuilder text = new StringBuilder();

            int next = first;

            // Take whole segments until the chunk is full. A segment that is
            // longer than a chunk on its own still becomes a chunk.
            while (next < count) {

                String piece = segments.get(next).text();

                int added = text.isEmpty()
                        ? piece.length()
                        : text.length() + 1 + piece.length();

                if (!text.isEmpty() && added > chunkSize) {
                    break;
                }

                if (!text.isEmpty()) {
                    text.append(' ');
                }

                text.append(piece);

                next++;
            }

            chunks.add(new AudioChunk(
                    text.toString(),
                    segments.get(first).startSeconds(),
                    segments.get(next - 1).endSeconds()
            ));

            if (next >= count) {
                break;
            }

            // Start the next chunk a little earlier, so a sentence that
            // falls on the border is found by both chunks.
            int restart = next;

            int overlapChars = 0;

            while (restart - 1 > first) {

                int length = segments.get(restart - 1).text().length() + 1;

                if (overlapChars + length > chunkOverlap) {
                    break;
                }

                overlapChars += length;

                restart--;
            }

            first = restart;
        }

        return chunks;
    }
}