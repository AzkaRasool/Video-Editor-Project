package com.clipcraft.controller;

import com.clipcraft.dao.EditOperationDAO;
import com.clipcraft.model.MediaFile;
import com.clipcraft.service.AppSettingsService;
import com.clipcraft.service.FFmpegService;

import javafx.concurrent.Task;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Factory for cancelable JavaFX background Tasks wrapping standalone FFmpeg edit tools
 * (Trim, Crop, Rotate, Speed Change, Merge) with live progress updates and SQLite operation logging.
 */
public class EditingController {

    @FunctionalInterface
    private interface EditingOperation {
        Path execute(FFmpegService.ProgressListener listener, AtomicBoolean cancelFlag) throws Exception;
    }

    private final Integer userId;

    private final AppSettingsService settingsService =
            new AppSettingsService();

    private final EditOperationDAO operationDAO =
            new EditOperationDAO();

    public EditingController() {
        this(null);
    }

    public EditingController(Integer userId) {
        this.userId = userId;
    }

    private FFmpegService resolveFFmpegService() {
        if (userId != null) {
            return settingsService.createFFmpegServiceForUser(userId);
        }
        return new FFmpegService();
    }

    private Task<Path> createEditingTask(
            EditingOperation operation,
            Path outputPath,
            int projectId,
            Integer clipId,
            String operationType,
            String parametersJson,
            String label,
            AtomicBoolean cancelFlag) {

        return new Task<>() {

            @Override
            protected Path call() throws Exception {
                updateProgress(0.0, 1.0);
                updateMessage(label + " 0%");

                FFmpegService.ProgressListener listener = (fraction, detail) -> {
                    if (isCancelled() || (cancelFlag != null && cancelFlag.get())) {
                        return;
                    }
                    updateProgress(Math.max(0.0, Math.min(1.0, fraction)), 1.0);
                    updateMessage(label + " " + detail);
                };

                try {
                    Path output = operation.execute(listener, cancelFlag);

                    if (isCancelled() || (cancelFlag != null && cancelFlag.get())) {
                        Files.deleteIfExists(outputPath);
                        throw new CancellationException("Edit cancelled.");
                    }

                    operationDAO.addOperation(
                            projectId,
                            clipId,
                            operationType,
                            parametersJson
                    );

                    updateProgress(1.0, 1.0);
                    updateMessage("Processing completed.");
                    return output;

                } catch (CancellationException ex) {
                    Files.deleteIfExists(outputPath);
                    throw ex;
                }
            }
        };
    }

    public Task<Path> trimTask(MediaFile media, double start, double duration, Path output) {
        return trimTask(media, start, duration, output, null);
    }

    public Task<Path> trimTask(
            MediaFile media,
            double start,
            double duration,
            Path output,
            AtomicBoolean cancelFlag) {

        return createEditingTask(
                (listener, flag) -> {
                    resolveFFmpegService().trimVideo(
                            Path.of(media.getFilePath()),
                            output,
                            start,
                            duration,
                            listener,
                            flag
                    );
                    return output;
                },
                output,
                media.getProjectId(),
                null,
                "TRIM",
                "{\"start\":" + start + ",\"duration\":" + duration + "}",
                "Trimming...",
                cancelFlag
        );
    }

    public Task<Path> cropTask(MediaFile media, int width, int height, int x, int y, Path output) {
        return cropTask(media, width, height, x, y, output, null);
    }

    public Task<Path> cropTask(
            MediaFile media,
            int width,
            int height,
            int x,
            int y,
            Path output,
            AtomicBoolean cancelFlag) {

        return createEditingTask(
                (listener, flag) -> {
                    resolveFFmpegService().cropVideo(
                            Path.of(media.getFilePath()),
                            output,
                            width,
                            height,
                            x,
                            y,
                            listener,
                            flag
                    );
                    return output;
                },
                output,
                media.getProjectId(),
                null,
                "CROP",
                "{\"width\":" + width + ",\"height\":" + height + ",\"x\":" + x + ",\"y\":" + y + "}",
                "Cropping...",
                cancelFlag
        );
    }

    public Task<Path> rotateTask(MediaFile media, int degrees, Path output) {
        return rotateTask(media, degrees, output, null);
    }

    public Task<Path> rotateTask(
            MediaFile media,
            int degrees,
            Path output,
            AtomicBoolean cancelFlag) {

        return createEditingTask(
                (listener, flag) -> {
                    resolveFFmpegService().rotateVideo(
                            Path.of(media.getFilePath()),
                            output,
                            degrees,
                            listener,
                            flag
                    );
                    return output;
                },
                output,
                media.getProjectId(),
                null,
                "ROTATE",
                "{\"degrees\":" + degrees + "}",
                "Rotating...",
                cancelFlag
        );
    }

    public Task<Path> speedTask(MediaFile media, double speed, Path output) {
        return speedTask(media, speed, output, null);
    }

    public Task<Path> speedTask(
            MediaFile media,
            double speed,
            Path output,
            AtomicBoolean cancelFlag) {

        return createEditingTask(
                (listener, flag) -> {
                    resolveFFmpegService().changeSpeed(
                            Path.of(media.getFilePath()),
                            output,
                            speed,
                            listener,
                            flag
                    );
                    return output;
                },
                output,
                media.getProjectId(),
                null,
                "CHANGE_SPEED",
                "{\"speed\":" + speed + "}",
                "Adjusting speed...",
                cancelFlag
        );
    }

    public Task<Path> mergeTask(MediaFile first, MediaFile second, Path output) {
        return mergeTask(first, second, output, null);
    }

    public Task<Path> mergeTask(
            MediaFile first,
            MediaFile second,
            Path output,
            AtomicBoolean cancelFlag) {

        if (first.getProjectId() != second.getProjectId()) {
            throw new IllegalArgumentException(
                    "Both videos must belong to the same project."
            );
        }

        return createEditingTask(
                (listener, flag) -> {
                    resolveFFmpegService().mergeVideos(
                            Path.of(first.getFilePath()),
                            Path.of(second.getFilePath()),
                            output,
                            listener,
                            flag
                    );
                    return output;
                },
                output,
                first.getProjectId(),
                null,
                "MERGE",
                "{\"firstMediaId\":" + first.getMediaId() +
                        ",\"secondMediaId\":" + second.getMediaId() + "}",
                "Merging videos...",
                cancelFlag
        );
    }
}
