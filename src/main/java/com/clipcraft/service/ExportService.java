package com.clipcraft.service;

import com.clipcraft.dao.ExportHistoryDAO;
import com.clipcraft.dao.MediaFileDAO;
import com.clipcraft.model.ExportHistory;
import com.clipcraft.model.MediaFile;
import com.clipcraft.model.Project;
import com.clipcraft.model.TimelineClip;
import com.clipcraft.model.Track;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Multi-track timeline rendering & export engine.
 * Translates SQLite tracks, clips, transitions, color filters, styled text overlays,
 * and audio fades/volume into a single FFmpeg filter_complex command for both
 * fast 360p timeline previews and full MP4/MOV/MKV exports (logged in ExportHistory).
 */
public class ExportService {

    private final TimelineService timelineService = new TimelineService();
    private final MediaFileDAO mediaDAO = new MediaFileDAO();
    private final ExportHistoryDAO exportDAO = new ExportHistoryDAO();
    private final AppSettingsService settingsService = new AppSettingsService();

    private FFmpegService createFFmpegForProject(Project project) {
        return settingsService.createFFmpegServiceForUser(project.getUserId());
    }

    public Path exportProjectTimeline(
            Project project,
            String baseFilename,
            String resolution,
            int frameRate,
            String format)
            throws SQLException, IOException, InterruptedException {
        return exportProjectTimeline(project, baseFilename, resolution, frameRate, format, null);
    }

    public Path exportProjectTimeline(
            Project project,
            String baseFilename,
            String resolution,
            int frameRate,
            String format,
            Path customOutputDirectory)
            throws SQLException, IOException, InterruptedException {
        return exportProjectTimeline(project, baseFilename, resolution, frameRate, format, customOutputDirectory, null, null);
    }

    // === FULL TIMELINE EXPORT (MP4 / MOV / MKV) ===
    public Path exportProjectTimeline(
            Project project,
            String baseFilename,
            String resolution,
            int frameRate,
            String format,
            Path customOutputDirectory,
            FFmpegService.ProgressListener progressListener,
            AtomicBoolean cancelFlag)
            throws SQLException, IOException, InterruptedException {

        if (project == null) {
            throw new IllegalArgumentException("Project is required.");
        }

        if (baseFilename == null || baseFilename.isBlank()) {
            throw new IllegalArgumentException("Output filename is required.");
        }

        String safeBase = baseFilename.trim()
                .replaceAll("[\\\\/:*?\"<>|]", "_");

        String normalizedFormat = (format == null || format.isBlank())
                ? "MP4"
                : format.trim().toUpperCase(Locale.ROOT);

        String ext = switch (normalizedFormat) {
            case "MP4" -> "mp4";
            case "MOV" -> "mov";
            case "MKV" -> "mkv";
            default -> throw new IllegalArgumentException(
                    "Unsupported export format: " + normalizedFormat
            );
        };

        int[] dims = parseResolution(resolution);
        int width = dims[0];
        int height = dims[1];

        if (frameRate <= 0) {
            throw new IllegalArgumentException("Frame rate must be positive.");
        }

        List<Track> tracks = timelineService.getTracks(project.getProjectId());
        Map<Integer, MediaFile> mediaMap = new HashMap<>();
        for (MediaFile m : mediaDAO.getMediaByProject(project.getProjectId())) {
            mediaMap.put(m.getMediaId(), m);
        }

        List<TrackClips> trackClipsList = new ArrayList<>();
        double totalDuration = collectRenderableTracks(tracks, trackClipsList);

        if (totalDuration <= 0) {
            throw new IllegalArgumentException(
                    "No visible or unmuted clips to export. Add clips or unhide/unmute a track first."
            );
        }

        Path exportsDir = customOutputDirectory != null
                ? customOutputDirectory.toAbsolutePath()
                : Path.of(project.getProjectPath(), "Exports").toAbsolutePath();
        Files.createDirectories(exportsDir);

        String outputFilename = safeBase.toLowerCase(Locale.ROOT).endsWith("." + ext)
                ? safeBase
                : safeBase + "." + ext;

        Path outputPath = exportsDir.resolve(outputFilename);
        if (Files.exists(outputPath)) {
            String stem = outputFilename.substring(0, outputFilename.length() - ext.length() - 1);
            outputFilename = stem + "_" + System.currentTimeMillis() + "." + ext;
            outputPath = exportsDir.resolve(outputFilename);
        }

        int exportId = exportDAO.addExport(
                project.getProjectId(),
                outputFilename,
                outputPath.toAbsolutePath().toString(),
                width + "x" + height,
                frameRate,
                normalizedFormat,
                "RENDERING"
        );

        FFmpegService ffmpegService = createFFmpegForProject(project);

        try {
            List<String> command = buildExportCommand(
                    ffmpegService,
                    trackClipsList,
                    mediaMap,
                    width,
                    height,
                    frameRate,
                    totalDuration,
                    outputPath
            );

            ffmpegService.prepareOutput(outputPath);
            ffmpegService.runCommand(command, totalDuration, progressListener, cancelFlag);
            exportDAO.updateExportStatus(exportId, "COMPLETED");

            return outputPath;

        } catch (CancellationException e) {
            try {
                Files.deleteIfExists(outputPath);
            } catch (IOException ignored) {
            }
            try {
                exportDAO.updateExportStatus(exportId, "CANCELLED");
            } catch (SQLException ignored) {
            }
            throw e;
        } catch (IOException | InterruptedException | RuntimeException e) {
            try {
                exportDAO.updateExportStatus(exportId, "FAILED");
            } catch (SQLException ignored) {
                // Keep original render error
            }
            throw e;
        }
    }

