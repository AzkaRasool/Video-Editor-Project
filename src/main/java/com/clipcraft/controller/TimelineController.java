
package com.clipcraft.controller;

import com.clipcraft.dao.MediaFileDAO;
import com.clipcraft.model.MediaFile;
import com.clipcraft.model.Project;
import com.clipcraft.model.TimelineClip;
import com.clipcraft.model.Track;
import com.clipcraft.service.AppSettingsService;
import com.clipcraft.service.TimelineHistoryService;
import com.clipcraft.service.TimelineService;
import com.clipcraft.view.TimelineView;

import javafx.collections.FXCollections;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.stage.Stage;

import java.sql.SQLException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Controller for the multi-track visual timeline: handles track creation/deletion/mute/visibility,
 * clip drag-and-drop, moving, edge trimming, playhead splitting, audio fades, transitions,
 * and recording every mutation into Undo/Redo history.
 */
public class TimelineController {

    private final int projectId;
    private final Project project;
    private final Runnable backAction;

    private final TimelineService timelineService =
            new TimelineService();

    private final AppSettingsService settingsService =
            new AppSettingsService();

    private final MediaFileDAO mediaDAO =
            new MediaFileDAO();

    private final TimelineView view = new TimelineView();

    private Stage stage;
    private TimelineClip selectedVisualClip;
    private TimelineHistoryService historyService;
    private Consumer<TimelineClip> onClipPreview;
    private Runnable onTimelineMutated;
    private boolean updatingTrackSelection = false;

    public TimelineController(int projectId) {
        this(projectId, null, null);
    }

    public TimelineController(int projectId, Runnable backAction) {
        this(projectId, null, backAction);
    }

    public TimelineController(Project project, Runnable backAction) {
        this(project.getProjectId(), project, backAction);
    }

    private TimelineController(int projectId, Project project, Runnable backAction) {
        this.projectId = projectId;
        this.project = project;
        this.backAction = backAction;
        connectActions();
    }

    public void setHistoryService(TimelineHistoryService historyService) {
        this.historyService = historyService;
    }

    public void setStudioCallbacks(
            Consumer<TimelineClip> onClipPreview,
            Runnable onTimelineMutated,
            BiConsumer<Double, Boolean> onPlayheadScrub) {
        this.onClipPreview = onClipPreview;
        this.onTimelineMutated = onTimelineMutated;
        view.setOnPlayheadScrub(onPlayheadScrub);
    }

    public void setPlayheadSeconds(double seconds) {
        view.setPlayheadSeconds(seconds);
    }

    public double getPlayheadSeconds() {
        return view.getPlayheadSeconds();
    }

    public void setStatus(String status) {
        view.setStatus(status);
    }

    public void setOnSnapToggle(Consumer<Boolean> onSnapToggle) {
        view.setOnSnapToggle(onSnapToggle);
    }

    public void selectClipById(int clipId) {
        try {
            TimelineClip clip = timelineService.getClipById(clipId);
            if (clip != null) {
                selectVisualClip(clip, false);
            }
        } catch (SQLException ignored) {
        }
    }

    public TimelineClip getSelectedClip() {
        return getActiveClip();
    }

    public TimelineClip findTopMediaClipAt(double timelineSeconds) {
        try {
            List<Track> tracks = timelineService.getTracks(projectId);
            List<Track> visualOrder = tracks.stream()
                    .filter(t -> !"OVERLAY".equalsIgnoreCase(t.getTrackType()))
                    .filter(t -> "VIDEO".equalsIgnoreCase(t.getTrackType()) ? t.isVisible() : !t.isMuted())
                    .sorted(Comparator.comparingInt(this::previewTrackPriority)
                            .thenComparingInt(Track::getTrackOrder))
                    .toList();

            for (Track track : visualOrder) {
                for (TimelineClip clip : timelineService.getClips(track.getTrackId())) {
                    if (clip.getMediaId() == null) continue;
                    double start = clip.getStartTime();
                    double end = start + clip.getDuration();
                    if (timelineSeconds >= start && timelineSeconds <= end) {
                        return clip;
                    }
                }
            }
        } catch (SQLException ignored) {
        }
        return null;
    }

    private int previewTrackPriority(Track t) {
        return switch (t.getTrackType().toUpperCase(Locale.ROOT)) {
            case "VIDEO" -> 1000 - t.getTrackOrder();
            case "AUDIO" -> 2000 + t.getTrackOrder();
            default -> 3000;
        };
    }

    private void recordHistory(
            String opType,
            String description,
            Integer primaryClipId,
            List<TimelineClip> before,
            List<TimelineClip> after) throws SQLException {
        if (historyService != null) {
            historyService.recordOperation(opType, description, primaryClipId, before, after);
        }
    }

