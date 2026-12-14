
package com.clipcraft.filehandling;

import com.clipcraft.model.MediaFile;
import com.clipcraft.model.Project;

import java.io.IOException;
import java.nio.file.*;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * File-handling service that validates media extensions and copies imported video, image,
 * and audio files into the project's Media subfolders using unique UUID-suffixed names.
 */
public class FileImportService {

    private static final Set<String> VIDEO_EXTENSIONS =
            Set.of("mp4", "mov", "avi", "mkv", "wmv", "webm", "flv", "m4v");

    private static final Set<String> IMAGE_EXTENSIONS =
            Set.of("jpg", "jpeg", "jfif", "png", "webp", "bmp", "gif", "tif", "tiff", "heic", "avif", "ico");

    private static final Set<String> AUDIO_EXTENSIONS =
            Set.of("mp3", "wav", "aac", "m4a", "ogg", "flac", "wma");

    // IMPORT ONE FILE
    public MediaFile importFile(
            Path sourceFile,
            Project project) throws IOException {

        // Check source file
        if (sourceFile == null ||
                !Files.exists(sourceFile) ||
                !Files.isRegularFile(sourceFile) ||
                !Files.isReadable(sourceFile)) {

            throw new IOException(
                    "Selected file does not exist or cannot be read."
            );
        }

        String originalName =
                sourceFile.getFileName().toString();

        String extension = getExtension(originalName);

        String mediaType = getMediaType(extension);

        if (mediaType == null) {
            throw new IOException(
                    "Unsupported media format: " + extension
            );
        }

        // Select destination folder
        Path mediaDirectory =
                Paths.get(project.getProjectPath())
                        .resolve("Media");

        Path destinationDirectory;

        switch (mediaType) {

            case "VIDEO" ->
                    destinationDirectory =
                            mediaDirectory.resolve("Videos");

            case "IMAGE" ->
                    destinationDirectory =
                            mediaDirectory.resolve("Images");

            case "AUDIO" ->
                    destinationDirectory =
                            mediaDirectory.resolve("Audio");

            default ->
                    throw new IOException("Invalid media type.");
        }

        Files.createDirectories(destinationDirectory);

        // Generate a unique filename
        String baseName =
                originalName.substring(
                        0,
                        originalName.lastIndexOf('.')
                );

        String uniqueName =
                baseName + "_" +
                        UUID.randomUUID().toString()
                                .substring(0, 8) +
                        "." + extension;

        Path destination =
                destinationDirectory.resolve(uniqueName);

        // Copy file
        Files.copy(
                sourceFile,
                destination,
                StandardCopyOption.COPY_ATTRIBUTES
        );

        // Create MediaFile object
        MediaFile media = new MediaFile();

        media.setProjectId(project.getProjectId());
        media.setOriginalFilename(originalName);
        media.setStoredFilename(uniqueName);
        media.setFilePath(destination.toString());
        media.setMediaType(mediaType);
        media.setFileSize(Files.size(destination));

        // Duration and dimensions will be populated
        // when media metadata extraction is implemented.
        media.setDuration(0);
        media.setWidth(null);
        media.setHeight(null);

        return media;
    }

    // IDENTIFY EXTENSION
    private String getExtension(String filename) {

        int dotIndex = filename.lastIndexOf('.');

        if (dotIndex < 0 ||
                dotIndex == filename.length() - 1) {

            return "";
        }

        return filename.substring(dotIndex + 1)
                .toLowerCase(Locale.ROOT);
    }

    // IDENTIFY MEDIA TYPE
    private String getMediaType(String extension) {

        if (VIDEO_EXTENSIONS.contains(extension)) {
            return "VIDEO";
        }

        if (IMAGE_EXTENSIONS.contains(extension)) {
            return "IMAGE";
        }

        if (AUDIO_EXTENSIONS.contains(extension)) {
            return "AUDIO";
        }

        return null;
    }
}

