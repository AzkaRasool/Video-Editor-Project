
package com.clipcraft.service;

import com.clipcraft.dao.TrackDAO;
import com.clipcraft.dao.TimelineClipDAO;
import com.clipcraft.model.MediaFile;
import com.clipcraft.model.TimelineClip;
import com.clipcraft.model.Track;

import java.sql.SQLException;
import java.util.List;

/**
 * Core multi-track timeline business logic: managing tracks, placing clips, moving,
 * trimming, splitting, styled text overlays, audio volume/fades, transitions, and color filters.
 */
public class TimelineService {

    private final TrackDAO trackDAO = new TrackDAO();
    private final TimelineClipDAO clipDAO = new TimelineClipDAO();

    public void createDefaultTracks(int projectId) throws SQLException {

        List<Track> existing = trackDAO.getTracksByProject(projectId);

        if (!existing.isEmpty()) {
            return;
        }

        trackDAO.createTrack(projectId, "Video 1", "VIDEO", 1);
        trackDAO.createTrack(projectId, "Video 2", "VIDEO", 2);
        trackDAO.createTrack(projectId, "Audio 1", "AUDIO", 3);
        trackDAO.createTrack(projectId, "Audio 2", "AUDIO", 4);
        trackDAO.createTrack(projectId, "Overlay", "OVERLAY", 5);
    }

    public List<Track> getTracks(int projectId) throws SQLException {
        return trackDAO.getTracksByProject(projectId);
    }

    public int addTrack(int projectId, String trackType) throws SQLException {
        String normalizedType = trackType == null ? "" : trackType.trim().toUpperCase(java.util.Locale.ROOT);
        if (!normalizedType.equals("VIDEO") && !normalizedType.equals("AUDIO")) {
            throw new IllegalArgumentException("Only VIDEO or AUDIO tracks can be added.");
        }

        List<Track> existing = trackDAO.getTracksByProject(projectId);
        int maxOrder = 0;
        java.util.Set<String> names = new java.util.HashSet<>();
        for (Track t : existing) {
            maxOrder = Math.max(maxOrder, t.getTrackOrder());
            names.add(t.getTrackName().toLowerCase(java.util.Locale.ROOT));
        }

        String prefix = normalizedType.equals("VIDEO") ? "Video " : "Audio ";
        int index = 1;
        while (names.contains((prefix + index).toLowerCase(java.util.Locale.ROOT))) {
            index++;
        }

        return trackDAO.createTrack(projectId, prefix + index, normalizedType, maxOrder + 1);
    }

    public void deleteTrack(int projectId, Track track) throws SQLException {
        if (track == null) {
            throw new IllegalArgumentException("Select a track to remove.");
        }
        if ("OVERLAY".equalsIgnoreCase(track.getTrackType())) {
            throw new IllegalArgumentException("The Overlay track cannot be deleted.");
        }

        List<Track> all = trackDAO.getTracksByProject(projectId);
        long sameTypeCount = all.stream()
                .filter(t -> track.getTrackType().equalsIgnoreCase(t.getTrackType()))
                .count();
        if (sameTypeCount <= 1) {
            throw new IllegalArgumentException("You must keep at least one " + track.getTrackType() + " track.");
        }

        List<TimelineClip> clips = clipDAO.getClipsByTrack(track.getTrackId());
        if (!clips.isEmpty()) {
            throw new IllegalArgumentException(
                    "Remove the " + clips.size() + " clip(s) on '" + track.getTrackName()
                            + "' before deleting this track."
            );
        }

        trackDAO.deleteTrack(track.getTrackId());
    }

    public void setTrackVisible(int trackId, boolean visible) throws SQLException {
        trackDAO.setTrackVisible(trackId, visible);
    }

    public void setTrackMuted(int trackId, boolean muted) throws SQLException {
        trackDAO.setTrackMuted(trackId, muted);
    }

    public List<TimelineClip> getClips(int trackId) throws SQLException {
        return clipDAO.getClipsByTrack(trackId);
    }

    public TimelineClip getClipById(int clipId) throws SQLException {
        return clipDAO.getClipById(clipId);
    }

