
package com.clipcraft.media;

import com.clipcraft.model.MediaFile;
import com.clipcraft.service.FFmpegService;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Generates and caches JPEG thumbnails under ProjectData/Thumbnails using Java2D for images
 * and FFmpeg frame extraction for videos.
 */
public class MediaThumbnailService {

    public Path generateThumbnail(
            MediaFile media,
            Path thumbnailDirectory) throws IOException {
        return generateThumbnail(media, thumbnailDirectory, "ffmpeg");
    }

    public Path generateThumbnail(
            MediaFile media,
            Path thumbnailDirectory,
            String ffmpegCommand) throws IOException {

        Path source = Path.of(media.getFilePath());

        if (!Files.exists(source)) {
            throw new IOException("Media file not found.");
        }

        Files.createDirectories(thumbnailDirectory);

        String filename = media.getMediaId() + "_thumbnail.jpg";
        Path output = thumbnailDirectory.resolve(filename);

        if ("VIDEO".equalsIgnoreCase(media.getMediaType())) {
            String resolvedFfmpeg = (ffmpegCommand == null || ffmpegCommand.isBlank())
                    ? "ffmpeg"
                    : ffmpegCommand.trim();
            generateVideoThumbnail(source, output, resolvedFfmpeg);
            return output;
        }

        if (!"IMAGE".equalsIgnoreCase(media.getMediaType())) {
            throw new IOException("Thumbnails are only supported for image and video files.");
        }

        BufferedImage original =
                ImageIO.read(source.toFile());

        if (original == null) {
            throw new IOException(
                    "Cannot generate thumbnail for this image."
            );
        }

        int maxWidth = 250;
        int maxHeight = 150;

        double scale = Math.min(
                (double) maxWidth / original.getWidth(),
                (double) maxHeight / original.getHeight()
        );

        int width = Math.max(
                1, (int) (original.getWidth() * scale)
        );

        int height = Math.max(
                1, (int) (original.getHeight() * scale)
        );

        BufferedImage thumbnail = new BufferedImage(
                width,
                height,
                BufferedImage.TYPE_INT_RGB
        );

        Graphics2D graphics = thumbnail.createGraphics();

        graphics.setRenderingHint(
                RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR
        );

        graphics.drawImage(
                original,
                0,
                0,
                width,
                height,
                null
        );

        graphics.dispose();

        ImageIO.write(thumbnail, "jpg", output.toFile());

        return output;
    }

    private void generateVideoThumbnail(Path source, Path output, String ffmpegCommand)
            throws IOException {

        List<String> command = List.of(
                ffmpegCommand,
                "-y",
                "-ss", "00:00:00.500",
                "-i", source.toAbsolutePath().toString(),
                "-vframes", "1",
                "-vf", "scale=250:150:force_original_aspect_ratio=decrease",
                output.toAbsolutePath().toString()
        );

        runFfmpegThumbnail(command);

        // Fallback to first frame if video is shorter than 0.5s
        if (!Files.exists(output)) {
            List<String> fallback = List.of(
                    ffmpegCommand,
                    "-y",
                    "-i", source.toAbsolutePath().toString(),
                    "-vframes", "1",
                    "-vf", "scale=250:150:force_original_aspect_ratio=decrease",
                    output.toAbsolutePath().toString()
            );
            runFfmpegThumbnail(fallback);
        }
    }

    private void runFfmpegThumbnail(List<String> command) throws IOException {
        try {
            FFmpegService.runProcessCapture(
                    command, 20, "FFmpeg thumbnail generation timed out."
            );
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Thumbnail generation interrupted.", e);
        }
    }

    public Path getThumbnailPath(Path projectDir, int mediaId) {
        return projectDir.resolve("ProjectData")
                .resolve("Thumbnails")
                .resolve(mediaId + "_thumbnail.jpg");
    }
}