    public javafx.scene.Parent initializeEmbedded(Stage stage) {
        this.stage = stage;
        view.setEmbeddedMode(true);
        try {
            timelineService.createDefaultTracks(projectId);
            loadTracks();
            loadMedia();
        } catch (Exception e) {
            showError("Could not initialize timeline: " + e.getMessage());
        }
        return view.getRoot();
    }

    public void refreshMediaAndClips() {
        refresh();
    }

    public void addMediaQuick(MediaFile media) {
        if (media == null) return;
        try {
            String targetType = "AUDIO".equalsIgnoreCase(media.getMediaType())
                    ? "AUDIO"
                    : "VIDEO";

            Track currentTrack = view.getTrackSelector().getValue();
            Track targetTrack = (currentTrack != null && targetType.equalsIgnoreCase(currentTrack.getTrackType()))
                    ? currentTrack
                    : view.getTrackSelector().getItems().stream()
                    .filter(t -> targetType.equalsIgnoreCase(t.getTrackType()))
                    .findFirst()
                    .orElse(null);

            if (targetTrack == null) {
                showWarning("No compatible " + targetType + " track found.");
                return;
            }

            updatingTrackSelection = true;
            view.getTrackSelector().setValue(targetTrack);
            updatingTrackSelection = false;

            // Auto-chain after the last clip on this track
            double startTime = timelineService.getNextTrackStartTime(targetTrack.getTrackId());

            double defaultImageDuration = AppSettingsService.DEFAULT_IMAGE_DURATION;
            if (project != null) {
                defaultImageDuration = settingsService
                        .loadSettings(project.getUserId())
                        .imageDuration();
            }

            int clipId = timelineService.addMediaToTimeline(media, targetTrack, startTime, defaultImageDuration);
            TimelineClip created = timelineService.getClipById(clipId);
            if (created != null) {
                recordHistory(
                        TimelineHistoryService.OP_ADD_CLIP,
                        "Add '" + media.getOriginalFilename() + "'",
                        clipId,
                        List.of(),
                        List.of(created)
                );
            }
            loadClips();

            if (created != null) {
                selectVisualClip(created, false);
            }

            if (onTimelineMutated != null) {
                onTimelineMutated.run();
            }

            view.setStatus(String.format(
                    java.util.Locale.US,
                    "Chained '%s' on %s at %.2fs.",
                    media.getOriginalFilename(),
                    targetTrack.getTrackName(),
                    startTime
            ));
        } catch (Exception e) {
            updatingTrackSelection = false;
            showError("Could not add media to timeline: " + e.getMessage());
        }
    }

    public void show(Stage stage) {

        this.stage = stage;

        try {
            timelineService.createDefaultTracks(projectId);
            loadTracks();
            loadMedia();

            Scene scene = view.getRoot().getScene();
            if (scene == null) {
                scene = new Scene(view.getRoot(), 1100, 700);
            }

            stage.setTitle("ClipCraft - Timeline");
            stage.setScene(scene);
            stage.show();

        } catch (Exception e) {
            showError("Could not open timeline: " + e.getMessage());
        }
    }