    public double getNextTrackStartTime(int trackId) throws SQLException {
        double maxEnd = 0.0;
        for (TimelineClip clip : clipDAO.getClipsByTrack(trackId)) {
            maxEnd = Math.max(maxEnd, clip.getStartTime() + clip.getDuration());
        }
        return Math.round(maxEnd * 100.0) / 100.0;
    }

    public int addMediaToTimeline(MediaFile media,
                                  Track track,
                                  double startTime)
            throws SQLException {
        return addMediaToTimeline(media, track, startTime, 5.0);
    }

    public int addMediaToTimeline(MediaFile media,
                                  Track track,
                                  double startTime,
                                  double defaultImageDuration)
            throws SQLException {

        if (media == null || track == null) {
            throw new IllegalArgumentException("Select media and track.");
        }

        if (startTime < 0) {
            throw new IllegalArgumentException("Start time cannot be negative.");
        }

        String mediaType = media.getMediaType().toUpperCase();

        String clipType;

        if (mediaType.equals("VIDEO")) {
            clipType = "VIDEO";
        } else if (mediaType.equals("AUDIO")) {
            clipType = "AUDIO";
        } else if (mediaType.equals("IMAGE")) {
            clipType = "IMAGE";
        } else {
            throw new IllegalArgumentException("Unsupported media type.");
        }

        if (clipType.equals("AUDIO") &&
                !track.getTrackType().equals("AUDIO")) {
            throw new IllegalArgumentException(
                    "Audio media must be placed on an audio track.");
        }

        if (!clipType.equals("AUDIO") &&
                !track.getTrackType().equals("VIDEO")) {
            throw new IllegalArgumentException(
                    "Video and image media must be placed on a video track.");
        }

        double duration = media.getDuration();

        // Give images a default timeline duration from user settings (default 5s).
        if (clipType.equals("IMAGE") && duration <= 0) {
            duration = defaultImageDuration > 0 ? defaultImageDuration : 5.0;
        }

        if (duration <= 0) {
            throw new IllegalArgumentException(
                    "Media duration is unknown. Check the media file first.");
        }

        TimelineClip clip = new TimelineClip(
                0,
                track.getTrackId(),
                media.getMediaId(),
                clipType,
                media.getOriginalFilename(),
                startTime,
                0,
                duration,
                duration,
                0,
                null
        );

        return clipDAO.addClip(clip);
    }

    public void moveClip(TimelineClip clip,
                         double newStartTime)
            throws SQLException {

        if (clip == null || newStartTime < 0) {
            throw new IllegalArgumentException("Invalid clip position.");
        }

        clipDAO.updateClipPosition(
                clip.getClipId(),
                newStartTime,
                clip.getPositionIndex()
        );
    }

    public void trimClip(TimelineClip clip,
                         double newSourceIn,
                         double newSourceOut)
            throws SQLException {

        if (clip == null) {
            throw new IllegalArgumentException("Select a clip.");
        }

        double originalEnd = clip.getSourceOut() != null
                ? clip.getSourceOut()
                : clip.getSourceIn() + clip.getDuration();

        boolean flexibleDuration = "IMAGE".equalsIgnoreCase(clip.getClipType())
                || "TEXT".equalsIgnoreCase(clip.getClipType());

        if (newSourceIn < 0 ||
                newSourceOut <= newSourceIn ||
                (!flexibleDuration && newSourceOut > originalEnd + 0.0001)) {
            throw new IllegalArgumentException("Invalid trim range.");
        }

        double newDuration = newSourceOut - newSourceIn;

        clipDAO.updateClipTrim(
                clip.getClipId(),
                newSourceIn,
                newSourceOut,
                newDuration
        );
    }

