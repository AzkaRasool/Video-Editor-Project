
package com.clipcraft.service;

import com.clipcraft.dao.MediaFileDAO;
import com.clipcraft.filehandling.FileImportService;
import com.clipcraft.media.MediaMetadataService;
import com.clipcraft.media.MediaThumbnailService;
import com.clipcraft.model.MediaFile;
import com.clipcraft.model.Project;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;

/**
 * Handles importing project media (file copy, FFprobe metadata extraction, non-native image
 * conversion, thumbnail generation, SQLite insert) and atomic media + clip deletion.
 */
public class MediaService {

    private final MediaFileDAO mediaDAO = new MediaFileDAO();

    private final FileImportService importService =
            new FileImportService();

    private final MediaMetadataService metadataService =
            new MediaMetadataService();

    private final MediaThumbnailService thumbnailService =
            new MediaThumbnailService();

    private final AppSettingsService settingsService =
            new AppSettingsService();

    // IMPORT FILE, EXTRACT METADATA AND SAVE DATABASE RECORD
    public MediaFile importMedia(
            Path sourceFile,
            Project project)
            throws IOException, SQLException {

        MediaFile media = importService.importFile(
                sourceFile,
                project
        );

        FFmpegService ffmpegService =
                settingsService.createFFmpegServiceForUser(project.getUserId());

        try {

            String mediaType = media.getMediaType();

            if ("VIDEO".equalsIgnoreCase(mediaType)
                    || "AUDIO".equalsIgnoreCase(mediaType)) {

                double duration = getMediaDuration(
                        Path.of(media.getFilePath()),
                        ffmpegService.getFfprobeCommand()
                );

                media.setDuration(duration);

                if ("VIDEO".equalsIgnoreCase(mediaType)) {
                    populateVideoDimensions(media, ffmpegService.getFfprobeCommand());
                }
            } else if ("IMAGE".equalsIgnoreCase(mediaType)) {
                prepareAndExtractImage(media, ffmpegService);
            }

            // Save media with its extracted metadata
            int mediaId = mediaDAO.addMedia(media);

            media.setMediaId(mediaId);

            // Generate thumbnail for image and video media (non-fatal if unsupported)
            if ("IMAGE".equalsIgnoreCase(mediaType)
                    || "VIDEO".equalsIgnoreCase(mediaType)) {
                try {
                    Path thumbnailDir = Path.of(project.getProjectPath())
                            .resolve("ProjectData")
                            .resolve("Thumbnails");
                    thumbnailService.generateThumbnail(
                            media,
                            thumbnailDir,
                            ffmpegService.getFfmpegCommand()
                    );
                } catch (IOException ignored) {
                    // Thumbnail failure should not block media import
                }
            }

            return media;

        } catch (IOException | SQLException e) {

            // Delete copied file if metadata extraction or
            // database insertion fails
            try {
                Files.deleteIfExists(
                        Path.of(media.getFilePath())
                );
            } catch (IOException cleanupError) {
                e.addSuppressed(cleanupError);
            }

            throw e;
        }
    }

    // EXTRACT IMAGE METADATA, AUTO-CONVERTING NON-NATIVE FORMATS (e.g. WEBP/HEIC/AVIF/TIFF/JFIF variants) VIA FFMPEG
    private void prepareAndExtractImage(MediaFile media, FFmpegService ffmpegService) throws IOException {
        Path currentPath = Path.of(media.getFilePath());
        String lower = currentPath.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        boolean requiresConversion = lower.endsWith(".jfif")
                || lower.endsWith(".webp")
                || lower.endsWith(".heic")
                || lower.endsWith(".avif")
                || lower.endsWith(".tif")
                || lower.endsWith(".tiff")
                || lower.endsWith(".ico");

        if (!requiresConversion) {
            try {
                metadataService.extractImageMetadata(media);
                return;
            } catch (IOException ignored) {
                // Fall back to FFmpeg conversion if ImageIO could not decode this image variant
            }
        }

        String name = currentPath.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        Path convertedPath = currentPath.resolveSibling(stem + ".png");

        try {
            ffmpegService.runCommand(List.of(
                    ffmpegService.getFfmpegCommand(),
                    "-y",
                    "-i", currentPath.toAbsolutePath().toString(),
                    "-frames:v", "1",
                    convertedPath.toAbsolutePath().toString()
            ));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Image conversion was interrupted.", e);
        }

        if (!Files.exists(convertedPath)) {
            throw new IOException("Could not decode or convert image: " + media.getOriginalFilename());
        }

        Files.deleteIfExists(currentPath);
        media.setStoredFilename(convertedPath.getFileName().toString());
        media.setFilePath(convertedPath.toString());
        metadataService.extractImageMetadata(media);
    }

