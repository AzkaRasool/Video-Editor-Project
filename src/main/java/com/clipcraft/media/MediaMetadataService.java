
package com.clipcraft.media;

import com.clipcraft.model.MediaFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Extracts image width, height, and formatted file size metadata using Java ImageIO and NIO.
 */
public class MediaMetadataService {

    public MediaFile extractImageMetadata(
            MediaFile media) throws IOException {

        Path path = Path.of(media.getFilePath());

        if (!Files.exists(path)) {
            throw new IOException("Image file not found.");
        }

        BufferedImage image =
                ImageIO.read(path.toFile());

        if (image == null) {
            throw new IOException(
                    "Unsupported or corrupted image."
            );
        }

        media.setWidth(image.getWidth());
        media.setHeight(image.getHeight());
        media.setFileSize(Files.size(path));

        return media;
    }

    public String getImageDimensions(MediaFile media) {

        if (media.getWidth() == null ||
                media.getHeight() == null) {
            return "Unknown";
        }

        return media.getWidth() + " x " +
                media.getHeight();
    }

    public String getFileSize(MediaFile media) {

        File file = new File(media.getFilePath());

        if (!file.exists()) {
            return "Missing";
        }

        long size = file.length();

        return String.format(
                "%.2f MB",
                size / (1024.0 * 1024.0)
        );
    }
}