    public void resizeClipOnTimeline(TimelineClip clip,
                                     double newStartTime,
                                     double newSourceIn,
                                     double newSourceOut,
                                     Double maxSourceDuration)
            throws SQLException {

        if (clip == null) {
            throw new IllegalArgumentException("Select a clip.");
        }

        if (!Double.isFinite(newStartTime) || newStartTime < 0) {
            throw new IllegalArgumentException("Start time cannot be negative.");
        }

        boolean flexibleDuration = "IMAGE".equalsIgnoreCase(clip.getClipType())
                || "TEXT".equalsIgnoreCase(clip.getClipType());

        double safeSourceIn = flexibleDuration ? 0.0 : Math.max(0.0, newSourceIn);
        double safeSourceOut = newSourceOut;

        if (!flexibleDuration && maxSourceDuration != null && maxSourceDuration > 0) {
            safeSourceOut = Math.min(safeSourceOut, maxSourceDuration);
        }

        double newDuration = Math.round((safeSourceOut - safeSourceIn) * 100.0) / 100.0;
        if (!Double.isFinite(newDuration) || newDuration < 0.20) {
            throw new IllegalArgumentException("Clip duration must be at least 0.20 seconds.");
        }

        safeSourceIn = Math.round(safeSourceIn * 100.0) / 100.0;
        safeSourceOut = Math.round((safeSourceIn + newDuration) * 100.0) / 100.0;
        double safeStart = Math.round(newStartTime * 100.0) / 100.0;

        clipDAO.updateClipPosition(clip.getClipId(), safeStart, clip.getPositionIndex());
        clipDAO.updateClipTrim(clip.getClipId(), safeSourceIn, safeSourceOut, newDuration);

        // Clamp audio fades if clip was trimmed shorter than existing fade durations
        if ("VIDEO".equalsIgnoreCase(clip.getClipType()) || "AUDIO".equalsIgnoreCase(clip.getClipType())) {
            double clampedIn = Math.min(clip.getFadeIn(), newDuration);
            double clampedOut = Math.min(clip.getFadeOut(), Math.max(0.0, newDuration - clampedIn));
            if (Math.abs(clampedIn - clip.getFadeIn()) > 0.001 || Math.abs(clampedOut - clip.getFadeOut()) > 0.001) {
                clipDAO.updateClipAudioSettings(clip.getClipId(), clip.getVolume(), clampedIn, clampedOut);
            }
        }
    }

    public int splitClip(TimelineClip clip,
                         double splitAtTimelineTime)
            throws SQLException {

        if (clip == null) {
            throw new IllegalArgumentException("Select a clip.");
        }

        double clipEnd = clip.getStartTime() + clip.getDuration();

        if (splitAtTimelineTime <= clip.getStartTime() ||
                splitAtTimelineTime >= clipEnd) {
            throw new IllegalArgumentException(
                    "Split point must be inside the clip.");
        }

        double firstDuration =
                splitAtTimelineTime - clip.getStartTime();

        double secondDuration = clip.getDuration() - firstDuration;

        double originalSourceOut = clip.getSourceOut() != null
                ? clip.getSourceOut()
                : clip.getSourceIn() + clip.getDuration();

        double splitSourcePoint = clip.getSourceIn() + firstDuration;

        // Shorten the first part (keep fade-in, reset fade-out on split boundary).
        clipDAO.updateClipTrim(
                clip.getClipId(),
                clip.getSourceIn(),
                splitSourcePoint,
                firstDuration
        );
        clipDAO.updateClipAudioSettings(
                clip.getClipId(),
                clip.getVolume(),
                Math.min(clip.getFadeIn(), firstDuration),
                0.0
        );

        // Create the second part (keep volume, text style, and fade-out).
        TimelineClip secondClip = new TimelineClip(
                0,
                clip.getTrackId(),
                clip.getMediaId(),
                clip.getClipType(),
                clip.getClipName() + " (Split)",
                splitAtTimelineTime,
                splitSourcePoint,
                originalSourceOut,
                secondDuration,
                clip.getPositionIndex() + 1,
                clip.getTextContent(),
                clip.getFontSize(),
                clip.getFontFamily(),
                clip.getTextColor(),
                clip.getTextPosition(),
                clip.getTextX(),
                clip.getTextY(),
                clip.isTextBgEnabled(),
                clip.getTextBgColor(),
                clip.getVolume(),
                0.0,
                Math.min(clip.getFadeOut(), secondDuration),
                clip.getTargetTrackId(),
                TimelineClip.DEFAULT_TRANSITION_TYPE,
                TimelineClip.DEFAULT_TRANSITION_DURATION,
                clip.getFilterPreset(),
                clip.getBrightness(),
                clip.getContrast(),
                clip.getSaturation(),
                clip.getBlur()
        );

        return clipDAO.addClip(secondClip);
    }