    public List<ExportHistory> getProjectExports(int projectId) throws SQLException {
        return exportDAO.getExportsByProject(projectId);
    }

    public Path renderTimelinePreview(Project project)
            throws SQLException, IOException, InterruptedException {
        return renderTimelinePreview(project, null, null);
    }

    // === FAST 360p FULL TIMELINE PREVIEW RENDER ===
    public Path renderTimelinePreview(
            Project project,
            FFmpegService.ProgressListener progressListener,
            AtomicBoolean cancelFlag)
            throws SQLException, IOException, InterruptedException {

        if (project == null) {
            throw new IllegalArgumentException("Project is required.");
        }

        List<Track> tracks = timelineService.getTracks(project.getProjectId());
        Map<Integer, MediaFile> mediaMap = new HashMap<>();
        for (MediaFile m : mediaDAO.getMediaByProject(project.getProjectId())) {
            mediaMap.put(m.getMediaId(), m);
        }

        List<TrackClips> trackClipsList = new ArrayList<>();
        double totalDuration = collectRenderableTracks(tracks, trackClipsList);

        if (totalDuration <= 0) {
            throw new IllegalArgumentException(
                    "No visible or unmuted clips to preview. Add clips or unhide/unmute a track first."
            );
        }

        Path previewPath = Path.of(project.getProjectPath(), "ProjectData", "Temp", "timeline_preview.mp4");
        FFmpegService ffmpegService = createFFmpegForProject(project);

        List<String> command = buildExportCommand(
                ffmpegService,
                trackClipsList,
                mediaMap,
                640,
                360,
                24,
                totalDuration,
                previewPath
        );

        // Use ultrafast preset for quick preview rendering
        int presetIdx = command.indexOf("-preset");
        if (presetIdx >= 0 && presetIdx + 1 < command.size()) {
            command.set(presetIdx + 1, "ultrafast");
        }

        ffmpegService.prepareOutput(previewPath);
        try {
            ffmpegService.runCommand(command, totalDuration, progressListener, cancelFlag);
            return previewPath;
        } catch (CancellationException e) {
            try {
                Files.deleteIfExists(previewPath);
            } catch (IOException ignored) {
            }
            throw e;
        }
    }