    private void connectActions() {

        view.getTrackSelector().setOnAction(event -> {
            if (!updatingTrackSelection) {
                loadClips();
            }
        });

        view.getZoomInButton().setOnAction(event -> {
            view.zoomIn();
            loadClips();
        });

        view.getZoomOutButton().setOnAction(event -> {
            view.zoomOut();
            loadClips();
        });

        view.setVisualCallbacks(
                clip -> selectVisualClip(clip, true),
                (clip, newStart) -> moveVisualClip(clip, newStart),
                track -> {
                    view.getTrackSelector().setValue(track);
                    loadClips();
                }
        );

        view.setTrackToggleCallbacks(
                this::toggleTrackVisible,
                this::toggleTrackMuted
        );

        view.setVisualTrimAndDropCallbacks(
                this::trimVisualClip,
                this::addMediaDroppedOnTrack
        );

        view.getAddVideoTrackButton().setOnAction(event -> addNewTrack("VIDEO"));
        view.getAddAudioTrackButton().setOnAction(event -> addNewTrack("AUDIO"));
        view.getDeleteTrackButton().setOnAction(event -> deleteSelectedTrack());

        view.getAddButton().setOnAction(event -> addClip());

        view.getAddTextButton().setOnAction(event -> addTextOverlay());

        view.getUpdateTextButton().setOnAction(event -> updateTextOverlay());

        view.getRemoveButton().setOnAction(event -> removeClip());

        view.getMoveButton().setOnAction(event -> moveClip());

        view.getTrimButton().setOnAction(event -> trimClip());

        view.getSplitButton().setOnAction(event -> splitClip());

        view.getApplyAudioButton().setOnAction(event -> applyAudioSettings());
        view.getApplyTransitionButton().setOnAction(event -> applyTransitionSettings());

        view.getMuteClipButton().setOnAction(event -> {
            double currentPct = view.getClipVolumeSlider().getValue();
            view.getClipVolumeSlider().setValue(currentPct <= 0.5 ? 100.0 : 0.0);
            applyAudioSettings();
        });

        view.getExportButton().setDisable(true);

        view.getRefreshButton().setOnAction(event -> refresh());

        view.getClipTable().getSelectionModel().selectedItemProperty()
                .addListener((obs, oldClip, selected) -> {
                    if (selected == null) return;
                    view.getStartTimeField().setText(String.valueOf(selected.getStartTime()));
                    view.getTrimInField().setText(String.valueOf(selected.getSourceIn()));
                    if (selected.getSourceOut() != null) {
                        view.getTrimOutField().setText(String.valueOf(selected.getSourceOut()));
                    }
                    if ("TEXT".equalsIgnoreCase(selected.getClipType())) {
                        view.getTextContentField().setText(
                                selected.getTextContent() != null ? selected.getTextContent() : ""
                        );
                        view.getTextDurationField().setText(String.valueOf(selected.getDuration()));
                    }
                });

        if (backAction != null) {
            view.getBackButton().setOnAction(event -> backAction.run());
        } else {
            view.getBackButton().setDisable(true);
        }
    }

    private void loadTracks() throws SQLException {
        Track previous = view.getTrackSelector().getValue();
        Integer previousId = previous != null ? previous.getTrackId() : null;

        List<Track> tracks = timelineService.getTracks(projectId);
        updatingTrackSelection = true;
        view.setTracks(FXCollections.observableArrayList(tracks));

        if (!tracks.isEmpty()) {
            Track toSelect = null;
            if (previousId != null) {
                toSelect = tracks.stream()
                        .filter(t -> t.getTrackId() == previousId)
                        .findFirst()
                        .orElse(null);
            }
            if (toSelect != null) {
                view.getTrackSelector().setValue(toSelect);
            } else {
                view.getTrackSelector().getSelectionModel().selectFirst();
            }
        }
        updatingTrackSelection = false;

        if (!tracks.isEmpty()) {
            loadClips();
        }
    }

    // === TRACK MANAGEMENT (ADD / DELETE / SHOW-HIDE / MUTE) ===
    private void addNewTrack(String trackType) {
        try {
            int newTrackId = timelineService.addTrack(projectId, trackType);
            loadTracks();
            view.getTrackSelector().getItems().stream()
                    .filter(t -> t.getTrackId() == newTrackId)
                    .findFirst()
                    .ifPresent(t -> {
                        updatingTrackSelection = true;
                        view.getTrackSelector().setValue(t);
                        updatingTrackSelection = false;
                        loadClips();
                        view.setStatus("Added track: " + t.getTrackName());
                    });
            if (onTimelineMutated != null) onTimelineMutated.run();
        } catch (Exception e) {
            showError("Could not add track: " + e.getMessage());
        }
    }

    private void deleteSelectedTrack() {
        Track selected = view.getTrackSelector().getValue();
        if (selected == null) {
            showWarning("Select a track first.");
            return;
        }
        try {
            String name = selected.getTrackName();
            timelineService.deleteTrack(projectId, selected);
            loadTracks();
            if (onTimelineMutated != null) onTimelineMutated.run();
            view.setStatus("Removed track: " + name);
        } catch (IllegalArgumentException e) {
            showWarning(e.getMessage());
        } catch (SQLException e) {
            showError("Could not remove track: " + e.getMessage());
        }
    }

    private void toggleTrackVisible(Track track) {
        try {
            boolean nextVisible = !track.isVisible();
            timelineService.setTrackVisible(track.getTrackId(), nextVisible);
            loadTracks();
            view.setStatus(track.getTrackName() + (nextVisible ? " is now visible." : " is now hidden."));
        } catch (SQLException e) {
            showError("Could not update track visibility: " + e.getMessage());
        }
    }

    private void toggleTrackMuted(Track track) {
        try {
            boolean nextMuted = !track.isMuted();
            timelineService.setTrackMuted(track.getTrackId(), nextMuted);
            loadTracks();
            view.setStatus(track.getTrackName() + (nextMuted ? " muted." : " unmuted."));
        } catch (SQLException e) {
            showError("Could not update track mute: " + e.getMessage());
        }
    }