    public void deleteClip(int clipId) throws SQLException {
        clipDAO.deleteClip(clipId);
    }

    public int addTextOverlayToTimeline(Track track,
                                        String textContent,
                                        double startTime,
                                        double duration)
            throws SQLException {
        return addTextOverlayToTimeline(
                track,
                textContent,
                startTime,
                duration,
                TimelineClip.DEFAULT_FONT_SIZE,
                TimelineClip.DEFAULT_TEXT_COLOR,
                TimelineClip.DEFAULT_TEXT_POSITION
        );
    }

    public int addTextOverlayToTimeline(Track track,
                                        String textContent,
                                        double startTime,
                                        double duration,
                                        int fontSize,
                                        String textColor,
                                        String textPosition)
            throws SQLException {
        return addTextOverlayToTimeline(
                track, textContent, startTime, duration, fontSize, textColor, textPosition, null
        );
    }

    public int addTextOverlayToTimeline(Track track,
                                        String textContent,
                                        double startTime,
                                        double duration,
                                        int fontSize,
                                        String textColor,
                                        String textPosition,
                                        Integer targetTrackId)
            throws SQLException {
        double[] xy = TimelineClip.presetCoords(textPosition);
        return addTextOverlayToTimeline(
                track, textContent, startTime, duration,
                fontSize, textColor, textPosition, xy[0], xy[1], targetTrackId
        );
    }

    public int addTextOverlayToTimeline(Track track,
                                        String textContent,
                                        double startTime,
                                        double duration,
                                        int fontSize,
                                        String textColor,
                                        String textPosition,
                                        double textX,
                                        double textY,
                                        Integer targetTrackId)
            throws SQLException {
        return addTextOverlayToTimeline(
                track, textContent, startTime, duration,
                fontSize, TimelineClip.DEFAULT_FONT_FAMILY, textColor,
                textPosition, textX, textY,
                TimelineClip.DEFAULT_TEXT_BG_ENABLED, TimelineClip.DEFAULT_TEXT_BG_COLOR,
                targetTrackId
        );
    }

    public int addTextOverlayToTimeline(Track track,
                                        String textContent,
                                        double startTime,
                                        double duration,
                                        int fontSize,
                                        String fontFamily,
                                        String textColor,
                                        String textPosition,
                                        double textX,
                                        double textY,
                                        boolean textBgEnabled,
                                        String textBgColor,
                                        Integer targetTrackId)
            throws SQLException {

        if (track == null || !"OVERLAY".equalsIgnoreCase(track.getTrackType())) {
            throw new IllegalArgumentException(
                    "Text overlays must be placed on an OVERLAY track.");
        }

        if (textContent == null || textContent.isBlank()) {
            throw new IllegalArgumentException("Overlay text cannot be empty.");
        }

        if (startTime < 0) {
            throw new IllegalArgumentException("Start time cannot be negative.");
        }

        if (duration <= 0) {
            throw new IllegalArgumentException("Text duration must be positive.");
        }

        int safeFontSize = validateFontSize(fontSize);
        String safeFontFamily = normalizeFontFamily(fontFamily);
        String safeColor = normalizeHexColor(textColor);
        String safePosition = normalizeTextPosition(textPosition);
        double safeX = clampNormalized(textX, TimelineClip.DEFAULT_TEXT_X);
        double safeY = clampNormalized(textY, TimelineClip.DEFAULT_TEXT_Y);
        String safeBgColor = normalizeHexColor(textBgColor);

        String trimmed = textContent.trim();
        String preview = trimmed.length() > 24
                ? trimmed.substring(0, 24) + "..."
                : trimmed;

        TimelineClip clip = new TimelineClip(
                0,
                track.getTrackId(),
                null,
                "TEXT",
                "Text: " + preview,
                startTime,
                0,
                duration,
                duration,
                0,
                trimmed,
                safeFontSize,
                safeFontFamily,
                safeColor,
                safePosition,
                safeX,
                safeY,
                textBgEnabled,
                safeBgColor,
                TimelineClip.DEFAULT_VOLUME,
                0.0,
                0.0,
                targetTrackId
        );

        return clipDAO.addClip(clip);
    }

