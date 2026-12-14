package com.clipcraft.service;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Low-level FFmpeg & FFprobe process wrapper using ProcessBuilder.
 * Supports live progress streaming (-progress pipe:1), immediate cancellation/timeout watchdog,
 * deadlock-safe output capture, standalone edit tools (trim/crop/rotate/speed/merge),
 * and JavaFX-compatible preview proxy transcoding.
 */
public class FFmpegService {

    public record ProcessResult(int exitCode, String output) {
    }

    @FunctionalInterface
    public interface ProgressListener {
        void onProgress(double fraction, String detail);
    }

    /**
     * Runs an external process, draining its combined stdout/stderr on a daemon reader
     * thread so waitFor(timeout) is always enforced and cannot deadlock on readAllBytes().
     */
    public static ProcessResult runProcessCapture(
            List<String> command,
            long timeoutSeconds,
            String timeoutMessage) throws IOException, InterruptedException {

        ProcessBuilder builder = new ProcessBuilder(command);
        builder.redirectErrorStream(true);
        Process process = builder.start();

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        Thread readerThread = new Thread(() -> {
            try (InputStream in = process.getInputStream()) {
                byte[] chunk = new byte[4096];
                int n;
                while ((n = in.read(chunk)) != -1) {
                    buffer.write(chunk, 0, n);
                }
            } catch (IOException ignored) {
                // Stream closed when process exits or is forcibly destroyed
            }
        }, "ClipCraft-Process-Reader");
        readerThread.setDaemon(true);
        readerThread.start();

        try {
            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                readerThread.join(2000);
                throw new IOException(timeoutMessage != null ? timeoutMessage : "Process timed out.");
            }
            readerThread.join(5000);
            String output = buffer.toString(StandardCharsets.UTF_8);
            return new ProcessResult(process.exitValue(), output);
        } catch (InterruptedException e) {
            process.destroyForcibly();
            readerThread.interrupt();
            Thread.currentThread().interrupt();
            throw e;
        }
    }

    private final String ffmpegCommand;
    private final String ffprobeCommand;

    public FFmpegService() {
        this("ffmpeg", "ffprobe");
    }

    public FFmpegService(String ffmpegCommand, String ffprobeCommand) {
        this.ffmpegCommand = (ffmpegCommand == null || ffmpegCommand.isBlank())
                ? "ffmpeg"
                : ffmpegCommand.trim();
        this.ffprobeCommand = (ffprobeCommand == null || ffprobeCommand.isBlank())
                ? "ffprobe"
                : ffprobeCommand.trim();
    }

    public String getFfmpegCommand() {
        return ffmpegCommand;
    }

    public String getFfprobeCommand() {
        return ffprobeCommand;
    }

    public void runCommand(List<String> command)
            throws IOException, InterruptedException {
        runCommand(command, 0.0, null, null);
    }

    public void runCommand(
            List<String> command,
            double expectedDurationSeconds,
            ProgressListener progressListener,
            AtomicBoolean cancelFlag)
            throws IOException, InterruptedException {

        if (isCancelled(cancelFlag)) {
            throw new CancellationException("Operation cancelled.");
        }

        List<String> execCommand = new ArrayList<>(command);
        boolean trackProgress = expectedDurationSeconds > 0.0 && progressListener != null;
        if (trackProgress && !execCommand.contains("-progress")) {
            // Insert -progress pipe:1 -nostats right after the ffmpeg binary
            int insertIdx = execCommand.size() >= 1 ? 1 : 0;
            execCommand.add(insertIdx, "-nostats");
            execCommand.add(insertIdx, "pipe:1");
            execCommand.add(insertIdx, "-progress");
        }

        ProcessBuilder builder = new ProcessBuilder(execCommand);
        builder.redirectErrorStream(true);

        Process process = builder.start();
        Deque<String> recentLines = new ArrayDeque<>(60);

        // Background watcher enforces both immediate user cancellation and the 30-minute timeout
        // even if FFmpeg stalls without closing stdout/stderr.
        AtomicBoolean processFinished = new AtomicBoolean(false);
        AtomicBoolean timedOut = new AtomicBoolean(false);
        long deadlineNanos = System.nanoTime() + TimeUnit.MINUTES.toNanos(30);
        Thread watchdog = new Thread(() -> {
            while (!processFinished.get()) {
                boolean cancelledNow = cancelFlag != null && cancelFlag.get();
                boolean expiredNow = System.nanoTime() >= deadlineNanos;
                if (cancelledNow || expiredNow) {
                    if (expiredNow && !cancelledNow) {
                        timedOut.set(true);
                    }
                    process.destroy();
                    try {
                        if (!process.waitFor(1200, TimeUnit.MILLISECONDS)) {
                            process.destroyForcibly();
                        }
                    } catch (InterruptedException ignored) {
                        process.destroyForcibly();
                        Thread.currentThread().interrupt();
                    }
                    break;
                }
                try {
                    Thread.sleep(100);
                } catch (InterruptedException ignored) {
                    break;
                }
            }
        }, "ClipCraft-FFmpeg-Watchdog");
        watchdog.setDaemon(true);
        watchdog.start();

        try {
            if (progressListener != null) {
                progressListener.onProgress(0.0, "Starting FFmpeg...");
            }

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (isCancelled(cancelFlag)) {
                        process.destroyForcibly();
                        throw new CancellationException("Operation cancelled by user.");
                    }

                    if (trackProgress) {
                        handleProgressLine(line, expectedDurationSeconds, progressListener);
                    }

                    // Skip verbose progress key-values when storing error diagnostics
                    if (!isProgressMetaLine(line)) {
                        if (recentLines.size() >= 50) {
                            recentLines.removeFirst();
                        }
                        recentLines.addLast(line);
                    }
                }
            }

            if (timedOut.get()) {
                throw new IOException("FFmpeg operation timed out.");
            }

            boolean finished = process.waitFor(30, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new IOException("FFmpeg operation timed out.");
            }

            if (isCancelled(cancelFlag)) {
                throw new CancellationException("Operation cancelled by user.");
            }

            if (process.exitValue() != 0) {
                String tail = String.join("\n", recentLines);
                throw new IOException("FFmpeg operation failed:\n" + tail);
            }

            if (progressListener != null) {
                progressListener.onProgress(1.0, "Completed (100%)");
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            if (cancelFlag != null && cancelFlag.get()) {
                throw new CancellationException("Operation cancelled by user.");
            }
            throw e;
        } finally {
            processFinished.set(true);
            watchdog.interrupt();
        }
    }

    private boolean isCancelled(AtomicBoolean cancelFlag) {
        return (cancelFlag != null && cancelFlag.get()) || Thread.currentThread().isInterrupted();
    }

    private boolean isProgressMetaLine(String line) {
        return line.startsWith("frame=")
                || line.startsWith("fps=")
                || line.startsWith("stream_")
                || line.startsWith("bitrate=")
                || line.startsWith("total_size=")
                || line.startsWith("out_time")
                || line.startsWith("dup_frames=")
                || line.startsWith("drop_frames=")
                || line.startsWith("speed=")
                || line.startsWith("progress=");
    }

    private void handleProgressLine(String line, double expectedDurationSeconds, ProgressListener listener) {
        if (expectedDurationSeconds <= 0 || listener == null) {
            return;
        }
        String trimmed = line.trim();
        if (trimmed.startsWith("out_time_us=") || trimmed.startsWith("out_time_ms=")) {
            String raw = trimmed.substring(trimmed.indexOf('=') + 1).trim();
            if (raw.isEmpty() || "N/A".equalsIgnoreCase(raw)) {
                return;
            }
            try {
                // Note: FFmpeg reports microseconds for both out_time_us and out_time_ms!
                long micros = Long.parseLong(raw);
                if (micros >= 0) {
                    double outSec = micros / 1_000_000.0;
                    double frac = Math.max(0.0, Math.min(0.99, outSec / expectedDurationSeconds));
                    int pct = (int) Math.round(frac * 100.0);
                    listener.onProgress(frac, String.format(Locale.US, "%d%% (%.1fs / %.1fs)", pct,
                            Math.min(outSec, expectedDurationSeconds), expectedDurationSeconds));
                }
            } catch (NumberFormatException ignored) {
            }
        } else if ("progress=end".equals(trimmed)) {
            listener.onProgress(1.0, "Finalizing (100%)");
        }
    }

    public void validateInput(Path input) throws IOException {
        if (input == null ||
                !Files.exists(input) ||
                !Files.isRegularFile(input)) {
            throw new IOException("Input media file does not exist.");
        }
    }

    public void prepareOutput(Path output) throws IOException {
        if (output == null) {
            throw new IOException("Output path is required.");
        }

        Path parent = output.toAbsolutePath().getParent();

        if (parent != null) {
            Files.createDirectories(parent);
        }
    }

    // === VIDEO TRIMMING (FFMPEG) ===
    public void trimVideo(Path input,
                          Path output,
                          double startSeconds,
                          double durationSeconds)
            throws IOException, InterruptedException {
        trimVideo(input, output, startSeconds, durationSeconds, null, null);
    }

    public void trimVideo(Path input,
                          Path output,
                          double startSeconds,
                          double durationSeconds,
                          ProgressListener progressListener,
                          AtomicBoolean cancelFlag)
            throws IOException, InterruptedException {

        validateInput(input);
        prepareOutput(output);

        if (startSeconds < 0 || durationSeconds <= 0) {
            throw new IllegalArgumentException("Invalid trim values.");
        }

        List<String> command = new ArrayList<>();
        command.add(ffmpegCommand);
        command.add("-y");
        command.add("-ss");
        command.add(String.format(Locale.US, "%.3f", startSeconds));
        command.add("-i");
        command.add(input.toAbsolutePath().toString());
        command.add("-t");
        command.add(String.format(Locale.US, "%.3f", durationSeconds));
        command.add("-c:v");
        command.add("libx264");
        command.add("-preset");
        command.add("veryfast");
        command.add("-crf");
        command.add("23");
        command.add("-pix_fmt");
        command.add("yuv420p");
        command.add("-c:a");
        command.add("aac");
        command.add(output.toAbsolutePath().toString());

        runCommand(command, durationSeconds, progressListener, cancelFlag);
    }

    // === VIDEO CROPPING (FFMPEG) ===
    public void cropVideo(Path input,
                          Path output,
                          int width,
                          int height,
                          int x,
                          int y)
            throws IOException, InterruptedException {
        cropVideo(input, output, width, height, x, y, null, null);
    }

    public void cropVideo(Path input,
                          Path output,
                          int width,
                          int height,
                          int x,
                          int y,
                          ProgressListener progressListener,
                          AtomicBoolean cancelFlag)
            throws IOException, InterruptedException {

        validateInput(input);
        prepareOutput(output);

        if (width <= 0 || height <= 0 || x < 0 || y < 0) {
            throw new IllegalArgumentException("Invalid crop dimensions.");
        }

        double duration = safeGetDuration(input);

        List<String> command = List.of(
                ffmpegCommand,
                "-y",
                "-i", input.toAbsolutePath().toString(),
                "-vf", "crop=" + width + ":" + height + ":" + x + ":" + y,
                "-c:v", "libx264",
                "-preset", "veryfast",
                "-pix_fmt", "yuv420p",
                "-c:a", "aac",
                output.toAbsolutePath().toString()
        );

        runCommand(command, duration, progressListener, cancelFlag);
    }

    // === VIDEO ROTATION (90 / 180 / 270 DEGREES) ===
    public void rotateVideo(Path input,
                            Path output,
                            int degrees)
            throws IOException, InterruptedException {
        rotateVideo(input, output, degrees, null, null);
    }

    public void rotateVideo(Path input,
                            Path output,
                            int degrees,
                            ProgressListener progressListener,
                            AtomicBoolean cancelFlag)
            throws IOException, InterruptedException {

        validateInput(input);
        prepareOutput(output);

        String filter;
        switch (degrees) {
            case 90 -> filter = "transpose=1";
            case 180 -> filter = "hflip,vflip";
            case 270 -> filter = "transpose=2";
            default -> throw new IllegalArgumentException(
                    "Rotation must be 90, 180, or 270 degrees."
            );
        }

        double duration = safeGetDuration(input);

        List<String> command = List.of(
                ffmpegCommand,
                "-y",
                "-i", input.toAbsolutePath().toString(),
                "-vf", filter,
                "-c:v", "libx264",
                "-preset", "veryfast",
                "-pix_fmt", "yuv420p",
                "-c:a", "aac",
                output.toAbsolutePath().toString()
        );

        runCommand(command, duration, progressListener, cancelFlag);
    }

    // === PLAYBACK SPEED CHANGE (SETPTS + ATEMPO CHAIN) ===
    public void changeSpeed(Path input,
                            Path output,
                            double speed)
            throws IOException, InterruptedException {
        changeSpeed(input, output, speed, null, null);
    }

    public void changeSpeed(Path input,
                            Path output,
                            double speed,
                            ProgressListener progressListener,
                            AtomicBoolean cancelFlag)
            throws IOException, InterruptedException {

        validateInput(input);
        prepareOutput(output);

        if (speed < 0.25 || speed > 4.0) {
            throw new IllegalArgumentException(
                    "Speed must be between 0.25 and 4.0."
            );
        }

        boolean hasAudio = hasAudioStream(input);
        double srcDur = safeGetDuration(input);
        double expectedOutDur = srcDur > 0 ? srcDur / speed : 0.0;

        String videoFilter = String.format(Locale.US, "setpts=%.6f*PTS", 1.0 / speed);

        List<String> command = new ArrayList<>();
        command.add(ffmpegCommand);
        command.add("-y");
        command.add("-i");
        command.add(input.toAbsolutePath().toString());
        command.add("-vf");
        command.add(videoFilter);

        if (hasAudio) {
            command.add("-af");
            command.add(buildAudioSpeedFilter(speed));
        } else {
            command.add("-an");
        }

        command.add("-c:v");
        command.add("libx264");
        command.add("-preset");
        command.add("veryfast");
        command.add("-pix_fmt");
        command.add("yuv420p");

        if (hasAudio) {
            command.add("-c:a");
            command.add("aac");
        }

        command.add(output.toAbsolutePath().toString());

        runCommand(command, expectedOutDur, progressListener, cancelFlag);
    }

    private String buildAudioSpeedFilter(double speed) {
        List<String> filters = new ArrayList<>();
        double remaining = speed;

        while (remaining > 2.0) {
            filters.add("atempo=2.0");
            remaining /= 2.0;
        }

        while (remaining < 0.5) {
            filters.add("atempo=0.5");
            remaining /= 0.5;
        }

        filters.add(String.format(Locale.US, "atempo=%.4f", remaining));
        return String.join(",", filters);
    }

    public boolean hasAudioStream(Path input)
            throws IOException, InterruptedException {

        List<String> command = List.of(
                ffprobeCommand,
                "-v", "error",
                "-select_streams", "a",
                "-show_entries", "stream=index",
                "-of", "csv=p=0",
                input.toAbsolutePath().toString()
        );

        ProcessResult res = runProcessCapture(command, 30, "FFprobe timed out.");
        if (res.exitCode() != 0) {
            throw new IOException("Could not inspect audio stream.");
        }

        return !res.output().trim().isEmpty();
    }

    public int[] getVideoDimensions(Path input)
            throws IOException, InterruptedException {

        List<String> command = List.of(
                ffprobeCommand,
                "-v", "error",
                "-select_streams", "v:0",
                "-show_entries", "stream=width,height",
                "-of", "csv=s=x:p=0",
                input.toAbsolutePath().toString()
        );

        ProcessResult res;
        try {
            res = runProcessCapture(command, 30, "FFprobe timed out.");
        } catch (IOException e) {
            return new int[]{1280, 720};
        }

        String result = res.output().trim();
        if (res.exitCode() == 0 && !result.isEmpty()) {
            String firstLine = result.split("\\R")[0].trim();
            String[] parts = firstLine.split("x");
            if (parts.length == 2) {
                try {
                    int w = Integer.parseInt(parts[0].trim());
                    int h = Integer.parseInt(parts[1].trim());
                    if (w > 0 && h > 0) {
                        w = (w % 2 == 0) ? w : Math.max(2, w - 1);
                        h = (h % 2 == 0) ? h : Math.max(2, h - 1);
                        return new int[]{w, h};
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return new int[]{1280, 720};
    }

    // === MERGE TWO VIDEOS (FILTER_COMPLEX CONCAT) ===
    public void mergeVideos(Path first,
                            Path second,
                            Path output)
            throws IOException, InterruptedException {
        mergeVideos(first, second, output, null, null);
    }

    /**
     * Merges two videos using FFmpeg's filter_complex concat filter so videos with
     * differing resolutions, aspect ratios, frame rates, codecs, or missing audio tracks
     * merge cleanly without failing.
     */
    public void mergeVideos(Path first,
                            Path second,
                            Path output,
                            ProgressListener progressListener,
                            AtomicBoolean cancelFlag)
            throws IOException, InterruptedException {

        validateInput(first);
        validateInput(second);
        prepareOutput(output);

        int[] dims = getVideoDimensions(first);
        int targetW = dims[0];
        int targetH = dims[1];

        double dur1 = Math.max(0.1, safeGetDuration(first));
        double dur2 = Math.max(0.1, safeGetDuration(second));
        double totalDur = dur1 + dur2;

        boolean firstHasAudio = hasAudioStream(first);
        boolean secondHasAudio = hasAudioStream(second);
        boolean includeAudio = firstHasAudio || secondHasAudio;

        List<String> filterSteps = new ArrayList<>();

        // Normalize both video streams to identical dimensions, fps, SAR, pixel format, and PTS
        filterSteps.add(String.format(
                Locale.US,
                "[0:v]scale=%d:%d:force_original_aspect_ratio=decrease," +
                        "pad=%d:%d:(ow-iw)/2:(oh-ih)/2,setsar=1,fps=30,format=yuv420p,setpts=PTS-STARTPTS[v0]",
                targetW, targetH, targetW, targetH
        ));
        filterSteps.add(String.format(
                Locale.US,
                "[1:v]scale=%d:%d:force_original_aspect_ratio=decrease," +
                        "pad=%d:%d:(ow-iw)/2:(oh-ih)/2,setsar=1,fps=30,format=yuv420p,setpts=PTS-STARTPTS[v1]",
                targetW, targetH, targetW, targetH
        ));

        if (includeAudio) {
            if (firstHasAudio) {
                filterSteps.add("[0:a]aresample=44100,aformat=sample_fmts=fltp:channel_layouts=stereo,asetpts=PTS-STARTPTS[a0]");
            } else {
                filterSteps.add(String.format(
                        Locale.US,
                        "anullsrc=channel_layout=stereo:sample_rate=44100,atrim=duration=%.3f,asetpts=PTS-STARTPTS[a0]",
                        dur1
                ));
            }

            if (secondHasAudio) {
                filterSteps.add("[1:a]aresample=44100,aformat=sample_fmts=fltp:channel_layouts=stereo,asetpts=PTS-STARTPTS[a1]");
            } else {
                filterSteps.add(String.format(
                        Locale.US,
                        "anullsrc=channel_layout=stereo:sample_rate=44100,atrim=duration=%.3f,asetpts=PTS-STARTPTS[a1]",
                        dur2
                ));
            }

            filterSteps.add("[v0][a0][v1][a1]concat=n=2:v=1:a=1[vout][aout]");
        } else {
            filterSteps.add("[v0][v1]concat=n=2:v=1:a=0[vout]");
        }

        List<String> command = new ArrayList<>();
        command.add(ffmpegCommand);
        command.add("-y");
        command.add("-i");
        command.add(first.toAbsolutePath().toString());
        command.add("-i");
        command.add(second.toAbsolutePath().toString());
        command.add("-filter_complex");
        command.add(String.join(";", filterSteps));
        command.add("-map");
        command.add("[vout]");

        if (includeAudio) {
            command.add("-map");
            command.add("[aout]");
            command.add("-c:a");
            command.add("aac");
            command.add("-b:a");
            command.add("192k");
        } else {
            command.add("-an");
        }

        command.add("-c:v");
        command.add("libx264");
        command.add("-preset");
        command.add("veryfast");
        command.add("-crf");
        command.add("22");
        command.add("-pix_fmt");
        command.add("yuv420p");
        command.add(output.toAbsolutePath().toString());

        runCommand(command, totalDur, progressListener, cancelFlag);
    }

    private double safeGetDuration(Path input) {
        try {
            return getVideoDuration(input);
        } catch (Exception ignored) {
            return 0.0;
        }
    }

    // === JAVAFX PREVIEW PROXY TRANSCODING (H.264 MP4 / AAC M4A) ===
    public void createPreviewProxy(
            Path input,
            Path output,
            boolean audioOnly,
            ProgressListener progressListener,
            AtomicBoolean cancelFlag)
            throws IOException, InterruptedException {

        validateInput(input);
        prepareOutput(output);

        double expectedDuration = safeGetDuration(input);

        List<String> command = new ArrayList<>();
        command.add(ffmpegCommand);
        command.add("-y");
        command.add("-i");
        command.add(input.toAbsolutePath().toString());

        if (audioOnly) {
            command.add("-vn");
            command.add("-c:a");
            command.add("aac");
            command.add("-b:a");
            command.add("192k");
            command.add("-movflags");
            command.add("+faststart");
        } else {
            boolean hasAudio = false;
            try {
                hasAudio = hasAudioStream(input);
            } catch (IOException ignored) {
            }

            command.add("-vf");
            command.add("scale=w='min(1280,iw)':h='min(720,ih)':force_original_aspect_ratio=decrease,"
                    + "pad=ceil(iw/2)*2:ceil(ih/2)*2");
            command.add("-c:v");
            command.add("libx264");
            command.add("-preset");
            command.add("ultrafast");
            command.add("-crf");
            command.add("24");
            command.add("-pix_fmt");
            command.add("yuv420p");
            if (hasAudio) {
                command.add("-c:a");
                command.add("aac");
                command.add("-b:a");
                command.add("160k");
            } else {
                command.add("-an");
            }
            command.add("-movflags");
            command.add("+faststart");
        }

        command.add(output.toAbsolutePath().toString());

        try {
            runCommand(command, expectedDuration, progressListener, cancelFlag);
        } catch (IOException | InterruptedException | RuntimeException e) {
            try {
                Files.deleteIfExists(output);
            } catch (IOException ignored) {
            }
            throw e;
        }
    }

    public double getVideoDuration(Path input)
            throws IOException, InterruptedException {

        validateInput(input);

        List<String> command = List.of(
                ffprobeCommand,
                "-v", "error",
                "-show_entries", "format=duration",
                "-of", "default=noprint_wrappers=1:nokey=1",
                input.toAbsolutePath().toString()
        );

        ProcessResult res = runProcessCapture(command, 30, "FFprobe timed out.");
        String result = res.output().trim();

        if (res.exitCode() != 0) {
            throw new IOException("Could not read video duration: " + result);
        }

        return Double.parseDouble(result);
    }
}