    private void loadMedia() throws SQLException {

        view.setMedia(
                FXCollections.observableArrayList(
                        mediaDAO.getMediaByProject(projectId)
                )
        );
    }

    private void loadClips() {

        Track selectedTrack =
                view.getTrackSelector().getValue();

        try {
            if (view.isEmbeddedMode()) {
                List<Track> tracks = timelineService.getTracks(projectId);
                Map<Integer, List<TimelineClip>> byTrack = new HashMap<>();
                TimelineClip refreshedSelected = null;

                for (Track t : tracks) {
                    List<TimelineClip> trackClips = timelineService.getClips(t.getTrackId());
                    byTrack.put(t.getTrackId(), trackClips);
                    if (selectedVisualClip != null) {
                        for (TimelineClip c : trackClips) {
                            if (c.getClipId() == selectedVisualClip.getClipId()) {
                                refreshedSelected = c;
                            }
                        }
                    }
                }

                Map<Integer, Double> mediaDurations = new HashMap<>();
                for (MediaFile m : mediaDAO.getMediaByProject(projectId)) {
                    if (m.getDuration() > 0) {
                        mediaDurations.put(m.getMediaId(), m.getDuration());
                    }
                }

                selectedVisualClip = refreshedSelected;
                view.setSelectedClipInfo(selectedVisualClip);
                view.renderVisualTimeline(tracks, byTrack, selectedVisualClip, selectedTrack, mediaDurations);
                view.setStatus("Timeline synced.");
                return;
            }

            if (selectedTrack == null) {
                view.setClips(FXCollections.observableArrayList());
                return;
            }

            view.setClips(
                    FXCollections.observableArrayList(
                            timelineService.getClips(
                                    selectedTrack.getTrackId()
                            )
                    )
            );

            view.setStatus("Timeline loaded.");

        } catch (SQLException e) {
            showError("Could not load clips: " + e.getMessage());
        }
    }

    private void selectVisualClip(TimelineClip clip, boolean notifyPreview) {
        selectedVisualClip = clip;
        view.setSelectedClipInfo(clip);

        if (clip != null) {
            view.getStartTimeField().setText(String.valueOf(clip.getStartTime()));
            view.getTrimInField().setText(String.valueOf(clip.getSourceIn()));
            double outVal = clip.getSourceOut() != null
                    ? clip.getSourceOut()
                    : clip.getSourceIn() + clip.getDuration();
            view.getTrimOutField().setText(String.valueOf(outVal));

            updatingTrackSelection = true;
            view.getTrackSelector().getItems().stream()
                    .filter(t -> t.getTrackId() == clip.getTrackId())
                    .findFirst()
                    .ifPresent(view.getTrackSelector()::setValue);
            updatingTrackSelection = false;

            if (notifyPreview && onClipPreview != null
                    && (clip.getMediaId() != null || "TEXT".equalsIgnoreCase(clip.getClipType()))) {
                double ph = view.getPlayheadSeconds();
                double clipEnd = clip.getStartTime() + clip.getDuration();
                if (ph < clip.getStartTime() || ph > clipEnd) {
                    view.setPlayheadSeconds(clip.getStartTime());
                }
                onClipPreview.accept(clip);
            }
        }

        loadClips();
    }

    // === VISUAL CLIP MOVE, EDGE TRIM & DRAG-DROP ===
    private void moveVisualClip(TimelineClip clip, double newStart) {
        if (Math.abs(clip.getStartTime() - newStart) < 0.0001) {
            loadClips();
            return;
        }
        try {
            TimelineClip before = timelineService.getClipById(clip.getClipId());
            timelineService.moveClip(clip, newStart);
            TimelineClip after = timelineService.getClipById(clip.getClipId());
            if (before != null && after != null) {
                recordHistory(
                        TimelineHistoryService.OP_MOVE_CLIP,
                        String.format(Locale.US, "Move '%s' to %.2fs", clip.getClipName(), newStart),
                        clip.getClipId(),
                        List.of(before),
                        List.of(after)
                );
            }
            selectedVisualClip = after != null ? after : clip;
            loadClips();
            if (onTimelineMutated != null) {
                onTimelineMutated.run();
            }
            view.setStatus(String.format(java.util.Locale.US, "Moved '%s' to %.2fs.", clip.getClipName(), newStart));
        } catch (Exception e) {
            loadClips();
            showError("Could not move clip: " + e.getMessage());
        }
    }