    public void updateTextOverlay(TimelineClip clip,
                                  String newTextContent,
                                  double newDuration)
            throws SQLException {
        updateTextOverlay(
                clip,
                newTextContent,
                clip != null ? clip.getStartTime() : 0.0,
                newDuration,
                clip != null ? clip.getFontSize() : TimelineClip.DEFAULT_FONT_SIZE,
                clip != null ? clip.getTextColor() : TimelineClip.DEFAULT_TEXT_COLOR,
                clip != null ? clip.getTextPosition() : TimelineClip.DEFAULT_TEXT_POSITION,
                clip != null ? clip.getTargetTrackId() : null
        );
    }

    public void updateTextOverlay(TimelineClip clip,
                                  String newTextContent,
                                  double newStartTime,
                                  double newDuration)
            throws SQLException {
        updateTextOverlay(
                clip,
                newTextContent,
                newStartTime,
                newDuration,
                clip != null ? clip.getFontSize() : TimelineClip.DEFAULT_FONT_SIZE,
                clip != null ? clip.getTextColor() : TimelineClip.DEFAULT_TEXT_COLOR,
                clip != null ? clip.getTextPosition() : TimelineClip.DEFAULT_TEXT_POSITION,
                clip != null ? clip.getTargetTrackId() : null
        );
    }

    public void updateTextOverlay(TimelineClip clip,
                                  String newTextContent,
                                  double newStartTime,
                                  double newDuration,
                                  int fontSize,
                                  String textColor,
                                  String textPosition)
            throws SQLException {
        updateTextOverlay(
                clip, newTextContent, newStartTime, newDuration,
                fontSize, textColor, textPosition,
                clip != null ? clip.getTargetTrackId() : null
        );
    }

    public void updateTextOverlay(TimelineClip clip,
                                  String newTextContent,
                                  double newStartTime,
                                  double newDuration,
                                  int fontSize,
                                  String textColor,
                                  String textPosition,
                                  Integer targetTrackId)
            throws SQLException {
        double[] xy = "CUSTOM".equalsIgnoreCase(textPosition) && clip != null
                ? new double[]{clip.getTextX(), clip.getTextY()}
                : TimelineClip.presetCoords(textPosition);
        updateTextOverlay(
                clip, newTextContent, newStartTime, newDuration,
                fontSize, textColor, textPosition, xy[0], xy[1], targetTrackId
        );
    }

    public void updateTextOverlay(TimelineClip clip,
                                  String newTextContent,
                                  double newStartTime,
                                  double newDuration,
                                  int fontSize,
                                  String textColor,
                                  String textPosition,
                                  double textX,
                                  double textY,
                                  Integer targetTrackId)
            throws SQLException {
        updateTextOverlay(
                clip, newTextContent, newStartTime, newDuration,
                fontSize, clip != null ? clip.getFontFamily() : TimelineClip.DEFAULT_FONT_FAMILY,
                textColor, textPosition, textX, textY,
                clip != null && clip.isTextBgEnabled(),
                clip != null ? clip.getTextBgColor() : TimelineClip.DEFAULT_TEXT_BG_COLOR,
                targetTrackId
        );
    }

    public void updateTextOverlay(TimelineClip clip,
                                  String newTextContent,
                                  double newStartTime,
                                  double newDuration,
                                  int fontSize,
                                  String fontFamily,
                                  String textColor,
                                  String textPosition,
                                  double textX,
                                  double textY,
                                  boolean textBgEnabled,
                                  String textBgColor,
                                  Integer targetTrackId)
            throws SQLException {

        if (clip == null || !"TEXT".equalsIgnoreCase(clip.getClipType())) {
            throw new IllegalArgumentException("Select a TEXT clip to update.");
        }

        if (newTextContent == null || newTextContent.isBlank()) {
            throw new IllegalArgumentException("Overlay text cannot be empty.");
        }

        if (newStartTime < 0) {
            throw new IllegalArgumentException("Start time cannot be negative.");
        }

        if (newDuration <= 0) {
            throw new IllegalArgumentException("Text duration must be positive.");
        }

        int safeFontSize = validateFontSize(fontSize);
        String safeFontFamily = normalizeFontFamily(fontFamily);
        String safeColor = normalizeHexColor(textColor);
        String safePosition = normalizeTextPosition(textPosition);
        double safeX = clampNormalized(textX, TimelineClip.DEFAULT_TEXT_X);
        double safeY = clampNormalized(textY, TimelineClip.DEFAULT_TEXT_Y);
        String safeBgColor = normalizeHexColor(textBgColor);

        clipDAO.updateClipTextStyle(
                clip.getClipId(),
                newTextContent.trim(),
                newDuration,
                safeFontSize,
                safeFontFamily,
                safeColor,
                safePosition,
                safeX,
                safeY,
                textBgEnabled,
                safeBgColor,
                targetTrackId
        );

        clipDAO.updateClipPosition(
                clip.getClipId(),
                newStartTime,
                clip.getPositionIndex()
        );
    }