    private double collectRenderableTracks(List<Track> tracks, List<TrackClips> out)
            throws SQLException {
        double totalDuration = 0.0;
        java.util.Set<Integer> visibleVideoTracksWithClips = new java.util.HashSet<>();

        // First pass: collect visible VIDEO tracks and unmuted AUDIO tracks
        for (Track track : tracks) {
            String type = track.getTrackType().toUpperCase(Locale.ROOT);
            if ("OVERLAY".equals(type)) {
                continue;
            }
            if ("VIDEO".equals(type) && !track.isVisible()) {
                continue;
            }
            if ("AUDIO".equals(type) && track.isMuted()) {
                continue;
            }

            List<TimelineClip> clips = timelineService.getClips(track.getTrackId());
            if (!clips.isEmpty()) {
                out.add(new TrackClips(track, clips));
                if ("VIDEO".equals(type)) {
                    visibleVideoTracksWithClips.add(track.getTrackId());
                }
                for (TimelineClip clip : clips) {
                    totalDuration = Math.max(totalDuration, clip.getStartTime() + clip.getDuration());
                }
            }
        }

        // Second pass: collect visible OVERLAY tracks
        for (Track track : tracks) {
            if (!"OVERLAY".equalsIgnoreCase(track.getTrackType()) || !track.isVisible()) {
                continue;
            }
            List<TimelineClip> clips = timelineService.getClips(track.getTrackId());
            if (!clips.isEmpty()) {
                out.add(new TrackClips(track, clips));
                for (TimelineClip clip : clips) {
                    if (clip.getTargetTrackId() == null
                            || visibleVideoTracksWithClips.contains(clip.getTargetTrackId())) {
                        totalDuration = Math.max(totalDuration, clip.getStartTime() + clip.getDuration());
                    }
                }
            }
        }

        return totalDuration;
    }

