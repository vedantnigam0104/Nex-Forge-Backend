package com.aiassistant.service;

import com.aiassistant.dto.TranscriptSegmentDto;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Turns a transcript into text and back, one segment per line:
 *
 *     start TAB end TAB speaker TAB text
 *
 * Times are seconds, the speaker is a number or empty, and tabs and line
 * breaks inside the text are replaced by spaces. Plain text keeps this
 * independent of any JSON library.
 */
public final class TranscriptCodec {

    private TranscriptCodec() {
    }

    public static String encode(List<TranscriptSegmentDto> segments) {

        StringBuilder out = new StringBuilder();

        for (TranscriptSegmentDto segment : segments) {

            out.append(String.format(Locale.ROOT, "%.2f", segment.startSeconds()))
                    .append('\t')
                    .append(String.format(Locale.ROOT, "%.2f", segment.endSeconds()))
                    .append('\t')
                    .append(segment.speaker() == null ? "" : segment.speaker())
                    .append('\t')
                    .append(clean(segment.text()))
                    .append('\n');
        }

        return out.toString();
    }

    public static List<TranscriptSegmentDto> decode(String content) {

        List<TranscriptSegmentDto> segments = new ArrayList<>();

        if (content == null) {
            return segments;
        }

        for (String line : content.split("\n")) {

            if (line.isBlank()) {
                continue;
            }

            String[] parts = line.split("\t", 4);

            if (parts.length < 4) {
                continue;
            }

            try {

                segments.add(new TranscriptSegmentDto(
                        Double.parseDouble(parts[0]),
                        Double.parseDouble(parts[1]),
                        parts[3],
                        parts[2].isEmpty() ? null : Integer.valueOf(parts[2])
                ));

            } catch (NumberFormatException ex) {
                // A damaged line is skipped rather than losing the whole transcript.
            }
        }

        return segments;
    }

    /** How many different speakers the transcript names (0 when it has no labels). */
    public static int speakerCount(List<TranscriptSegmentDto> segments) {

        Set<Integer> speakers = new HashSet<>();

        for (TranscriptSegmentDto segment : segments) {

            if (segment.speaker() != null) {
                speakers.add(segment.speaker());
            }
        }

        return speakers.size();
    }

    private static String clean(String text) {

        return text
                .replace('\t', ' ')
                .replace('\r', ' ')
                .replace('\n', ' ')
                .strip();
    }
}