    public void updateTextTransform(TimelineClip clip, String position, double textX, double textY, int fontSize)
            throws SQLException {
        if (clip == null || !"TEXT".equalsIgnoreCase(clip.getClipType())) {
            throw new IllegalArgumentException("Select a TEXT clip first.");
        }
        String safePosition = normalizeTextPosition(position);
        double safeX = clampNormalized(textX, TimelineClip.DEFAULT_TEXT_X);
        double safeY = clampNormalized(textY, TimelineClip.DEFAULT_TEXT_Y);
        int safeFontSize = validateFontSize(fontSize);
        clipDAO.updateClipTextTransform(clip.getClipId(), safePosition, safeX, safeY, safeFontSize);
    }

    public void updateTextPosition(TimelineClip clip, String position, double textX, double textY)
            throws SQLException {
        if (clip == null || !"TEXT".equalsIgnoreCase(clip.getClipType())) {
            throw new IllegalArgumentException("Select a TEXT clip first.");
        }
        String safePosition = normalizeTextPosition(position);
        double safeX = clampNormalized(textX, TimelineClip.DEFAULT_TEXT_X);
        double safeY = clampNormalized(textY, TimelineClip.DEFAULT_TEXT_Y);
        clipDAO.updateClipTextPosition(clip.getClipId(), safePosition, safeX, safeY);
    }

    public void updateClipAudio(TimelineClip clip,
                                double volume,
                                double fadeIn,
                                double fadeOut)
            throws SQLException {

        if (clip == null) {
            throw new IllegalArgumentException("Select a clip first.");
        }

        String type = clip.getClipType();
        if (!"VIDEO".equalsIgnoreCase(type) && !"AUDIO".equalsIgnoreCase(type)) {
            throw new IllegalArgumentException("Volume and fade controls apply only to VIDEO and AUDIO clips.");
        }

        if (!Double.isFinite(volume) || volume < 0.0 || volume > 2.0) {
            throw new IllegalArgumentException("Volume must be between 0% and 200%.");
        }

        if (!Double.isFinite(fadeIn) || fadeIn < 0.0) {
            throw new IllegalArgumentException("Fade-in duration cannot be negative.");
        }

        if (!Double.isFinite(fadeOut) || fadeOut < 0.0) {
            throw new IllegalArgumentException("Fade-out duration cannot be negative.");
        }

        if (fadeIn + fadeOut > clip.getDuration() + 0.0001) {
            throw new IllegalArgumentException(
                    String.format(java.util.Locale.US,
                            "Fade In + Fade Out (%.2fs) cannot exceed clip duration (%.2fs).",
                            fadeIn + fadeOut, clip.getDuration())
            );
        }

        clipDAO.updateClipAudioSettings(clip.getClipId(), volume, fadeIn, fadeOut);
    }