    private void trimVisualClip(TimelineClip clip, double newStart, double newSourceIn, double newSourceOut) {
        try {
            Double maxDur = null;
            if (clip.getMediaId() != null) {
                for (MediaFile m : mediaDAO.getMediaByProject(projectId)) {
                    if (m.getMediaId() == clip.getMediaId() && m.getDuration() > 0) {
                        maxDur = m.getDuration();
                        break;
                    }
                }
            }

            TimelineClip before = timelineService.getClipById(clip.getClipId());
            timelineService.resizeClipOnTimeline(clip, newStart, newSourceIn, newSourceOut, maxDur);
            TimelineClip after = timelineService.getClipById(clip.getClipId());

            if (before != null && after != null) {
                recordHistory(
                        TimelineHistoryService.OP_TRIM_CLIP,
                        String.format(
                                Locale.US,
                                "Trim '%s' (%.2fs–%.2fs, dur %.2fs)",
                                clip.getClipName(),
                                after.getStartTime(),
                                after.getStartTime() + after.getDuration(),
                                after.getDuration()
                        ),
                        clip.getClipId(),
                        List.of(before),
                        List.of(after)
                );
            }

            selectedVisualClip = after != null ? after : clip;
            loadClips();
            if (onTimelineMutated != null) {
                onTimelineMutated.run();
            }
            if (after != null) {
                view.setStatus(String.format(
                        Locale.US,
                        "Trimmed '%s' → Duration: %.2fs.",
                        after.getClipName(),
                        after.getDuration()
                ));
            }
        } catch (Exception e) {
            loadClips();
            showError("Could not trim clip: " + e.getMessage());
        }
    }

    private void addMediaDroppedOnTrack(int mediaId, Track targetTrack, double dropStartSeconds) {
        try {
            MediaFile media = mediaDAO.getMediaByProject(projectId).stream()
                    .filter(m -> m.getMediaId() == mediaId)
                    .findFirst()
                    .orElse(null);

            if (media == null || targetTrack == null) {
                return;
            }

            double defaultImageDuration = AppSettingsService.DEFAULT_IMAGE_DURATION;
            if (project != null) {
                defaultImageDuration = settingsService
                        .loadSettings(project.getUserId())
                        .imageDuration();
            }

            int clipId = timelineService.addMediaToTimeline(
                    media, targetTrack, dropStartSeconds, defaultImageDuration
            );
            TimelineClip created = timelineService.getClipById(clipId);
            if (created != null) {
                recordHistory(
                        TimelineHistoryService.OP_ADD_CLIP,
                        String.format(Locale.US, "Drop '%s' on %s at %.2fs",
                                media.getOriginalFilename(), targetTrack.getTrackName(), dropStartSeconds),
                        clipId,
                        List.of(),
                        List.of(created)
                );
            }

            updatingTrackSelection = true;
            view.getTrackSelector().setValue(targetTrack);
            updatingTrackSelection = false;

            loadClips();
            if (created != null) {
                selectVisualClip(created, false);
            }
            if (onTimelineMutated != null) {
                onTimelineMutated.run();
            }
            view.setStatus(String.format(
                    Locale.US,
                    "Dropped '%s' on %s at %.2fs.",
                    media.getOriginalFilename(),
                    targetTrack.getTrackName(),
                    dropStartSeconds
            ));
        } catch (Exception e) {
            updatingTrackSelection = false;
            showError("Could not drop media onto track: " + e.getMessage());
        }
    }

    private TimelineClip getActiveClip() {
        return view.isEmbeddedMode()
                ? selectedVisualClip
                : view.getClipTable().getSelectionModel().getSelectedItem();
    }

    private void addClip() {

        MediaFile media = view.getMediaSelector().getValue();
        Track track = view.getTrackSelector().getValue();

        if (media == null || track == null) {
            showWarning("Select a media file and a track.");
            return;
        }

        try {
            double startTime = Double.parseDouble(
                    view.getStartTimeField().getText().trim()
            );

            double defaultImageDuration = AppSettingsService.DEFAULT_IMAGE_DURATION;
            if (project != null) {
                defaultImageDuration = settingsService
                        .loadSettings(project.getUserId())
                        .imageDuration();
            }

            timelineService.addMediaToTimeline(
                    media,
                    track,
                    startTime,
                    defaultImageDuration
            );

            loadClips();
            view.setStatus("Media added to timeline.");

        } catch (NumberFormatException e) {
            showWarning("Enter a valid start time in seconds.");
        } catch (Exception e) {
            showError("Could not add clip: " + e.getMessage());
        }
    }

