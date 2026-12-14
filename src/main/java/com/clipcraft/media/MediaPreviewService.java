
package com.clipcraft.media;

import com.clipcraft.model.MediaFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

/**
 * Checks whether imported media files are readable and determines whether a video or audio
 * container requires an FFmpeg preview proxy for JavaFX MediaPlayer playback.
 */
public class MediaPreviewService {

    private static final Set<String> NATIVE_FX_VIDEO_EXTENSIONS = Set.of("mp4", "m4v", "flv");
    private static final Set<String> NATIVE_FX_AUDIO_EXTENSIONS = Set.of("mp3", "wav", "aac", "m4a");

    public boolean canPreview(MediaFile media) {

        if (media == null ||
                media.getFilePath() == null) {
            return false;
        }

        Path path = Path.of(media.getFilePath());

        return Files.exists(path) &&
                Files.isRegularFile(path) &&
                Files.isReadable(path);
    }

    public boolean isVideo(MediaFile media) {
        return media != null &&
                "VIDEO".equalsIgnoreCase(media.getMediaType());
    }

    public boolean isImage(MediaFile media) {
        return media != null &&
                "IMAGE".equalsIgnoreCase(media.getMediaType());
    }

    public boolean isAudio(MediaFile media) {
        return media != null &&
                "AUDIO".equalsIgnoreCase(media.getMediaType());
    }

    /**
     * Returns true when a video or audio file's container is not natively supported by
     * JavaFX MediaPlayer (e.g. MKV, AVI, WebM, WMV, MOV, OGG, FLAC, WMA) and should
     * be played through a cached FFmpeg preview proxy.
     */
    public boolean requiresPreviewProxy(MediaFile media) {
        if (media == null || media.getFilePath() == null) {
            return false;
        }
        String fileName = Path.of(media.getFilePath()).getFileName().toString();
        int dot = fileName.lastIndexOf('.');
        String ext = (dot >= 0 && dot < fileName.length() - 1)
                ? fileName.substring(dot + 1).toLowerCase(Locale.ROOT)
                : "";

        if (isVideo(media)) {
            return !NATIVE_FX_VIDEO_EXTENSIONS.contains(ext);
        }
        if (isAudio(media)) {
            return !NATIVE_FX_AUDIO_EXTENSIONS.contains(ext);
        }
        return false;
    }
}