    public void updateClipTransition(TimelineClip clip,
                                     String transitionType,
                                     double transitionDuration)
            throws SQLException {

        if (clip == null) {
            throw new IllegalArgumentException("Select a clip first.");
        }

        String type = clip.getClipType();
        if (!"VIDEO".equalsIgnoreCase(type) && !"IMAGE".equalsIgnoreCase(type)) {
            throw new IllegalArgumentException("Transitions apply only to VIDEO and IMAGE clips.");
        }

        String normalized = transitionType == null ? "NONE" : transitionType.trim().toUpperCase(java.util.Locale.ROOT);
        normalized = switch (normalized) {
            case "FADE", "FADEBLACK", "WIPELEFT", "WIPERIGHT", "SLIDELEFT", "SLIDERIGHT", "DISSOLVE" -> normalized;
            default -> "NONE";
        };

        double safeDur;
        if ("NONE".equals(normalized)) {
            safeDur = 0.0;
        } else {
            if (!Double.isFinite(transitionDuration) || transitionDuration < 0.15 || transitionDuration > 3.0) {
                throw new IllegalArgumentException("Transition duration must be between 0.15s and 3.0s.");
            }
            safeDur = Math.min(transitionDuration, Math.max(0.15, clip.getDuration() - 0.05));
            safeDur = Math.round(safeDur * 100.0) / 100.0;
        }

        clipDAO.updateClipTransition(clip.getClipId(), normalized, safeDur);
    }

    public void updateClipFilter(TimelineClip clip,
                                 String filterPreset,
                                 double brightness,
                                 double contrast,
                                 double saturation,
                                 double blur)
            throws SQLException {

        if (clip == null) {
            throw new IllegalArgumentException("Select a clip first.");
        }

        String type = clip.getClipType();
        if (!"VIDEO".equalsIgnoreCase(type) && !"IMAGE".equalsIgnoreCase(type)) {
            throw new IllegalArgumentException("Filters and color adjustments apply only to VIDEO and IMAGE clips.");
        }

        String safePreset = TimelineClip.normalizeFilterPreset(filterPreset);
        double safeBright = Math.round(Math.max(-0.50, Math.min(0.50, brightness)) * 1000.0) / 1000.0;
        double safeContrast = Math.round(Math.max(0.50, Math.min(1.80, contrast)) * 1000.0) / 1000.0;
        double safeSat = Math.round(Math.max(0.0, Math.min(2.0, saturation)) * 1000.0) / 1000.0;
        double safeBlur = Math.round(Math.max(0.0, Math.min(10.0, blur)) * 100.0) / 100.0;

        if ("NONE".equals(safePreset)
                && (Math.abs(safeBright) > 0.005 || Math.abs(safeContrast - 1.0) > 0.005
                || Math.abs(safeSat - 1.0) > 0.005 || safeBlur > 0.05)) {
            safePreset = "CUSTOM";
        }

        clipDAO.updateClipFilter(clip.getClipId(), safePreset, safeBright, safeContrast, safeSat, safeBlur);
    }

    private int validateFontSize(int fontSize) {
        if (fontSize < 12 || fontSize > 160) {
            throw new IllegalArgumentException("Font size must be between 12 and 160.");
        }
        return fontSize;
    }

    private String normalizeFontFamily(String fontFamily) {
        if (fontFamily == null || fontFamily.isBlank()) {
            return TimelineClip.DEFAULT_FONT_FAMILY;
        }
        return fontFamily.trim();
    }

    private String normalizeHexColor(String color) {
        if (color == null || color.isBlank()) {
            return TimelineClip.DEFAULT_TEXT_COLOR;
        }
        String trimmed = color.trim().toUpperCase(java.util.Locale.ROOT);
        if (!trimmed.startsWith("#")) {
            trimmed = "#" + trimmed;
        }
        if (!trimmed.matches("#[0-9A-F]{6}")) {
            throw new IllegalArgumentException("Color must be a 6-digit hex code like #FFFFFF.");
        }
        return trimmed;
    }

    private String normalizeTextPosition(String position) {
        if (position == null || position.isBlank()) {
            return TimelineClip.DEFAULT_TEXT_POSITION;
        }
        String normalized = position.trim().toUpperCase(java.util.Locale.ROOT);
        return switch (normalized) {
            case "TOP", "CENTER", "BOTTOM", "TOP_LEFT", "TOP_RIGHT", "BOTTOM_LEFT", "BOTTOM_RIGHT", "CUSTOM" -> normalized;
            default -> TimelineClip.DEFAULT_TEXT_POSITION;
        };
    }

    private double clampNormalized(double val, double fallback) {
        if (!Double.isFinite(val)) return fallback;
        return Math.round(Math.max(0.04, Math.min(0.96, val)) * 1000.0) / 1000.0;
    }
}