    private void addTextOverlay() {

        Track selectedTrack = view.getTrackSelector().getValue();

        if (selectedTrack == null ||
                !"OVERLAY".equalsIgnoreCase(selectedTrack.getTrackType())) {
            selectedTrack = view.getTrackSelector().getItems().stream()
                    .filter(t -> "OVERLAY".equalsIgnoreCase(t.getTrackType()))
                    .findFirst()
                    .orElse(null);

            if (selectedTrack != null) {
                view.getTrackSelector().setValue(selectedTrack);
            }
        }

        if (selectedTrack == null) {
            showWarning("No OVERLAY track found for this project.");
            return;
        }

        try {
            String text = view.getTextContentField().getText();
            double startTime = Double.parseDouble(
                    view.getStartTimeField().getText().trim()
            );
            double duration = Double.parseDouble(
                    view.getTextDurationField().getText().trim()
            );

            timelineService.addTextOverlayToTimeline(
                    selectedTrack,
                    text,
                    startTime,
                    duration
            );

            loadClips();
            view.setStatus("Text overlay added to Overlay track.");

        } catch (NumberFormatException e) {
            showWarning("Enter valid numeric start time and text duration.");
        } catch (Exception e) {
            showError("Could not add text overlay: " + e.getMessage());
        }
    }

    private void updateTextOverlay() {

        TimelineClip clip =
                view.getClipTable().getSelectionModel().getSelectedItem();

        if (clip == null) {
            showWarning("Select a TEXT clip to update.");
            return;
        }

        try {
            String newText = view.getTextContentField().getText();
            double newDuration = Double.parseDouble(
                    view.getTextDurationField().getText().trim()
            );

            timelineService.updateTextOverlay(clip, newText, newDuration);
            loadClips();
            view.setStatus("Text overlay updated.");

        } catch (NumberFormatException e) {
            showWarning("Enter a valid numeric duration.");
        } catch (Exception e) {
            showError("Could not update text overlay: " + e.getMessage());
        }
    }

    private void removeClip() {

        TimelineClip clip = getActiveClip();

        if (clip == null) {
            showWarning("Select a clip to remove.");
            return;
        }

        try {
            TimelineClip before = timelineService.getClipById(clip.getClipId());
            timelineService.deleteClip(clip.getClipId());
            if (before != null) {
                recordHistory(
                        TimelineHistoryService.OP_DELETE_CLIP,
                        "Delete '" + clip.getClipName() + "'",
                        null,
                        List.of(before),
                        List.of()
                );
            }
            if (selectedVisualClip != null && selectedVisualClip.getClipId() == clip.getClipId()) {
                selectedVisualClip = null;
            }
            loadClips();
            if (onTimelineMutated != null) onTimelineMutated.run();
            view.setStatus("Clip removed.");

        } catch (SQLException e) {
            showError("Could not remove clip: " + e.getMessage());
        }
    }

    private void moveClip() {

        TimelineClip clip = getActiveClip();

        if (clip == null) {
            showWarning("Select a clip to move.");
            return;
        }

        try {
            double newStart = Double.parseDouble(
                    view.getStartTimeField().getText().trim()
            );

            TimelineClip before = timelineService.getClipById(clip.getClipId());
            timelineService.moveClip(clip, newStart);
            TimelineClip after = timelineService.getClipById(clip.getClipId());
            if (before != null && after != null) {
                recordHistory(
                        TimelineHistoryService.OP_MOVE_CLIP,
                        String.format(Locale.US, "Move '%s' to %.2fs", clip.getClipName(), newStart),
                        clip.getClipId(),
                        List.of(before),
                        List.of(after)
                );
            }
            loadClips();
            if (onTimelineMutated != null) onTimelineMutated.run();
            view.setStatus("Clip position updated.");

        } catch (NumberFormatException e) {
            showWarning("Enter a valid start time.");
        } catch (Exception e) {
            showError("Could not move clip: " + e.getMessage());
        }
    }

    private void trimClip() {

        TimelineClip clip = getActiveClip();

        if (clip == null) {
            showWarning("Select a clip to trim.");
            return;
        }

        try {
            double sourceIn = Double.parseDouble(
                    view.getTrimInField().getText().trim()
            );

            double sourceOut = Double.parseDouble(
                    view.getTrimOutField().getText().trim()
            );

            TimelineClip before = timelineService.getClipById(clip.getClipId());
            timelineService.trimClip(
                    clip,
                    sourceIn,
                    sourceOut
            );
            TimelineClip after = timelineService.getClipById(clip.getClipId());
            if (before != null && after != null) {
                recordHistory(
                        TimelineHistoryService.OP_TRIM_CLIP,
                        String.format(Locale.US, "Trim '%s' (%.2fs–%.2fs)", clip.getClipName(), sourceIn, sourceOut),
                        clip.getClipId(),
                        List.of(before),
                        List.of(after)
                );
            }

            loadClips();
            if (onTimelineMutated != null) onTimelineMutated.run();
            view.setStatus("Clip trim points saved.");

        } catch (NumberFormatException e) {
            showWarning("Enter valid source-in and source-out values.");
        } catch (Exception e) {
            showError("Could not trim clip: " + e.getMessage());
        }
    }

