package com.aiassistant.service;

import com.aiassistant.dto.AudioStatusResponse;
import com.aiassistant.dto.TranscriptSegmentDto;
import com.aiassistant.dto.TranscriptionResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validates audio uploads and turns them into a clean, timed transcript.
 *
 * Later phases reuse {@link #validate(MultipartFile)},
 * {@link #saveToTempFile(MultipartFile, String)} and
 * {@link #transcribe(Path, String)} when audio is added to the RAG store.
 */
@Service
public class AudioTranscriptionService {

    private static final Logger log =
            LoggerFactory.getLogger(AudioTranscriptionService.class);

    /** File types the app accepts (the Whisper server converts them with ffmpeg). */
    public static final List<String> SUPPORTED_FORMATS = List.of(
            "mp3", "wav", "m4a", "aac", "ogg", "opus", "flac", "webm", "mp4"
    );

    private static final Set<String> ALLOWED_EXTENSIONS =
            Set.copyOf(SUPPORTED_FORMATS);

    private static final int MAX_FILE_NAME_LENGTH = 255;

    /*
     * Whisper marks silence and sounds with notes such as [BLANK_AUDIO],
     * (music) or *applause*. They are not speech and only add noise to search.
     */
    private static final Pattern NON_SPEECH = Pattern.compile(
            "^(\\[[^\\]]{1,40}\\]|\\([^)]{1,40}\\)|\\*[^*]{1,40}\\*|[\\u266A\\s]+)$"
    );

    private final WhisperClient whisperClient;

    private final int maxFileMb;

    public AudioTranscriptionService(
            WhisperClient whisperClient,
            @Value("${app.audio.max-file-mb:100}") int maxFileMb) {

        this.whisperClient = whisperClient;
        this.maxFileMb = maxFileMb;
    }

    public static boolean isVideoExtension(String extension) {
        return false;
    }

    // =========================================================
    // STATUS
    // =========================================================

    public AudioStatusResponse status() {

        boolean enabled = whisperClient.isEnabled();
        boolean online = enabled && whisperClient.isOnline();

        String message = null;

        if (!enabled) {
            message = "Audio transcription is turned off "
                    + "(app.whisper.enabled=false).";
        } else if (!online) {
            message = "The speech engine is not running. "
                    + "Start whisper-server to use audio.";
        }

        return new AudioStatusResponse(
                enabled,
                online,
                whisperClient.getLanguage(),
                maxFileMb,
                SUPPORTED_FORMATS,
                message
        );
    }

    // =========================================================
    // UPLOAD CHECKS
    // =========================================================

    /**
     * Checks an upload and returns its lower-case file extension.
     */
    public String validate(MultipartFile file) {

        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Please upload an audio file"
            );
        }

        long maxBytes = maxFileMb * 1024L * 1024L;

        if (file.getSize() > maxBytes) {
            throw new ResponseStatusException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "Audio file cannot exceed " + maxFileMb + " MB"
            );
        }

        String fileName = safeFileName(file.getOriginalFilename());

        if (fileName.length() > MAX_FILE_NAME_LENGTH) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "File name cannot be longer than "
                            + MAX_FILE_NAME_LENGTH + " characters"
            );
        }

        int dot = fileName.lastIndexOf('.');

        String extension = dot < 0
                ? ""
                : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);

        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new ResponseStatusException(
                    HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Unsupported audio type. Use one of: "
                            + String.join(", ", SUPPORTED_FORMATS)
            );
        }

        if (!hasAudioSignature(file)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Uploaded file is not a valid audio file"
            );
        }

        return extension;
    }

    /** The upload's file name without any folders the client put in it. */
    public String safeFileName(String originalFileName) {

        if (originalFileName == null || originalFileName.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Filename is required"
            );
        }

        String normalized = originalFileName.replace('\\', '/');

        return normalized.substring(normalized.lastIndexOf('/') + 1);
    }

    /**
     * Copies the upload to a temporary file. The caller must delete it.
     * The name is generated, so nothing the client sent ends up in a path.
     */
    public Path saveToTempFile(MultipartFile file, String extension) {

        try {

            Path temp = Files.createTempFile("nexforge-audio-", "." + extension);

            try (InputStream in = file.getInputStream()) {
                Files.copy(in, temp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }

            return temp;

        } catch (IOException ex) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to process the uploaded audio file",
                    ex
            );
        }
    }

    // =========================================================
    // TRANSCRIPTION
    // =========================================================

    /** Validates the upload, transcribes it and cleans up. */
    public TranscriptionResponse transcribeUpload(MultipartFile file) {

        String extension = validate(file);

        String displayName = safeFileName(file.getOriginalFilename());

        Path temp = saveToTempFile(file, extension);

        try {

            return transcribe(temp, displayName);

        } finally {

            try {
                Files.deleteIfExists(temp);
            } catch (IOException ex) {
                log.warn("Could not delete temp file {}", temp);
            }
        }
    }

    /**
     * Runs Whisper on a file and returns a cleaned transcript:
     * trimmed text, no silence or sound-effect notes, no empty segments.
     */
    public TranscriptionResponse transcribe(Path audioFile, String displayName) {

        WhisperClient.Result raw = whisperClient.transcribe(audioFile);

        List<TranscriptSegmentDto> segments = new ArrayList<>();

        for (WhisperClient.Segment segment : raw.segments()) {

            String text = segment.text().strip();

            if (text.isEmpty() || NON_SPEECH.matcher(text).matches()) {
                continue;
            }

            segments.add(new TranscriptSegmentDto(
                    segment.start(),
                    Math.max(segment.start(), segment.end()),
                    text
            ));
        }

        // Older servers answer with plain text only: keep it as one segment.
        if (segments.isEmpty()) {

            String text = raw.text().strip();

            if (!text.isEmpty() && !NON_SPEECH.matcher(text).matches()) {
                segments.add(new TranscriptSegmentDto(
                        0.0,
                        raw.durationSeconds(),
                        text
                ));
            }
        }

        if (segments.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "No speech was found in this recording"
            );
        }

        StringBuilder fullText = new StringBuilder();

        for (TranscriptSegmentDto segment : segments) {

            if (!fullText.isEmpty()) {
                fullText.append(' ');
            }

            fullText.append(segment.text());
        }

        double duration = Math.max(
                raw.durationSeconds(),
                segments.get(segments.size() - 1).endSeconds()
        );

        return new TranscriptionResponse(
                displayName,
                raw.language(),
                duration,
                segments.size(),
                fullText.length(),
                fullText.toString(),
                List.copyOf(segments)
        );
    }

    // =========================================================
    // HELPERS
    // =========================================================

    /*
     * Recognises the first bytes of the common audio containers, so a
     * renamed text file or executable is rejected before it reaches ffmpeg.
     */
    private boolean hasAudioSignature(MultipartFile file) {

        byte[] head = new byte[16];

        int read;

        try (InputStream in = file.getInputStream()) {
            read = in.readNBytes(head, 0, head.length);
        } catch (IOException ex) {
            return false;
        }

        if (read < 4) {
            return false;
        }

        // MP3 with an ID3 tag
        if (head[0] == 'I' && head[1] == 'D' && head[2] == '3') {
            return true;
        }

        // MP3 or AAC (ADTS) frame sync
        if ((head[0] & 0xFF) == 0xFF && (head[1] & 0xE0) == 0xE0) {
            return true;
        }

        // WAV
        if (head[0] == 'R' && head[1] == 'I' && head[2] == 'F' && head[3] == 'F') {
            return true;
        }

        // OGG / Opus
        if (head[0] == 'O' && head[1] == 'g' && head[2] == 'g' && head[3] == 'S') {
            return true;
        }

        // FLAC
        if (head[0] == 'f' && head[1] == 'L' && head[2] == 'a' && head[3] == 'C') {
            return true;
        }

        // WebM / Matroska (EBML header)
        if ((head[0] & 0xFF) == 0x1A && (head[1] & 0xFF) == 0x45
                && (head[2] & 0xFF) == 0xDF && (head[3] & 0xFF) == 0xA3) {
            return true;
        }

        // M4A / MP4 ("ftyp" box)
        return read >= 8
                && head[4] == 'f' && head[5] == 't'
                && head[6] == 'y' && head[7] == 'p';
    }
}