    // === FFMPEG FILTER_COMPLEX GRAPH BUILDER (VIDEO + XFADE + FILTERS + TEXT + AUDIO MIX) ===
    private List<String> buildExportCommand(
            FFmpegService ffmpegService,
            List<TrackClips> trackClipsList,
            Map<Integer, MediaFile> mediaMap,
            int width,
            int height,
            int fps,
            double totalDuration,
            Path outputPath)
            throws IOException, InterruptedException {

        List<String> command = new ArrayList<>();
        command.add(ffmpegService.getFfmpegCommand());
        command.add("-y");

        List<String> filterSteps = new ArrayList<>();

        // Base canvas video stream
        filterSteps.add(String.format(
                Locale.US,
                "color=c=black:s=%dx%d:r=%d:d=%.3f[v0]",
                width, height, fps, totalDuration
        ));

        // Separate text clips into track-targeted texts vs global overlay texts
        Map<Integer, List<TimelineClip>> textsByTargetTrack = new HashMap<>();
        List<TimelineClip> globalTextClips = new ArrayList<>();
        for (TrackClips tc : trackClipsList) {
            for (TimelineClip clip : tc.clips()) {
                if ("TEXT".equalsIgnoreCase(clip.getClipType())) {
                    if (clip.getTargetTrackId() != null) {
                        textsByTargetTrack
                                .computeIfAbsent(clip.getTargetTrackId(), k -> new ArrayList<>())
                                .add(clip);
                    } else {
                        globalTextClips.add(clip);
                    }
                }
            }
        }

        String fontArg = resolveDrawtextFontArg();
        int inputIndex = 0;
        int videoStage = 0;
        int transitionCounter = 0;
        List<String> audioLabels = new ArrayList<>();

        for (TrackClips tc : trackClipsList) {
            Track track = tc.track();
            if ("OVERLAY".equalsIgnoreCase(track.getTrackType())) {
                continue;
            }

            List<double[]> trackVideoIntervals = new ArrayList<>();
            List<TimelineClip> orderedClips = new ArrayList<>(tc.clips());
            orderedClips.sort(Comparator.comparingDouble(TimelineClip::getStartTime));

            // Active contiguous visual segment on this VIDEO track (enables FFmpeg xfade transitions between adjacent clips)
            String activeSegLabel = null;
            double activeSegStart = 0.0;
            double activeSegDuration = 0.0;
            boolean activeSegHasAlpha = false;

            for (TimelineClip clip : orderedClips) {
                String type = clip.getClipType().toUpperCase(Locale.ROOT);

                if ("TEXT".equals(type) || clip.getMediaId() == null) {
                    continue;
                }

                MediaFile media = mediaMap.get(clip.getMediaId());
                if (media == null) {
                    throw new IOException("Missing media record for clip: " + clip.getClipName());
                }

                Path mediaPath = Path.of(media.getFilePath());
                ffmpegService.validateInput(mediaPath);

                double startTime = clip.getStartTime();
                double duration = clip.getDuration();
                double endTime = startTime + duration;
                double sourceIn = clip.getSourceIn();

                if ("IMAGE".equals(type) || "VIDEO".equals(type)) {
                    if ("IMAGE".equals(type)) {
                        command.add("-loop");
                        command.add("1");
                        command.add("-t");
                        command.add(String.format(Locale.US, "%.3f", duration));
                        command.add("-i");
                        command.add(mediaPath.toAbsolutePath().toString());
                    } else {
                        command.add("-i");
                        command.add(mediaPath.toAbsolutePath().toString());
                    }

                    String clipV = "vc" + inputIndex;
                    String visualFilterSuffix = buildVisualFilterSuffix(clip);
                    if ("IMAGE".equals(type)) {
                        filterSteps.add(String.format(
                                Locale.US,
                                "[%d:v]scale=%d:%d:force_original_aspect_ratio=decrease," +
                                        "pad=%d:%d:(ow-iw)/2:(oh-ih)/2,setsar=1,fps=%d%s,format=yuv420p," +
                                        "settb=1/%d,setpts=PTS-STARTPTS[%s]",
                                inputIndex, width, height, width, height, fps, visualFilterSuffix, fps, clipV
                        ));
                    } else {
                        filterSteps.add(String.format(
                                Locale.US,
                                "[%d:v]trim=start=%.3f:duration=%.3f," +
                                        "scale=%d:%d:force_original_aspect_ratio=decrease," +
                                        "pad=%d:%d:(ow-iw)/2:(oh-ih)/2,setsar=1,fps=%d%s,format=yuv420p," +
                                        "settb=1/%d,setpts=PTS-STARTPTS[%s]",
                                inputIndex, sourceIn, duration,
                                width, height, width, height, fps, visualFilterSuffix, fps, clipV
                        ));
                    }

                    boolean canXfadeWithPrev = activeSegLabel != null
                            && clip.hasTransition()
                            && Math.abs(startTime - (activeSegStart + activeSegDuration)) <= 0.15
                            && duration > 0.20
                            && activeSegDuration > 0.10;

                    if (canXfadeWithPrev) {
                        double transDur = Math.min(clip.getTransitionDuration(), Math.max(0.15, duration - 0.05));
                        String xfadeName = toFfmpegXfadeName(clip.getTransitionType());
                        String segPad = "vpad" + transitionCounter;
                        String segMerged = "vxf" + transitionCounter;
                        transitionCounter++;

                        // Pad previous segment tail by transDur so clip B starts at its exact timeline timestamp
                        // (zero drift, 100% audio & text sync!)
                        filterSteps.add(String.format(
                                Locale.US,
                                "[%s]format=yuv420p,tpad=stop_mode=clone:stop_duration=%.3f,fps=%d,settb=1/%d,setpts=PTS-STARTPTS[%s]",
                                activeSegLabel, transDur, fps, fps, segPad
                        ));
                        filterSteps.add(String.format(
                                Locale.US,
                                "[%s][%s]xfade=transition=%s:duration=%.3f:offset=%.3f,format=yuv420p,settb=1/%d[%s]",
                                segPad, clipV, xfadeName, transDur, activeSegDuration, fps, segMerged
                        ));

                        activeSegLabel = segMerged;
                        activeSegDuration += duration;
                        activeSegHasAlpha = false;
                    } else {
                        // Flush previous visual segment onto main canvas first
                        if (activeSegLabel != null) {
                            videoStage = flushVisualSegment(
                                    filterSteps, activeSegLabel, activeSegStart, activeSegDuration, videoStage, transitionCounter++
                            );
                        }

                        // Start new visual segment (apply standalone intro transition if configured)
                        activeSegStart = startTime;
                        activeSegDuration = duration;
                        activeSegHasAlpha = false;

                        if (clip.hasTransition() && duration > 0.20) {
                            double transDur = Math.min(clip.getTransitionDuration(), Math.max(0.15, duration - 0.05));
                            String transType = clip.getTransitionType().toUpperCase(Locale.ROOT);
                            String introLabel = "vintro" + transitionCounter++;

                            if ("FADE".equals(transType) || "DISSOLVE".equals(transType)) {
                                // Smooth alpha fade-in over whatever layer is underneath (or black)
                                filterSteps.add(String.format(
                                        Locale.US,
                                        "[%s]format=yuva420p,fade=t=in:st=0:d=%.3f:alpha=1[%s]",
                                        clipV, transDur, introLabel
                                ));
                                activeSegLabel = introLabel;
                                activeSegHasAlpha = true;
                            } else if ("FADEBLACK".equals(transType)) {
                                filterSteps.add(String.format(
                                        Locale.US,
                                        "[%s]fade=t=in:st=0:d=%.3f,format=yuv420p,settb=1/%d[%s]",
                                        clipV, transDur, fps, introLabel
                                ));
                                activeSegLabel = introLabel;
                            } else {
                                // Standalone wipe/slide intro from black (offset=0 preserves exact duration!)
                                String blkLabel = "vblk" + transitionCounter++;
                                filterSteps.add(String.format(
                                        Locale.US,
                                        "color=c=black:s=%dx%d:r=%d:d=%.3f,format=yuv420p,settb=1/%d[%s]",
                                        width, height, fps, transDur, fps, blkLabel
                                ));
                                filterSteps.add(String.format(
                                        Locale.US,
                                        "[%s][%s]xfade=transition=%s:duration=%.3f:offset=0,format=yuv420p,settb=1/%d[%s]",
                                        blkLabel, clipV, toFfmpegXfadeName(transType), transDur, fps, introLabel
                                ));
                                activeSegLabel = introLabel;
                            }
                        } else {
                            activeSegLabel = clipV;
                        }
                    }

                    trackVideoIntervals.add(new double[]{startTime, endTime});

                    if ("VIDEO".equals(type) && !track.isMuted() && ffmpegService.hasAudioStream(mediaPath)) {
                        String clipA = "ac" + inputIndex;
                        filterSteps.add(buildAudioFilterStep(inputIndex, clip, clipA));
                        audioLabels.add("[" + clipA + "]");
                    }

                    inputIndex++;
                } else if ("AUDIO".equals(type)) {
                    command.add("-i");
                    command.add(mediaPath.toAbsolutePath().toString());

                    if (!track.isMuted() && ffmpegService.hasAudioStream(mediaPath)) {
                        String clipA = "ac" + inputIndex;
                        filterSteps.add(buildAudioFilterStep(inputIndex, clip, clipA));
                        audioLabels.add("[" + clipA + "]");
                    }

                    inputIndex++;
                }
            }

            // Flush final pending visual segment on this track
            if (activeSegLabel != null) {
                videoStage = flushVisualSegment(
                        filterSteps, activeSegLabel, activeSegStart, activeSegDuration, videoStage, transitionCounter++
                );
            }

            // Draw text overlays targeted specifically to this video track right onto its layer
            if ("VIDEO".equalsIgnoreCase(track.getTrackType()) && !trackVideoIntervals.isEmpty()) {
                List<TimelineClip> targetedTexts = textsByTargetTrack.get(track.getTrackId());
                if (targetedTexts != null && !targetedTexts.isEmpty()) {
                    videoStage = appendTextOverlays(
                            filterSteps, targetedTexts, trackVideoIntervals, fontArg, height, videoStage
                    );
                }
            }
        }

        // Apply global text overlays on top of the final composited video
        if (!globalTextClips.isEmpty()) {
            videoStage = appendTextOverlays(
                    filterSteps, globalTextClips, null, fontArg, height, videoStage
            );
        }

        String finalVideoLabel = "[v" + videoStage + "]";
        String finalAudioLabel = null;

        if (audioLabels.size() == 1) {
            finalAudioLabel = audioLabels.get(0);
        } else if (audioLabels.size() > 1) {
            filterSteps.add(String.join("", audioLabels)
                    + "amix=inputs=" + audioLabels.size()
                    + ":duration=longest:dropout_transition=0:normalize=0[aout]");
            finalAudioLabel = "[aout]";
        }

        command.add("-filter_complex");
        command.add(String.join(";", filterSteps));
        command.add("-map");
        command.add(finalVideoLabel);

        if (finalAudioLabel != null) {
            command.add("-map");
            command.add(finalAudioLabel);
            command.add("-c:a");
            command.add("aac");
        } else {
            command.add("-an");
        }

        command.add("-c:v");
        command.add("libx264");
        command.add("-preset");
        command.add("veryfast");
        command.add("-pix_fmt");
        command.add("yuv420p");
        command.add("-t");
        command.add(String.format(Locale.US, "%.3f", totalDuration));
        command.add(outputPath.toAbsolutePath().toString());

        return command;
    }