    private void splitClip() {

        TimelineClip clip = getActiveClip();

        if (clip == null) {
            showWarning("Select a clip to split.");
            return;
        }

        try {
            double splitTime = Double.parseDouble(
                    view.getStartTimeField().getText().trim()
            );

            TimelineClip before = timelineService.getClipById(clip.getClipId());
            int secondClipId = timelineService.splitClip(clip, splitTime);
            TimelineClip afterFirst = timelineService.getClipById(clip.getClipId());
            TimelineClip afterSecond = timelineService.getClipById(secondClipId);
            if (before != null && afterFirst != null && afterSecond != null) {
                recordHistory(
                        TimelineHistoryService.OP_SPLIT_CLIP,
                        String.format(Locale.US, "Split '%s' at %.2fs", clip.getClipName(), splitTime),
                        clip.getClipId(),
                        List.of(before),
                        List.of(afterFirst, afterSecond)
                );
            }

            loadClips();
            if (onTimelineMutated != null) onTimelineMutated.run();
            view.setStatus("Clip split successfully.");

        } catch (NumberFormatException e) {
            showWarning("Enter the split position in seconds.");
        } catch (Exception e) {
            showError("Could not split clip: " + e.getMessage());
        }
    }

    // === PER-CLIP AUDIO (VOLUME / MUTE / FADES) & TRANSITIONS ===
    private void applyAudioSettings() {

        TimelineClip clip = getActiveClip();

        if (clip == null) {
            showWarning("Select a video or audio clip first.");
            return;
        }

        try {
            double volume = Math.round(view.getClipVolumeSlider().getValue()) / 100.0;
            double fadeIn = Double.parseDouble(view.getFadeInField().getText().trim());
            double fadeOut = Double.parseDouble(view.getFadeOutField().getText().trim());

            TimelineClip before = timelineService.getClipById(clip.getClipId());
            timelineService.updateClipAudio(clip, volume, fadeIn, fadeOut);
            TimelineClip after = timelineService.getClipById(clip.getClipId());
            if (before != null && after != null) {
                recordHistory(
                        TimelineHistoryService.OP_UPDATE_AUDIO,
                        String.format(
                                Locale.US,
                                "Audio '%s' (%d%%, fade %.1fs/%.1fs)",
                                clip.getClipName(),
                                (int) Math.round(volume * 100.0),
                                fadeIn,
                                fadeOut
                        ),
                        clip.getClipId(),
                        List.of(before),
                        List.of(after)
                );
            }

            selectedVisualClip = after != null ? after : clip;
            loadClips();
            if (onTimelineMutated != null) onTimelineMutated.run();
            view.setStatus(String.format(
                    Locale.US,
                    "Audio saved for '%s' (%d%%, fade %.2fs / %.2fs).",
                    clip.getClipName(),
                    (int) Math.round(volume * 100.0),
                    fadeIn,
                    fadeOut
            ));

        } catch (NumberFormatException e) {
            showWarning("Enter valid numeric Fade In and Fade Out seconds.");
        } catch (Exception e) {
            showError("Could not update audio settings: " + e.getMessage());
        }
    }

    private void applyTransitionSettings() {
        TimelineClip clip = getActiveClip();
        if (clip == null) {
            showWarning("Select a video or image clip first.");
            return;
        }
        try {
            String code = view.getSelectedTransitionCode();
            double dur = "NONE".equals(code)
                    ? 0.0
                    : Double.parseDouble(view.getTransitionDurationField().getText().trim());

            TimelineClip before = timelineService.getClipById(clip.getClipId());
            timelineService.updateClipTransition(clip, code, dur);
            TimelineClip after = timelineService.getClipById(clip.getClipId());
            if (before != null && after != null) {
                recordHistory(
                        TimelineHistoryService.OP_UPDATE_TRANSITION,
                        String.format(
                                Locale.US,
                                "Transition '%s' → %s (%.2fs)",
                                clip.getClipName(),
                                TimelineClip.transitionDisplayName(after.getTransitionType()),
                                after.getTransitionDuration()
                        ),
                        clip.getClipId(),
                        List.of(before),
                        List.of(after)
                );
            }

            selectedVisualClip = after != null ? after : clip;
            loadClips();
            if (onTimelineMutated != null) onTimelineMutated.run();
            if (after != null && after.hasTransition()) {
                view.setStatus(String.format(
                        Locale.US,
                        "Transition '%s' (%.2fs) applied to '%s'.",
                        TimelineClip.transitionDisplayName(after.getTransitionType()),
                        after.getTransitionDuration(),
                        after.getClipName()
                ));
            } else {
                view.setStatus("Transition removed from '" + clip.getClipName() + "'.");
            }
        } catch (NumberFormatException e) {
            showWarning("Enter a valid transition duration in seconds (e.g. 0.5).");
        } catch (Exception e) {
            showError("Could not update transition: " + e.getMessage());
        }
    }

