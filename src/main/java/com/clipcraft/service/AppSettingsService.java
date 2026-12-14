package com.clipcraft.service;

import com.clipcraft.dao.AppSettingsDAO;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/**
 * Loads, validates, saves, and resets per-user defaults (export format, resolution, FPS,
 * default image duration, FFmpeg/FFprobe paths) stored in the SQLite AppSettings table.
 */
public class AppSettingsService {

    public static final String KEY_EXPORT_FORMAT = "default_export_format";
    public static final String KEY_EXPORT_RESOLUTION = "default_export_resolution";
    public static final String KEY_EXPORT_FPS = "default_export_fps";
    public static final String KEY_IMAGE_DURATION = "default_image_duration";
    public static final String KEY_FFMPEG_PATH = "ffmpeg_path";
    public static final String KEY_FFPROBE_PATH = "ffprobe_path";

    public static final String DEFAULT_EXPORT_FORMAT = "MP4";
    public static final String DEFAULT_EXPORT_RESOLUTION = "1280x720";
    public static final int DEFAULT_EXPORT_FPS = 30;
    public static final double DEFAULT_IMAGE_DURATION = 5.0;
    public static final String DEFAULT_FFMPEG_PATH = "ffmpeg";
    public static final String DEFAULT_FFPROBE_PATH = "ffprobe";

    private final AppSettingsDAO settingsDAO = new AppSettingsDAO();

    public UserSettings loadSettings(int userId) throws SQLException {
        Map<String, String> raw = settingsDAO.getAllSettings(userId);

        String format = raw.getOrDefault(KEY_EXPORT_FORMAT, DEFAULT_EXPORT_FORMAT);
        String resolution = raw.getOrDefault(KEY_EXPORT_RESOLUTION, DEFAULT_EXPORT_RESOLUTION);

        int fps = DEFAULT_EXPORT_FPS;
        if (raw.containsKey(KEY_EXPORT_FPS)) {
            try {
                int parsed = Integer.parseInt(raw.get(KEY_EXPORT_FPS));
                if (parsed > 0) fps = parsed;
            } catch (NumberFormatException ignored) {
            }
        }

        double imageDuration = DEFAULT_IMAGE_DURATION;
        if (raw.containsKey(KEY_IMAGE_DURATION)) {
            try {
                double parsed = Double.parseDouble(raw.get(KEY_IMAGE_DURATION));
                if (Double.isFinite(parsed) && parsed > 0) imageDuration = parsed;
            } catch (NumberFormatException ignored) {
            }
        }

        String ffmpegPath = nonBlankOrDefault(raw.get(KEY_FFMPEG_PATH), DEFAULT_FFMPEG_PATH);
        String ffprobePath = nonBlankOrDefault(raw.get(KEY_FFPROBE_PATH), DEFAULT_FFPROBE_PATH);

        return new UserSettings(format, resolution, fps, imageDuration, ffmpegPath, ffprobePath);
    }

    public void saveSettings(int userId, UserSettings settings) throws SQLException {
        if (settings.imageDuration() <= 0) {
            throw new IllegalArgumentException("Default image duration must be greater than 0.");
        }
        if (settings.exportFps() <= 0) {
            throw new IllegalArgumentException("Default FPS must be positive.");
        }

        settingsDAO.saveSetting(userId, KEY_EXPORT_FORMAT, settings.exportFormat());
        settingsDAO.saveSetting(userId, KEY_EXPORT_RESOLUTION, settings.exportResolution());
        settingsDAO.saveSetting(userId, KEY_EXPORT_FPS, String.valueOf(settings.exportFps()));
        settingsDAO.saveSetting(userId, KEY_IMAGE_DURATION, String.valueOf(settings.imageDuration()));
        settingsDAO.saveSetting(userId, KEY_FFMPEG_PATH, nonBlankOrDefault(settings.ffmpegPath(), DEFAULT_FFMPEG_PATH));
        settingsDAO.saveSetting(userId, KEY_FFPROBE_PATH, nonBlankOrDefault(settings.ffprobePath(), DEFAULT_FFPROBE_PATH));
    }

    public void resetToDefaults(int userId) throws SQLException {
        settingsDAO.deleteSetting(userId, KEY_EXPORT_FORMAT);
        settingsDAO.deleteSetting(userId, KEY_EXPORT_RESOLUTION);
        settingsDAO.deleteSetting(userId, KEY_EXPORT_FPS);
        settingsDAO.deleteSetting(userId, KEY_IMAGE_DURATION);
        settingsDAO.deleteSetting(userId, KEY_FFMPEG_PATH);
        settingsDAO.deleteSetting(userId, KEY_FFPROBE_PATH);
    }

    public FFmpegService createFFmpegServiceForUser(int userId) {
        try {
            UserSettings settings = loadSettings(userId);
            return new FFmpegService(settings.ffmpegPath(), settings.ffprobePath());
        } catch (SQLException e) {
            return new FFmpegService();
        }
    }

    public String verifyBinary(String commandPath) throws IOException, InterruptedException {
        return verifyBinary(commandPath, DEFAULT_FFMPEG_PATH);
    }

    public String verifyBinary(String commandPath, String defaultExecutable) throws IOException, InterruptedException {
        String executable = nonBlankOrDefault(commandPath, defaultExecutable);
        FFmpegService.ProcessResult res = FFmpegService.runProcessCapture(
                List.of(executable, "-version"),
                10,
                "Timed out checking " + executable
        );

        if (res.exitCode() != 0) {
            throw new IOException("Command failed (" + executable + "): " + res.output());
        }

        String firstLine = res.output().lines().findFirst().orElse("OK");
        return firstLine.trim();
    }

    private String nonBlankOrDefault(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    public record UserSettings(
            String exportFormat,
            String exportResolution,
            int exportFps,
            double imageDuration,
            String ffmpegPath,
            String ffprobePath
    ) {
    }
}
