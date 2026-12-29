package com.aiassistant.service;

import jakarta.annotation.PostConstruct;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

/**
 * Keeps the original audio and video files on this computer, in a plain
 * folder, so they can be played back next to the transcript. No cloud
 * storage is involved, so it costs nothing.
 *
 * Files are named "&lt;document id&gt;.&lt;extension&gt;". The name is built
 * here, never taken from the client, and every path is checked to stay
 * inside the storage folder.
 */
@Service
public class MediaStorageService {

    private static final Logger log =
            LoggerFactory.getLogger(MediaStorageService.class);

    /* A UUID, a dot and a short lower-case extension. */
    private static final Pattern STORED_NAME =
            Pattern.compile("[0-9a-fA-F-]{36}\\.[a-z0-9]{2,5}");

    private final Path root;

    public MediaStorageService(
            @Value("${app.audio.storage-dir:./data/media}") String storageDir) {

        this.root = Path.of(storageDir).toAbsolutePath().normalize();
    }

    @PostConstruct
    void createFolder() {

        try {

            Files.createDirectories(root);

            log.info("Audio and video files are kept in {}", root);

        } catch (IOException ex) {

            throw new IllegalStateException(
                    "Cannot create the media folder " + root
                            + ". Change app.audio.storage-dir.",
                    ex
            );
        }
    }

    /** The name a file is stored under. */
    public String storedName(String documentId, String extension) {

        return documentId + "." + extension;
    }

    /** Saves the upload and returns where it is. */
    public Path store(MultipartFile file, String documentId, String extension) {

        Path target = resolve(storedName(documentId, extension));

        try {

            file.transferTo(target);

            return target;

        } catch (IOException ex) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to store the uploaded file",
                    ex
            );
        }
    }

    /** The path of a stored file. Refuses any name this class did not create. */
    public Path resolve(String storedFileName) {

        if (storedFileName == null
                || !STORED_NAME.matcher(storedFileName).matches()) {

            throw new IllegalArgumentException("Invalid stored file name");
        }

        Path path = root.resolve(storedFileName).normalize();

        if (!path.startsWith(root)) {
            throw new IllegalArgumentException("Invalid stored file name");
        }

        return path;
    }

    public boolean exists(String storedFileName) {

        try {
            return storedFileName != null
                    && Files.isRegularFile(resolve(storedFileName));
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    /** Deletes a stored file. Never throws: a missing file is already what we want. */
    public void delete(String storedFileName) {

        if (storedFileName == null) {
            return;
        }

        try {

            Files.deleteIfExists(resolve(storedFileName));

        } catch (IOException | IllegalArgumentException ex) {

            log.warn("Could not delete stored file {}", storedFileName);
        }
    }

    /** The Content-Type a browser needs to play a stored file. */
    public static String contentTypeFor(String storedFileName) {

        String extension = storedFileName.substring(
                storedFileName.lastIndexOf('.') + 1
        );

        return switch (extension) {
            case "mp3" -> "audio/mpeg";
            case "wav" -> "audio/wav";
            case "m4a" -> "audio/mp4";
            case "aac" -> "audio/aac";
            case "ogg", "opus" -> "audio/ogg";
            case "flac" -> "audio/flac";
            case "webm" -> "audio/webm";
            case "mp4" -> "video/mp4";
            case "mov" -> "video/quicktime";
            case "mkv" -> "video/x-matroska";
            case "avi" -> "video/x-msvideo";
            default -> "application/octet-stream";
        };
    }
}