    // EXTRACT MEDIA DURATION USING FFPROBE
    private double getMediaDuration(Path mediaPath, String ffprobeCommand)
            throws IOException {

        if (!Files.exists(mediaPath)) {
            throw new IOException("Media file does not exist.");
        }

        List<String> command = List.of(
                ffprobeCommand,
                "-v", "error",
                "-show_entries", "format=duration",
                "-of", "default=noprint_wrappers=1:nokey=1",
                mediaPath.toString()
        );

        try {
            FFmpegService.ProcessResult res = FFmpegService.runProcessCapture(
                    command, 30, "FFprobe timed out."
            );
            String output = res.output().trim();

            if (res.exitCode() != 0) {
                throw new IOException("FFprobe failed: " + output);
            }

            double duration = Double.parseDouble(output);

            if (!Double.isFinite(duration) || duration <= 0) {
                throw new IOException("Invalid media duration: " + output);
            }

            return duration;
        } catch (NumberFormatException e) {
            throw new IOException("Invalid media duration format.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Media duration extraction was interrupted.", e);
        }
    }

    // EXTRACT VIDEO RESOLUTION USING FFPROBE
    private void populateVideoDimensions(MediaFile media, String ffprobeCommand) {
        Path mediaPath = Path.of(media.getFilePath());

        List<String> command = List.of(
                ffprobeCommand,
                "-v", "error",
                "-select_streams", "v:0",
                "-show_entries", "stream=width,height",
                "-of", "csv=p=0:s=x",
                mediaPath.toString()
        );

        try {
            FFmpegService.ProcessResult res = FFmpegService.runProcessCapture(
                    command, 15, "FFprobe timed out."
            );
            if (res.exitCode() == 0) {
                String firstLine = res.output().trim().split("\\R")[0].trim();
                String[] parts = firstLine.split("x");
                if (parts.length == 2) {
                    media.setWidth(Integer.parseInt(parts[0].trim()));
                    media.setHeight(Integer.parseInt(parts[1].trim()));
                }
            }
        } catch (IOException | NumberFormatException ignored) {
            // Non-fatal if stream dimensions cannot be parsed
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // LOAD PROJECT MEDIA
    public List<MediaFile> getProjectMedia(int projectId)
            throws SQLException {

        return mediaDAO.getMediaByProject(projectId);
    }

    // COUNT HOW MANY TIMELINE CLIPS CURRENTLY REFERENCE THIS MEDIA
    public int countTimelineUsages(int mediaId) throws SQLException {
        return mediaDAO.countTimelineClipsByMedia(mediaId);
    }

    // REMOVE MEDIA (DB FIRST IN A TRANSACTION TO PREVENT ZOMBIE CLIPS, THEN FILES ON DISK)
    public boolean removeMedia(MediaFile media)
            throws IOException, SQLException {

        boolean deleted = mediaDAO.deleteMediaAndClips(media.getMediaId());
        if (!deleted) {
            return false;
        }

        Path file = Path.of(media.getFilePath());
        Files.deleteIfExists(file);

        // Also delete cached thumbnail and any cached preview proxies if present
        // (<project>/Media/<Type>/<file> -> <project>/ProjectData/...)
        if (file.getParent() != null
                && file.getParent().getParent() != null
                && file.getParent().getParent().getParent() != null) {
            Path projectDir = file.getParent().getParent().getParent();
            Path thumb = thumbnailService.getThumbnailPath(projectDir, media.getMediaId());
            Files.deleteIfExists(thumb);

            Path tempDir = projectDir.resolve("ProjectData").resolve("Temp");
            Files.deleteIfExists(tempDir.resolve("preview_proxy_" + media.getMediaId() + ".mp4"));
            Files.deleteIfExists(tempDir.resolve("preview_proxy_" + media.getMediaId() + ".m4a"));
        }

        return true;
    }
}