    // === KEYBOARD SHORTCUT ACTIONS (DELETE & SPLIT AT PLAYHEAD) ===
    public void deleteSelectedClipFromShortcut() {
        TimelineClip clip = getActiveClip();
        if (clip == null) {
            view.setStatus("Select a clip first, then press Delete to remove it.");
            return;
        }
        removeClip();
    }

    public void splitSelectedClipAtPlayhead() {
        double playhead = Math.round(view.getPlayheadSeconds() * 100.0) / 100.0;
        TimelineClip target = getActiveClip();

        // If selected clip doesn't span the playhead (or none selected), find any clip directly under the playhead
        if (target == null || playhead <= target.getStartTime() + 0.05 || playhead >= target.getStartTime() + target.getDuration() - 0.05) {
            TimelineClip underPlayhead = findAnyClipAt(playhead);
            if (underPlayhead != null) {
                target = underPlayhead;
                selectedVisualClip = underPlayhead;
            }
        }

        if (target == null) {
            view.setStatus("Move the playhead inside a clip and press S (or Ctrl+B) to split.");
            return;
        }

        if (playhead <= target.getStartTime() + 0.05 || playhead >= target.getStartTime() + target.getDuration() - 0.05) {
            view.setStatus("Move the playhead inside '" + target.getClipName() + "' to split it.");
            return;
        }

        try {
            TimelineClip before = timelineService.getClipById(target.getClipId());
            int secondClipId = timelineService.splitClip(target, playhead);
            TimelineClip afterFirst = timelineService.getClipById(target.getClipId());
            TimelineClip afterSecond = timelineService.getClipById(secondClipId);
            if (before != null && afterFirst != null && afterSecond != null) {
                recordHistory(
                        TimelineHistoryService.OP_SPLIT_CLIP,
                        String.format(Locale.US, "Split '%s' at %.2fs", target.getClipName(), playhead),
                        target.getClipId(),
                        List.of(before),
                        List.of(afterFirst, afterSecond)
                );
            }
            selectedVisualClip = afterSecond != null ? afterSecond : afterFirst;
            view.getStartTimeField().setText(String.format(Locale.US, "%.2f", playhead));
            loadClips();
            if (onTimelineMutated != null) onTimelineMutated.run();
            view.setStatus(String.format(Locale.US, "Split '%s' at %.2fs.", target.getClipName(), playhead));
        } catch (Exception e) {
            showError("Could not split clip: " + e.getMessage());
        }
    }

    private TimelineClip findAnyClipAt(double timelineSeconds) {
        try {
            List<Track> tracks = timelineService.getTracks(projectId);
            List<Track> ordered = tracks.stream()
                    .sorted(Comparator.comparingInt(this::previewTrackPriority)
                            .thenComparingInt(Track::getTrackOrder))
                    .toList();
            for (Track track : ordered) {
                for (TimelineClip clip : timelineService.getClips(track.getTrackId())) {
                    if (timelineSeconds > clip.getStartTime() + 0.05
                            && timelineSeconds < clip.getStartTime() + clip.getDuration() - 0.05) {
                        return clip;
                    }
                }
            }
        } catch (SQLException ignored) {
        }
        return null;
    }

    public double stepPlayheadBy(double deltaSeconds) {
        double next = Math.max(0.0, Math.round((view.getPlayheadSeconds() + deltaSeconds) * 100.0) / 100.0);
        view.setPlayheadSeconds(next);
        view.getStartTimeField().setText(String.format(Locale.US, "%.2f", next));
        return next;
    }

    private void refresh() {

        try {
            loadTracks();
            loadMedia();
            loadClips();
            view.setStatus("Timeline refreshed.");

        } catch (Exception e) {
            showError("Refresh failed: " + e.getMessage());
        }
    }

    private void showWarning(String message) {

        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setTitle("ClipCraft");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    private void showError(String message) {

        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("ClipCraft Error");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}