    private int flushVisualSegment(
            List<String> filterSteps,
            String segLabel,
            double segStart,
            double segDuration,
            int videoStage,
            int shiftId) {
        String shifted = "vsh" + shiftId;
        String nextV = "v" + (videoStage + 1);
        double segEnd = segStart + segDuration;
        filterSteps.add(String.format(
                Locale.US,
                "[%s]setpts=PTS-STARTPTS+%.3f/TB[%s]",
                segLabel, segStart, shifted
        ));
        filterSteps.add(String.format(
                Locale.US,
                "[v%d][%s]overlay=0:0:enable='between(t,%.3f,%.3f)':eof_action=pass[%s]",
                videoStage, shifted, segStart, segEnd, nextV
        ));
        return videoStage + 1;
    }

    private String buildVisualFilterSuffix(TimelineClip clip) {
        if (clip == null || !clip.hasVisualFilter()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        String preset = clip.getFilterPreset() != null
                ? clip.getFilterPreset().trim().toUpperCase(Locale.ROOT)
                : "NONE";

        double b = clip.getBrightness();
        double c = clip.getContrast();
        double s = clip.getSaturation();
        double blur = clip.getBlur();

        if (Math.abs(b) > 0.005 || Math.abs(c - 1.0) > 0.005 || Math.abs(s - 1.0) > 0.005) {
            sb.append(String.format(
                    Locale.US,
                    ",eq=brightness=%.3f:contrast=%.3f:saturation=%.3f",
                    b, c, s
            ));
        }

        switch (preset) {
            case "WARM" -> sb.append(",colorbalance=rs=0.06:gs=0.01:bs=-0.06:rm=0.05:bm=-0.05");
            case "COOL" -> sb.append(",colorbalance=rs=-0.06:gs=0.01:bs=0.07:rm=-0.04:bm=0.06");
            case "VINTAGE" -> sb.append(",colorchannelmixer=0.605:0.499:0.123:0:0.227:0.796:0.109:0:0.177:0.347:0.435");
            default -> {
            }
        }

        if (blur > 0.05) {
            double sigma = Math.max(0.4, Math.min(12.0, blur * 0.85));
            sb.append(String.format(Locale.US, ",gblur=sigma=%.2f", sigma));
        }

        return sb.toString();
    }

    private String toFfmpegXfadeName(String transitionType) {
        if (transitionType == null) return "fade";
        return switch (transitionType.trim().toUpperCase(Locale.ROOT)) {
            case "FADEBLACK" -> "fadeblack";
            case "WIPELEFT" -> "wipeleft";
            case "WIPERIGHT" -> "wiperight";
            case "SLIDELEFT" -> "slideleft";
            case "SLIDERIGHT" -> "slideright";
            case "DISSOLVE" -> "dissolve";
            default -> "fade";
        };
    }

    private int[] parseResolution(String resolution) {
        String trimmed = resolution == null ? "" : resolution.trim();
        if (!trimmed.matches("\\d+x\\d+")) {
            throw new IllegalArgumentException(
                    "Invalid resolution format. Expected WIDTHxHEIGHT (e.g. 1280x720)."
            );
        }

        String[] parts = trimmed.split("x");
        int w = Integer.parseInt(parts[0]);
        int h = Integer.parseInt(parts[1]);

        if (w <= 0 || h <= 0 || w % 2 != 0 || h % 2 != 0) {
            throw new IllegalArgumentException(
                    "Resolution width and height must be positive even numbers (e.g. 1280x720)."
            );
        }

        return new int[]{w, h};
    }

    private String resolveDrawtextFontArg() {
        return resolveDrawtextFontArg(TimelineClip.DEFAULT_FONT_FAMILY);
    }

    private String resolveDrawtextFontArg(String fontFamily) {
        String key = fontFamily == null ? "" : fontFamily.trim().toLowerCase(Locale.ROOT);
        List<String> preferred = switch (key) {
            case "arial" -> List.of("C:/Windows/Fonts/arial.ttf");
            case "arial bold" -> List.of("C:/Windows/Fonts/arialbd.ttf", "C:/Windows/Fonts/arial.ttf");
            case "arial italic" -> List.of("C:/Windows/Fonts/ariali.ttf", "C:/Windows/Fonts/arial.ttf");
            case "impact" -> List.of("C:/Windows/Fonts/impact.ttf");
            case "georgia" -> List.of("C:/Windows/Fonts/georgiab.ttf", "C:/Windows/Fonts/georgia.ttf");
            case "times new roman" -> List.of("C:/Windows/Fonts/timesbd.ttf", "C:/Windows/Fonts/times.ttf");
            case "segoe ui" -> List.of("C:/Windows/Fonts/segoeuib.ttf", "C:/Windows/Fonts/segoeui.ttf");
            case "trebuchet ms" -> List.of("C:/Windows/Fonts/trebucbd.ttf", "C:/Windows/Fonts/trebuc.ttf");
            case "consolas" -> List.of("C:/Windows/Fonts/consolab.ttf", "C:/Windows/Fonts/consola.ttf");
            case "ink free" -> List.of("C:/Windows/Fonts/Inkfree.ttf");
            case "comic sans ms" -> List.of("C:/Windows/Fonts/comicbd.ttf", "C:/Windows/Fonts/comic.ttf");
            default -> List.of();
        };

        for (String candidate : preferred) {
            if (Files.exists(Path.of(candidate))) {
                String escaped = candidate.replace(":", "\\:");
                return "fontfile='" + escaped + "':";
            }
        }

        List<String> fallbacks = List.of(
                "C:/Windows/Fonts/arialbd.ttf",
                "C:/Windows/Fonts/arial.ttf",
                "C:/Windows/Fonts/segoeui.ttf",
                "/System/Library/Fonts/Supplemental/Arial.ttf",
                "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
        );

        for (String candidate : fallbacks) {
            if (Files.exists(Path.of(candidate))) {
                String escaped = candidate.replace(":", "\\:");
                return "fontfile='" + escaped + "':";
            }
        }

        return "";
    }

    private int appendTextOverlays(
            List<String> filterSteps,
            List<TimelineClip> textClips,
            List<double[]> activeTrackIntervals,
            String fontArg,
            int height,
            int videoStage) {

        String trackMask = null;
        if (activeTrackIntervals != null && !activeTrackIntervals.isEmpty()) {
            List<String> parts = new ArrayList<>();
            for (double[] interval : activeTrackIntervals) {
                parts.add(String.format(Locale.US, "between(t,%.3f,%.3f)", interval[0], interval[1]));
            }
            trackMask = "(" + String.join("+", parts) + ")";
        }

        for (TimelineClip textClip : textClips) {
            String content = textClip.getTextContent();
            if (content == null || content.isBlank()) {
                continue;
            }

            double startTime = textClip.getStartTime();
            double endTime = startTime + textClip.getDuration();
            String nextV = "v" + (videoStage + 1);

            int scaledFontSize = Math.max(
                    12,
                    (int) Math.round(textClip.getFontSize() * (height / 720.0))
            );
            String clipFontArg = resolveDrawtextFontArg(textClip.getFontFamily());
            if (clipFontArg.isEmpty()) {
                clipFontArg = fontArg;
            }
            String ffmpegColor = toFfmpegColor(textClip.getTextColor());
            String xyExpr = buildTextPositionExpr(textClip, height);
            String bgOrShadowArg = textClip.isTextBgEnabled()
                    ? String.format(
                            Locale.US,
                            "box=1:boxcolor=%s@0.60:boxborderw=%d",
                            toFfmpegColor(textClip.getTextBgColor()),
                            Math.max(6, scaledFontSize / 4)
                    )
                    : "box=0:shadowcolor=black@0.75:shadowx=2:shadowy=2";

            String baseEnable = String.format(Locale.US, "between(t,%.3f,%.3f)", startTime, endTime);
            String enableExpr = trackMask != null
                    ? baseEnable + "*" + trackMask
                    : baseEnable;

            filterSteps.add(String.format(
                    Locale.US,
                    "[v%d]drawtext=%stext='%s':fontcolor=%s:fontsize=%d:%s:%s:" +
                            "enable='%s'[%s]",
                    videoStage,
                    clipFontArg,
                    escapeDrawtext(content),
                    ffmpegColor,
                    scaledFontSize,
                    bgOrShadowArg,
                    xyExpr,
                    enableExpr,
                    nextV
            ));

            videoStage++;
        }

        return videoStage;
    }

    private String buildAudioFilterStep(int inputIndex, TimelineClip clip, String outputLabel) {
        double sourceIn = clip.getSourceIn();
        double duration = clip.getDuration();
        double startTime = clip.getStartTime();
        double volume = clip.getVolume();
        double fadeIn = Math.min(clip.getFadeIn(), duration);
        double fadeOut = Math.min(clip.getFadeOut(), duration);

        StringBuilder chain = new StringBuilder();
        chain.append(String.format(
                Locale.US,
                "[%d:a]atrim=start=%.3f:duration=%.3f,asetpts=PTS-STARTPTS",
                inputIndex, sourceIn, duration
        ));

        if (Math.abs(volume - 1.0) > 0.001) {
            chain.append(String.format(Locale.US, ",volume=%.3f", Math.max(0.0, volume)));
        }

        if (fadeIn > 0.001) {
            chain.append(String.format(Locale.US, ",afade=t=in:st=0:d=%.3f", fadeIn));
        }

        if (fadeOut > 0.001) {
            double fadeOutStart = Math.max(0.0, duration - fadeOut);
            chain.append(String.format(Locale.US, ",afade=t=out:st=%.3f:d=%.3f", fadeOutStart, fadeOut));
        }

        long delayMs = Math.round(startTime * 1000.0);
        if (delayMs > 0) {
            chain.append(",adelay=").append(delayMs).append(":all=1");
        }

        chain.append('[').append(outputLabel).append(']');
        return chain.toString();
    }

    private String toFfmpegColor(String hexColor) {
        if (hexColor == null || !hexColor.trim().matches("#?[0-9a-fA-F]{6}")) {
            return "white";
        }
        String clean = hexColor.trim().startsWith("#")
                ? hexColor.trim().substring(1)
                : hexColor.trim();
        return "0x" + clean.toUpperCase(Locale.ROOT);
    }

    private String buildTextPositionExpr(TimelineClip clip, int frameHeight) {
        int margin = Math.max(12, frameHeight / 20);
        String pos = clip.getTextPosition() == null
                ? "BOTTOM"
                : clip.getTextPosition().trim().toUpperCase(Locale.ROOT);

        if ("CUSTOM".equals(pos)) {
            double nx = Math.max(0.04, Math.min(0.96, clip.getTextX()));
            double ny = Math.max(0.04, Math.min(0.96, clip.getTextY()));
            return String.format(
                    Locale.US,
                    "x=max(%d\\,min(w-text_w-%d\\,w*%.4f-text_w/2)):y=max(%d\\,min(h-text_h-%d\\,h*%.4f-text_h/2))",
                    margin, margin, nx,
                    margin, margin, ny
            );
        }

        return switch (pos) {
            case "TOP" -> "x=(w-text_w)/2:y=" + margin;
            case "CENTER" -> "x=(w-text_w)/2:y=(h-text_h)/2";
            case "TOP_LEFT" -> "x=" + margin + ":y=" + margin;
            case "TOP_RIGHT" -> "x=w-text_w-" + margin + ":y=" + margin;
            case "BOTTOM_LEFT" -> "x=" + margin + ":y=h-text_h-" + margin;
            case "BOTTOM_RIGHT" -> "x=w-text_w-" + margin + ":y=h-text_h-" + margin;
            default -> "x=(w-text_w)/2:y=h-text_h-" + margin;
        };
    }

    private String escapeDrawtext(String text) {
        return text
                .replace("\\", "\\\\")
                .replace(":", "\\:")
                .replace("'", "\\'")
                .replace("%", "\\%")
                .replace(",", "\\,");
    }

    private record TrackClips(Track track, List<TimelineClip> clips) {
    }
}
