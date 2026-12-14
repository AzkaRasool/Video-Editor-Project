package com.clipcraft.controller;

import com.clipcraft.dao.EditOperationDAO;
import com.clipcraft.media.MediaPreviewService;
import com.clipcraft.model.ExportHistory;
import com.clipcraft.model.MediaFile;
import com.clipcraft.model.Project;
import com.clipcraft.model.TimelineClip;
import com.clipcraft.model.Track;
import com.clipcraft.service.AppSettingsService;
import com.clipcraft.service.ExportService;
import com.clipcraft.service.FFmpegService;
import com.clipcraft.service.MediaService;
import com.clipcraft.service.ProjectService;
import com.clipcraft.service.StudioTaskManager;
import com.clipcraft.service.TimelineHistoryService;
import com.clipcraft.service.TimelineService;
import com.clipcraft.util.WindowUtil;
import com.clipcraft.view.EditorStudioView;
import com.clipcraft.view.EditorStudioView.DrawerTab;

import javafx.concurrent.Task;
import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextInputControl;
import javafx.scene.image.Image;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.paint.Color;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

/**
 * Main workspace controller for ClipCraft Studio.
 * Coordinates the Media Library, live draggable Text Overlays, Color/Filter adjustments,
 * standalone FFmpeg Edit Tools, Multi-Track Timeline, Embedded Preview Player (with cached
 * FFmpeg proxy fallback), Undo/Redo, keyboard shortcuts, and Full Timeline Exports.
 */
public class EditorStudioController {

    private final Stage stage;
    private final Project project;
    private final Runnable backToDashboard;

    private final EditorStudioView view = new EditorStudioView();
    private final MediaService mediaService = new MediaService();
    private final MediaPreviewService previewService = new MediaPreviewService();
    private final TimelineService timelineService = new TimelineService();
    private final EditingController editingController;
    private final EditOperationDAO operationDAO = new EditOperationDAO();
    private final ExportService exportService = new ExportService();
    private final AppSettingsService settingsService = new AppSettingsService();
    private final ProjectService projectService = new ProjectService();
    private final StudioTaskManager taskManager = new StudioTaskManager();

    private enum PreviewMode {
        NONE, STANDALONE_MEDIA, TIMELINE_CLIP, FULL_TIMELINE
    }

    private final TimelineHistoryService historyService;
    private TimelineController timelineController;
    private MediaPlayer activePlayer;
    private PreviewMode activePreviewMode = PreviewMode.NONE;
    private TimelineClip activePreviewClip;
    private List<MediaFile> allMediaCache = new ArrayList<>();
    private EventHandler<KeyEvent> studioKeyFilter;
    private boolean syncingFilterControls = false;

    public EditorStudioController(Stage stage, Project project, Runnable backToDashboard) {
        this.stage = stage;
        this.project = project;
        this.backToDashboard = backToDashboard;
        this.editingController = new EditingController(project.getUserId());
        this.historyService = new TimelineHistoryService(project.getProjectId());
    }

    public void show() {
        view.show(stage, project);

        try {
            historyService.loadFromDatabase();
        } catch (SQLException ignored) {
        }

        timelineController = new TimelineController(project, null);
        timelineController.setHistoryService(historyService);
        timelineController.setStudioCallbacks(
                this::previewTimelineClip,
                this::onTimelineMutated,
                this::handlePlayheadScrub
        );
        timelineController.setOnSnapToggle(enabled -> view.setStudioTip(enabled
                ? "Snap ON: Clip edges & drops magnetically align to neighboring clips and the playhead (gold line)."
                : "Snap OFF: Free-placement mode — drag clips to any exact timestamp without snapping."
        ));
        view.setTimelineContent(timelineController.initializeEmbedded(stage));

        applyUserDefaults();
        connectNavigation();
        connectKeyboardShortcuts();
        connectPlayerControls();
        connectMediaDrawer();
        connectTextDrawer();
        connectFiltersDrawer();
        connectToolsDrawer();
        connectExportsDrawer();

        stage.setOnCloseRequest(event -> {
            taskManager.shutdown();
            disposePlayer();
        });

        refreshAllProjectData();
        updateUndoRedoUi();
    }

    private void applyUserDefaults() {
        try {
            var settings = settingsService.loadSettings(project.getUserId());
            view.getExportFormatBox().setValue(settings.exportFormat());
            view.getExportResolutionBox().setValue(settings.exportResolution());
            view.getExportFpsBox().setValue(settings.exportFps());
            view.getTextDurationField().setText(String.valueOf(settings.imageDuration()));
        } catch (SQLException ignored) {
        }
    }

    private void connectNavigation() {
        view.getBackToProjectsButton().setOnAction(e -> {
            stage.setOnCloseRequest(null);
            detachKeyboardShortcuts();
            taskManager.shutdown();
            disposePlayer();
            if (backToDashboard != null) {
                backToDashboard.run();
            }
        });

        view.getUndoButton().setOnAction(e -> performUndo());
        view.getRedoButton().setOnAction(e -> performRedo());
        view.getQuickTipsButton().setOnAction(e -> showQuickTipsDialog());
        view.getOpenFolderButton().setOnAction(e -> openDirectory(Path.of(project.getProjectPath())));
        view.getTopExportButton().setOnAction(e -> {
            view.selectDrawer(DrawerTab.EXPORTS);
            view.setStudioTip("Export: Click 'Browse...' to pick any drive/folder. You can click 'Cancel' anytime while rendering.");
        });

        view.getMediaTabBtn().setOnAction(e -> {
            view.selectDrawer(DrawerTab.MEDIA);
            view.setStudioTip("Media: Double-click any card or drag & drop it directly onto a Video/Audio track below.");
        });
        view.getTextTabBtn().setOnAction(e -> {
            refreshTextClips();
            view.selectDrawer(DrawerTab.TEXT);
            view.setStudioTip("Text: Drag the text directly on the Preview to move • Drag the white corner dot (or scroll wheel) to resize.");
        });
        view.getFiltersTabBtn().setOnAction(e -> {
            syncFiltersDrawerToClip(timelineController.getSelectedClip());
            view.selectDrawer(DrawerTab.FILTERS);
            view.setStudioTip("Color & Filters: Select a Video/Image clip, pick a Preset or drag Brightness/Contrast/Saturation/Blur for live preview, then click Apply.");
        });
        view.getToolsTabBtn().setOnAction(e -> {
            refreshEditHistory();
            view.selectDrawer(DrawerTab.EDIT_TOOLS);
            view.setStudioTip("FFmpeg Tools: Trim, Crop, Rotate, Speed, or Merge create new clips in Media Library without overwriting originals.");
        });
        view.getExportsTabBtn().setOnAction(e -> {
            refreshExportHistory();
            view.selectDrawer(DrawerTab.EXPORTS);
            view.setStudioTip("Export: Choose resolution, FPS, and destination folder, then click Start Export (live % progress & Cancel).");
        });
    }

    // === KEYBOARD SHORTCUTS (UNDO, REDO, SPLIT, DELETE, PLAYHEAD, PLAY/PAUSE) ===
    private void connectKeyboardShortcuts() {
        if (stage.getScene() == null) return;
        detachKeyboardShortcuts();
        studioKeyFilter = event -> {
            if (stage.getScene().getFocusOwner() instanceof TextInputControl) {
                return;
            }
            if (event.isShortcutDown() && event.getCode() == KeyCode.Z) {
                if (event.isShiftDown()) {
                    performRedo();
                } else {
                    performUndo();
                }
                event.consume();
            } else if (event.isShortcutDown() && event.getCode() == KeyCode.Y) {
                performRedo();
                event.consume();
            } else if ((event.isShortcutDown() && event.getCode() == KeyCode.B)
                    || (!event.isShortcutDown() && !event.isAltDown() && event.getCode() == KeyCode.S)) {
                timelineController.splitSelectedClipAtPlayhead();
                event.consume();
            } else if (!event.isShortcutDown() && !event.isAltDown()
                    && (event.getCode() == KeyCode.DELETE || event.getCode() == KeyCode.BACK_SPACE)) {
                timelineController.deleteSelectedClipFromShortcut();
                event.consume();
            } else if (!event.isShortcutDown() && !event.isAltDown() && event.getCode() == KeyCode.LEFT) {
                double step = event.isShiftDown() ? -1.0 : -0.1;
                double nextSec = timelineController.stepPlayheadBy(step);
                handlePlayheadScrub(nextSec, true);
                event.consume();
            } else if (!event.isShortcutDown() && !event.isAltDown() && event.getCode() == KeyCode.RIGHT) {
                double step = event.isShiftDown() ? 1.0 : 0.1;
                double nextSec = timelineController.stepPlayheadBy(step);
                handlePlayheadScrub(nextSec, true);
                event.consume();
            } else if (!event.isShortcutDown() && !event.isAltDown() && event.getCode() == KeyCode.HOME) {
                timelineController.setPlayheadSeconds(0.0);
                handlePlayheadScrub(0.0, true);
                event.consume();
            } else if (event.getCode() == KeyCode.SPACE && activePlayer != null) {
                if (activePlayer.getStatus() == MediaPlayer.Status.PLAYING) {
                    activePlayer.pause();
                } else {
                    activePlayer.play();
                }
                event.consume();
            }
        };
        stage.getScene().addEventFilter(KeyEvent.KEY_PRESSED, studioKeyFilter);
    }

    private void detachKeyboardShortcuts() {
        if (studioKeyFilter != null && stage.getScene() != null) {
            stage.getScene().removeEventFilter(KeyEvent.KEY_PRESSED, studioKeyFilter);
            studioKeyFilter = null;
        }
    }

    private void onTimelineMutated() {
        projectService.touchProject(project.getProjectId());
        refreshActivePreviewClip();
        refreshTextClips();
        refreshEditHistory();
        updateUndoRedoUi();
    }

    private void refreshActivePreviewClip() {
        if (activePreviewMode == PreviewMode.TIMELINE_CLIP && activePreviewClip != null) {
            try {
                TimelineClip refreshed = timelineService.getClipById(activePreviewClip.getClipId());
                if (refreshed != null) {
                    activePreviewClip = refreshed;
                    if (activePlayer != null && activePlayer.getCurrentTime() != null) {
                        applyLivePlayerVolume(activePlayer.getCurrentTime().toSeconds());
                    }
                    if ("VIDEO".equalsIgnoreCase(refreshed.getClipType())
                            || "IMAGE".equalsIgnoreCase(refreshed.getClipType())) {
                        syncFiltersDrawerToClip(refreshed);
                        view.applyPreviewVisualFilter(
                                refreshed.getFilterPreset(),
                                refreshed.getBrightness(),
                                refreshed.getContrast(),
                                refreshed.getSaturation(),
                                refreshed.getBlur()
                        );
                    }
                }
            } catch (SQLException ignored) {
            }
        }
    }

    private void updateUndoRedoUi() {
        view.updateUndoRedoState(
                historyService.canUndo(),
                historyService.getUndoDescription(),
                historyService.canRedo(),
                historyService.getRedoDescription()
        );
    }

    // === UNDO / REDO ACTIONS ===
    private void performUndo() {
        if (!historyService.canUndo()) return;
        try {
            String desc = historyService.undo();
            timelineController.refreshMediaAndClips();
            onTimelineMutated();
            if (desc != null) {
                timelineController.setStatus("Undid: " + desc);
            }
        } catch (SQLException e) {
            showMessage(Alert.AlertType.ERROR, "Undo failed: " + e.getMessage());
        }
    }

    private void performRedo() {
        if (!historyService.canRedo()) return;
        try {
            String desc = historyService.redo();
            timelineController.refreshMediaAndClips();
            onTimelineMutated();
            if (desc != null) {
                timelineController.setStatus("Redid: " + desc);
            }
        } catch (SQLException e) {
            showMessage(Alert.AlertType.ERROR, "Redo failed: " + e.getMessage());
        }
    }

    private void connectPlayerControls() {
        view.getPlayPauseBtn().setOnAction(e -> {
            if (activePlayer == null) return;
            if (activePlayer.getStatus() == MediaPlayer.Status.PLAYING) {
                activePlayer.pause();
            } else {
                activePlayer.play();
            }
        });

        view.getVolumeSlider().valueProperty().addListener((obs, oldV, newV) -> {
            if (activePlayer != null) {
                double cur = activePlayer.getCurrentTime() != null
                        ? activePlayer.getCurrentTime().toSeconds()
                        : 0.0;
                applyLivePlayerVolume(cur);
            }
        });

        view.getSeekSlider().valueChangingProperty().addListener((obs, oldV, changing) -> {
            if (!changing && activePlayer != null) {
                double seekSec = view.getSeekSlider().getValue();
                activePlayer.seek(Duration.seconds(seekSec));
                syncPlayheadFromPlayer(seekSec);
            }
        });

        view.getSeekSlider().setOnMouseReleased(e -> {
            if (activePlayer != null) {
                double seekSec = view.getSeekSlider().getValue();
                activePlayer.seek(Duration.seconds(seekSec));
                syncPlayheadFromPlayer(seekSec);
            }
        });

        view.getPreviewTimelineBtn().setOnAction(e -> previewFullTimeline());
        view.getCancelPreviewBtn().setOnAction(e -> {
            taskManager.cancelPreview();
            view.setPreviewRendering(false, 0.0, "Preview cancelled.");
        });
    }

    private void connectMediaDrawer() {
        view.getImportMediaBtn().setOnAction(e -> importMediaFiles());
        view.getRemoveMediaBtn().setOnAction(e -> removeSelectedMedia());

        view.getMediaFilterGroup().selectedToggleProperty().addListener((obs, o, n) -> applyMediaFilter());
        view.getMediaSearchField().textProperty().addListener((obs, o, n) -> applyMediaFilter());

        view.setMediaCallbacks(
                selected -> {
                    applyMediaFilter();
                    previewInCenter(selected);
                },
                added -> {
                    applyMediaFilter();
                    timelineController.addMediaQuick(added);
                }
        );
    }

    private void applyMediaFilter() {
        String query = view.getMediaSearchField().getText();
        String q = query == null ? "" : query.trim().toLowerCase();

        String typeFilter = null;
        if (view.getFilterVideoBtn().isSelected()) typeFilter = "VIDEO";
        else if (view.getFilterImageBtn().isSelected()) typeFilter = "IMAGE";
        else if (view.getFilterAudioBtn().isSelected()) typeFilter = "AUDIO";

        String finalType = typeFilter;
        List<MediaFile> filtered = allMediaCache.stream()
                .filter(m -> finalType == null || finalType.equalsIgnoreCase(m.getMediaType()))
                .filter(m -> q.isEmpty() || m.getOriginalFilename().toLowerCase().contains(q))
                .toList();

        view.renderMediaCards(filtered);
    }

    // === LIVE TEXT OVERLAY DRAWER & INTERACTIVE PREVIEW POSITIONING ===
    private void connectTextDrawer() {
        final boolean[] syncingTextForm = {false};

        Runnable refreshLiveTextPreview = () -> {
            if (activePreviewMode == PreviewMode.FULL_TIMELINE) {
                return;
            }
            String txt = view.getTextInputField().getText();
            int size = view.getTextFontSizeBox().getValue() != null
                    ? view.getTextFontSizeBox().getValue()
                    : view.getOverlayFontSize();
            String fontFamily = view.getTextFontFamilyBox().getValue() != null
                    ? view.getTextFontFamilyBox().getValue()
                    : TimelineClip.DEFAULT_FONT_FAMILY;
            String colorHex = toHexColor(view.getTextColorPicker().getValue());
            boolean bgEnabled = view.getTextBgCheckBox().isSelected();
            String bgHex = toHexColor(view.getTextBgColorPicker().getValue());
            view.showLiveTextOverlay(
                    txt, size, fontFamily, colorHex, bgEnabled, bgHex,
                    view.getOverlayNormX(), view.getOverlayNormY()
            );
        };

        view.getTextInputField().textProperty().addListener((obs, o, n) -> {
            if (!syncingTextForm[0]) refreshLiveTextPreview.run();
        });
        view.getTextFontFamilyBox().setOnAction(e -> {
            if (!syncingTextForm[0]) refreshLiveTextPreview.run();
        });
        view.getTextFontSizeBox().setOnAction(e -> {
            if (!syncingTextForm[0]) refreshLiveTextPreview.run();
        });
        view.getTextColorPicker().setOnAction(e -> {
            if (!syncingTextForm[0]) refreshLiveTextPreview.run();
        });
        view.getTextBgCheckBox().setOnAction(e -> {
            if (!syncingTextForm[0]) refreshLiveTextPreview.run();
        });
        view.getTextBgColorPicker().setOnAction(e -> {
            if (!syncingTextForm[0]) refreshLiveTextPreview.run();
        });
        view.getTextPositionBox().setOnAction(e -> {
            if (syncingTextForm[0]) return;
            String pos = view.getTextPositionBox().getValue();
            if (pos != null && !"CUSTOM".equalsIgnoreCase(pos)) {
                double[] xy = TimelineClip.presetCoords(pos);
                view.setOverlayNormalizedCoords(xy[0], xy[1]);
            }
            refreshLiveTextPreview.run();
        });

        view.setOnTextOverlayTransformed((nx, ny, newSize, posChanged) -> {
            syncingTextForm[0] = true;
            if (posChanged) {
                view.getTextPositionBox().setValue("CUSTOM");
            }
            view.getTextFontSizeBox().setValue(newSize);
            syncingTextForm[0] = false;

            TimelineClip selected = view.getTextClipsTable().getSelectionModel().getSelectedItem();
            if (selected != null) {
                try {
                    String nextPos = posChanged ? "CUSTOM" : selected.getTextPosition();
                    TimelineClip before = timelineService.getClipById(selected.getClipId());
                    timelineService.updateTextTransform(selected, nextPos, nx, ny, newSize);
                    TimelineClip after = timelineService.getClipById(selected.getClipId());
                    if (before != null && after != null) {
                        historyService.recordOperation(
                                TimelineHistoryService.OP_UPDATE_TEXT,
                                String.format(Locale.US, "Adjust text '%s' (%dpx, %d%%/%d%%)",
                                        after.getClipName(), newSize, Math.round(nx * 100.0), Math.round(ny * 100.0)),
                                selected.getClipId(),
                                List.of(before),
                                List.of(after)
                        );
                    }
                    int keepId = selected.getClipId();
                    onTimelineMutated();
                    timelineController.refreshMediaAndClips();
                    selectTextRowById(keepId);
                    timelineController.setStatus(String.format(
                            Locale.US,
                            "Text updated: %dpx at (%d%%, %d%%).",
                            newSize, Math.round(nx * 100.0), Math.round(ny * 100.0)
                    ));
                } catch (SQLException ex) {
                    showMessage(Alert.AlertType.ERROR, "Could not save text adjustment: " + ex.getMessage());
                }
            }
        });

        view.getMatchSelectedClipBtn().setOnAction(e -> {
            TimelineClip selected = timelineController.getSelectedClip();
            if (selected == null) {
                showMessage(Alert.AlertType.WARNING, "Click a video or image clip on the timeline first.");
                return;
            }
            view.getTextStartField().setText(String.format(Locale.US, "%.2f", selected.getStartTime()));
            view.getTextDurationField().setText(String.format(Locale.US, "%.2f", selected.getDuration()));
            if ("VIDEO".equalsIgnoreCase(selected.getClipType()) || "IMAGE".equalsIgnoreCase(selected.getClipType())) {
                view.selectTextTargetTrack(selected.getTrackId());
            } else if ("TEXT".equalsIgnoreCase(selected.getClipType())) {
                view.selectTextTargetTrack(selected.getTargetTrackId());
            }
        });

        view.getAddTextBtn().setOnAction(e -> {
            try {
                Track overlayTrack = timelineService.getTracks(project.getProjectId()).stream()
                        .filter(t -> "OVERLAY".equalsIgnoreCase(t.getTrackType()))
                        .findFirst()
                        .orElseThrow(() -> new IllegalStateException("No OVERLAY track found."));

                String content = view.getTextInputField().getText();
                double start = Double.parseDouble(view.getTextStartField().getText().trim());
                double duration = Double.parseDouble(view.getTextDurationField().getText().trim());
                int fontSize = view.getTextFontSizeBox().getValue() != null
                        ? view.getTextFontSizeBox().getValue()
                        : view.getOverlayFontSize();
                String fontFamily = view.getTextFontFamilyBox().getValue() != null
                        ? view.getTextFontFamilyBox().getValue()
                        : TimelineClip.DEFAULT_FONT_FAMILY;
                String hexColor = toHexColor(view.getTextColorPicker().getValue());
                boolean bgEnabled = view.getTextBgCheckBox().isSelected();
                String bgHex = toHexColor(view.getTextBgColorPicker().getValue());
                String position = view.getTextPositionBox().getValue() != null
                        ? view.getTextPositionBox().getValue()
                        : TimelineClip.DEFAULT_TEXT_POSITION;
                double textX = "CUSTOM".equalsIgnoreCase(position)
                        ? view.getOverlayNormX()
                        : TimelineClip.presetCoords(position)[0];
                double textY = "CUSTOM".equalsIgnoreCase(position)
                        ? view.getOverlayNormY()
                        : TimelineClip.presetCoords(position)[1];
                EditorStudioView.TextTargetOption targetOpt = view.getTextTargetTrackBox().getValue();
                Integer targetTrackId = targetOpt != null ? targetOpt.trackId() : null;

                int clipId = timelineService.addTextOverlayToTimeline(
                        overlayTrack, content, start, duration,
                        fontSize, fontFamily, hexColor, position, textX, textY,
                        bgEnabled, bgHex, targetTrackId
                );
                TimelineClip created = timelineService.getClipById(clipId);
                if (created != null) {
                    historyService.recordOperation(
                            TimelineHistoryService.OP_ADD_TEXT,
                            "Add text '" + created.getClipName() + "'",
                            clipId,
                            List.of(),
                            List.of(created)
                    );
                }
                view.getTextStartField().setText(String.valueOf(Math.round((start + duration) * 100.0) / 100.0));
                view.getTextInputField().clear();
                onTimelineMutated();
                timelineController.refreshMediaAndClips();
                timelineController.selectClipById(clipId);
                timelineController.setPlayheadSeconds(start);
                selectTextRowById(clipId);
                view.setStudioTip(String.format(
                        Locale.US,
                        "Added text at %.2fs–%.2fs (highlighted in Overlay track) • Drag on Preview to move, drag white corner dot to resize.",
                        start, start + duration
                ));
            } catch (NumberFormatException ex) {
                showMessage(Alert.AlertType.WARNING, "Enter valid numeric Start and Duration seconds.");
            } catch (Exception ex) {
                showMessage(Alert.AlertType.ERROR, "Could not add text overlay: " + ex.getMessage());
            }
        });

        view.getTextClipsTable().getSelectionModel().selectedItemProperty().addListener((obs, oldC, selected) -> {
            if (selected == null) return;
            syncingTextForm[0] = true;
            view.getTextInputField().setText(selected.getTextContent() != null ? selected.getTextContent() : "");
            view.getTextStartField().setText(String.valueOf(selected.getStartTime()));
            view.getTextDurationField().setText(String.valueOf(selected.getDuration()));
            view.getTextFontFamilyBox().setValue(selected.getFontFamily());
            view.getTextFontSizeBox().setValue(selected.getFontSize());
            try {
                view.getTextColorPicker().setValue(Color.web(selected.getTextColor()));
            } catch (Exception ignored) {
                view.getTextColorPicker().setValue(Color.WHITE);
            }
            view.getTextBgCheckBox().setSelected(selected.isTextBgEnabled());
            try {
                view.getTextBgColorPicker().setValue(Color.web(selected.getTextBgColor()));
            } catch (Exception ignored) {
                view.getTextBgColorPicker().setValue(Color.BLACK);
            }
            view.getTextPositionBox().setValue(selected.getTextPosition());
            view.selectTextTargetTrack(selected.getTargetTrackId());
            view.setOverlayNormalizedCoords(selected.getTextX(), selected.getTextY());
            syncingTextForm[0] = false;
            timelineController.selectClipById(selected.getClipId());
            view.setStudioTip("Editing Text: Drag on Preview to move • Drag white corner dot (or scroll wheel) to resize • Click Update Selected to save.");
            if (activePreviewMode == PreviewMode.FULL_TIMELINE) {
                TimelineClip bg = timelineController.findTopMediaClipAt(selected.getStartTime());
                if (bg != null) {
                    previewTimelineClip(bg);
                }
            }
            refreshLiveTextPreview.run();
        });

        view.getUpdateTextBtn().setOnAction(e -> {
            TimelineClip selected = view.getTextClipsTable().getSelectionModel().getSelectedItem();
            if (selected == null) {
                showMessage(Alert.AlertType.WARNING, "Select a text overlay from the list first.");
                return;
            }
            try {
                String newText = view.getTextInputField().getText();
                double newStart = Double.parseDouble(view.getTextStartField().getText().trim());
                double newDur = Double.parseDouble(view.getTextDurationField().getText().trim());
                int fontSize = view.getTextFontSizeBox().getValue() != null
                        ? view.getTextFontSizeBox().getValue()
                        : view.getOverlayFontSize();
                String fontFamily = view.getTextFontFamilyBox().getValue() != null
                        ? view.getTextFontFamilyBox().getValue()
                        : TimelineClip.DEFAULT_FONT_FAMILY;
                String hexColor = toHexColor(view.getTextColorPicker().getValue());
                boolean bgEnabled = view.getTextBgCheckBox().isSelected();
                String bgHex = toHexColor(view.getTextBgColorPicker().getValue());
                String position = view.getTextPositionBox().getValue() != null
                        ? view.getTextPositionBox().getValue()
                        : TimelineClip.DEFAULT_TEXT_POSITION;
                double textX = "CUSTOM".equalsIgnoreCase(position)
                        ? view.getOverlayNormX()
                        : TimelineClip.presetCoords(position)[0];
                double textY = "CUSTOM".equalsIgnoreCase(position)
                        ? view.getOverlayNormY()
                        : TimelineClip.presetCoords(position)[1];
                EditorStudioView.TextTargetOption targetOpt = view.getTextTargetTrackBox().getValue();
                Integer targetTrackId = targetOpt != null ? targetOpt.trackId() : null;

                TimelineClip before = timelineService.getClipById(selected.getClipId());
                timelineService.updateTextOverlay(
                        selected, newText, newStart, newDur,
                        fontSize, fontFamily, hexColor, position, textX, textY,
                        bgEnabled, bgHex, targetTrackId
                );
                TimelineClip after = timelineService.getClipById(selected.getClipId());
                if (before != null && after != null) {
                    historyService.recordOperation(
                            TimelineHistoryService.OP_UPDATE_TEXT,
                            "Update text '" + after.getClipName() + "'",
                            selected.getClipId(),
                            List.of(before),
                            List.of(after)
                    );
                }
                int keepId = selected.getClipId();
                onTimelineMutated();
                timelineController.refreshMediaAndClips();
                selectTextRowById(keepId);
            } catch (NumberFormatException ex) {
                showMessage(Alert.AlertType.WARNING, "Enter valid numeric Start and Duration seconds.");
            } catch (Exception ex) {
                showMessage(Alert.AlertType.ERROR, "Could not update text: " + ex.getMessage());
            }
        });

        view.getDeleteTextBtn().setOnAction(e -> {
            TimelineClip selected = view.getTextClipsTable().getSelectionModel().getSelectedItem();
            if (selected == null) {
                showMessage(Alert.AlertType.WARNING, "Select a text overlay to delete.");
                return;
            }
            try {
                TimelineClip before = timelineService.getClipById(selected.getClipId());
                timelineService.deleteClip(selected.getClipId());
                if (before != null) {
                    historyService.recordOperation(
                            TimelineHistoryService.OP_DELETE_CLIP,
                            "Delete text '" + selected.getClipName() + "'",
                            null,
                            List.of(before),
                            List.of()
                    );
                }
                view.hideLiveTextOverlay();
                onTimelineMutated();
                timelineController.refreshMediaAndClips();
            } catch (SQLException ex) {
                showMessage(Alert.AlertType.ERROR, "Could not delete text: " + ex.getMessage());
            }
        });
    }

    private void selectTextRowById(int clipId) {
        for (TimelineClip item : view.getTextClipsTable().getItems()) {
            if (item.getClipId() == clipId) {
                view.getTextClipsTable().getSelectionModel().select(item);
                return;
            }
        }
    }

    // === COLOR GRADING & FILTERS DRAWER (LIVE PREVIEW + PERSIST) ===
    private void connectFiltersDrawer() {
        Runnable applyLivePreviewFromSliders = () -> {
            if (syncingFilterControls) return;
            if (activePreviewMode == PreviewMode.FULL_TIMELINE) return;
            view.applyPreviewVisualFilter(
                    view.getActiveFilterPreset(),
                    view.getBrightnessSlider().getValue(),
                    view.getContrastSlider().getValue(),
                    view.getSaturationSlider().getValue(),
                    view.getBlurSlider().getValue()
            );
        };

        for (var entry : view.getFilterPresetButtons().entrySet()) {
            String code = entry.getKey();
            entry.getValue().setOnAction(e -> {
                syncingFilterControls = true;
                view.setActiveFilterPreset(code);
                switch (code) {
                    case "GRAYSCALE" -> {
                        view.getBrightnessSlider().setValue(0.0);
                        view.getContrastSlider().setValue(1.0);
                        view.getSaturationSlider().setValue(0.0);
                        view.getBlurSlider().setValue(0.0);
                    }
                    case "BW_DRAMATIC" -> {
                        view.getBrightnessSlider().setValue(-0.04);
                        view.getContrastSlider().setValue(1.35);
                        view.getSaturationSlider().setValue(0.0);
                        view.getBlurSlider().setValue(0.0);
                    }
                    case "WARM" -> {
                        view.getBrightnessSlider().setValue(0.04);
                        view.getContrastSlider().setValue(1.06);
                        view.getSaturationSlider().setValue(1.18);
                        view.getBlurSlider().setValue(0.0);
                    }
                    case "COOL" -> {
                        view.getBrightnessSlider().setValue(0.0);
                        view.getContrastSlider().setValue(1.05);
                        view.getSaturationSlider().setValue(1.10);
                        view.getBlurSlider().setValue(0.0);
                    }
                    case "VINTAGE" -> {
                        view.getBrightnessSlider().setValue(0.02);
                        view.getContrastSlider().setValue(1.08);
                        view.getSaturationSlider().setValue(0.82);
                        view.getBlurSlider().setValue(0.0);
                    }
                    case "VIVID" -> {
                        view.getBrightnessSlider().setValue(0.03);
                        view.getContrastSlider().setValue(1.18);
                        view.getSaturationSlider().setValue(1.45);
                        view.getBlurSlider().setValue(0.0);
                    }
                    case "SOFT_BLUR" -> {
                        view.getBrightnessSlider().setValue(0.0);
                        view.getContrastSlider().setValue(1.0);
                        view.getSaturationSlider().setValue(1.0);
                        view.getBlurSlider().setValue(3.0);
                    }
                    default -> {
                        view.getBrightnessSlider().setValue(0.0);
                        view.getContrastSlider().setValue(1.0);
                        view.getSaturationSlider().setValue(1.0);
                        view.getBlurSlider().setValue(0.0);
                    }
                }
                syncingFilterControls = false;
                applyLivePreviewFromSliders.run();
                view.setFilterStatus("Previewing '" + TimelineClip.filterDisplayName(code) + "'. Click 'Apply to Selected Clip' to save.");
            });
        }

        Runnable onManualSliderChange = () -> {
            if (syncingFilterControls) return;
            String cur = view.getActiveFilterPreset();
            // Keep tint presets (WARM/COOL/VINTAGE) so users can fine-tune them; otherwise mark CUSTOM
            if (!"WARM".equals(cur) && !"COOL".equals(cur) && !"VINTAGE".equals(cur)) {
                view.setActiveFilterPreset("CUSTOM");
            }
            applyLivePreviewFromSliders.run();
            view.setFilterStatus("Live preview updated. Click 'Apply to Selected Clip' to save.");
        };

        view.getBrightnessSlider().valueProperty().addListener((obs, o, n) -> onManualSliderChange.run());
        view.getContrastSlider().valueProperty().addListener((obs, o, n) -> onManualSliderChange.run());
        view.getSaturationSlider().valueProperty().addListener((obs, o, n) -> onManualSliderChange.run());
        view.getBlurSlider().valueProperty().addListener((obs, o, n) -> onManualSliderChange.run());

        view.getApplyFilterBtn().setOnAction(e -> saveFilterToSelectedClip(false));
        view.getResetFilterBtn().setOnAction(e -> {
            syncingFilterControls = true;
            view.setActiveFilterPreset("NONE");
            view.getBrightnessSlider().setValue(0.0);
            view.getContrastSlider().setValue(1.0);
            view.getSaturationSlider().setValue(1.0);
            view.getBlurSlider().setValue(0.0);
            syncingFilterControls = false;
            view.clearPreviewVisualFilter();
            TimelineClip sel = resolveFilterTargetClip();
            if (sel != null) {
                saveFilterToSelectedClip(true);
            } else {
                view.setFilterStatus("Reset to Normal.");
            }
        });

        syncFiltersDrawerToClip(null);
    }

    private TimelineClip resolveFilterTargetClip() {
        TimelineClip selected = timelineController != null ? timelineController.getSelectedClip() : null;
        if (selected != null && ("VIDEO".equalsIgnoreCase(selected.getClipType())
                || "IMAGE".equalsIgnoreCase(selected.getClipType()))) {
            return selected;
        }
        if (activePreviewMode == PreviewMode.TIMELINE_CLIP && activePreviewClip != null
                && ("VIDEO".equalsIgnoreCase(activePreviewClip.getClipType())
                || "IMAGE".equalsIgnoreCase(activePreviewClip.getClipType()))) {
            return activePreviewClip;
        }
        return null;
    }

    private void syncFiltersDrawerToClip(TimelineClip clip) {
        boolean valid = clip != null && ("VIDEO".equalsIgnoreCase(clip.getClipType())
                || "IMAGE".equalsIgnoreCase(clip.getClipType()));
        syncingFilterControls = true;
        if (valid) {
            view.setFilterTargetLabel("Editing clip: " + clip.getClipName(), true);
            view.setActiveFilterPreset(clip.getFilterPreset());
            view.getBrightnessSlider().setValue(clip.getBrightness());
            view.getContrastSlider().setValue(clip.getContrast());
            view.getSaturationSlider().setValue(clip.getSaturation());
            view.getBlurSlider().setValue(clip.getBlur());
            view.setFilterStatus(clip.hasVisualFilter()
                    ? "Active: " + TimelineClip.filterDisplayName(clip.getFilterPreset()) + " (live preview synced)."
                    : "Normal — pick a preset or adjust sliders for live preview.");
        } else {
            view.setFilterTargetLabel("Click a Video or Image clip on the timeline to adjust its colors & filters.", false);
            view.setActiveFilterPreset("NONE");
            view.getBrightnessSlider().setValue(0.0);
            view.getContrastSlider().setValue(1.0);
            view.getSaturationSlider().setValue(1.0);
            view.getBlurSlider().setValue(0.0);
            view.setFilterStatus("No Video/Image clip selected.");
        }
        syncingFilterControls = false;
    }

    private void saveFilterToSelectedClip(boolean isReset) {
        TimelineClip target = resolveFilterTargetClip();
        if (target == null) {
            showMessage(Alert.AlertType.WARNING, "Click a Video or Image clip on the timeline first.");
            return;
        }
        try {
            String preset = isReset ? "NONE" : view.getActiveFilterPreset();
            double b = isReset ? 0.0 : view.getBrightnessSlider().getValue();
            double c = isReset ? 1.0 : view.getContrastSlider().getValue();
            double s = isReset ? 1.0 : view.getSaturationSlider().getValue();
            double blur = isReset ? 0.0 : view.getBlurSlider().getValue();

            TimelineClip before = timelineService.getClipById(target.getClipId());
            timelineService.updateClipFilter(target, preset, b, c, s, blur);
            TimelineClip after = timelineService.getClipById(target.getClipId());

            if (before != null && after != null) {
                historyService.recordOperation(
                        TimelineHistoryService.OP_UPDATE_FILTER,
                        String.format(
                                Locale.US,
                                "Filter '%s' → %s",
                                target.getClipName(),
                                TimelineClip.filterDisplayName(after.getFilterPreset())
                        ),
                        target.getClipId(),
                        List.of(before),
                        List.of(after)
                );
                activePreviewClip = after;
                syncFiltersDrawerToClip(after);
                view.applyPreviewVisualFilter(
                        after.getFilterPreset(),
                        after.getBrightness(),
                        after.getContrast(),
                        after.getSaturation(),
                        after.getBlur()
                );
            }

            onTimelineMutated();
            timelineController.refreshMediaAndClips();
            String msg = isReset
                    ? "Reset color & filter on '" + target.getClipName() + "'."
                    : "Saved filter (" + TimelineClip.filterDisplayName(after != null ? after.getFilterPreset() : preset)
                            + ") to '" + target.getClipName() + "'.";
            view.setFilterStatus(msg);
            timelineController.setStatus(msg);
        } catch (Exception ex) {
            showMessage(Alert.AlertType.ERROR, "Could not save filter: " + ex.getMessage());
        }
    }

    // === STANDALONE FFMPEG EDIT TOOLS (TRIM, CROP, ROTATE, SPEED, MERGE) ===
    private void connectToolsDrawer() {
        view.getEditVideoSelector().setOnAction(e -> updateEditVideoInfo());

        view.getCropHalfBtn().setOnAction(e -> applyCropPreset("HALF"));
        view.getCropSquareBtn().setOnAction(e -> applyCropPreset("1:1"));
        view.getCrop169Btn().setOnAction(e -> applyCropPreset("16:9"));
        view.getCrop916Btn().setOnAction(e -> applyCropPreset("9:16"));

        view.getTrimBtn().setOnAction(e -> {
            MediaFile v = requireEditVideo();
            if (v == null) return;
            try {
                double start = Double.parseDouble(view.getTrimStartField().getText().trim());
                double dur = Double.parseDouble(view.getTrimDurationField().getText().trim());
                Path out = createTempEditPath(v, "trimmed");
                runEditTask(flag -> editingController.trimTask(v, start, dur, out, flag), "Trimming video...");
            } catch (Exception ex) {
                showMessage(Alert.AlertType.WARNING, "Invalid trim values: " + ex.getMessage());
            }
        });

        view.getCropBtn().setOnAction(e -> {
            MediaFile v = requireEditVideo();
            if (v == null) return;
            try {
                int w = Integer.parseInt(view.getCropWField().getText().trim());
                int h = Integer.parseInt(view.getCropHField().getText().trim());
                int x = Integer.parseInt(view.getCropXField().getText().trim());
                int y = Integer.parseInt(view.getCropYField().getText().trim());
                Path out = createTempEditPath(v, "cropped");
                runEditTask(flag -> editingController.cropTask(v, w, h, x, y, out, flag), "Cropping video...");
            } catch (Exception ex) {
                showMessage(Alert.AlertType.WARNING, "Invalid crop values: " + ex.getMessage());
            }
        });

        view.getRotateBtn().setOnAction(e -> {
            MediaFile v = requireEditVideo();
            if (v == null) return;
            Integer deg = view.getRotateBox().getValue();
            if (deg == null) return;
            Path out = createTempEditPath(v, "rotated_" + deg);
            runEditTask(flag -> editingController.rotateTask(v, deg, out, flag), "Rotating video " + deg + "°...");
        });

        view.getSpeedBtn().setOnAction(e -> {
            MediaFile v = requireEditVideo();
            if (v == null) return;
            try {
                String txt = view.getSpeedBox().getEditor().getText();
                if (txt == null || txt.isBlank()) txt = view.getSpeedBox().getValue();
                double spd = Double.parseDouble(txt.trim());
                Path out = createTempEditPath(v, "speed_" + spd + "x");
                runEditTask(flag -> editingController.speedTask(v, spd, out, flag), "Applying " + spd + "x speed...");
            } catch (Exception ex) {
                showMessage(Alert.AlertType.WARNING, "Enter speed between 0.25 and 4.0.");
            }
        });

        view.getMergeBtn().setOnAction(e -> {
            MediaFile first = requireEditVideo();
            if (first == null) return;
            MediaFile second = view.getEditMergeSecondSelector().getValue();
            if (second == null) {
                showMessage(Alert.AlertType.WARNING, "Select a second video to merge.");
                return;
            }
            Path out = createTempEditPath(first, "merged");
            runEditTask(flag -> editingController.mergeTask(first, second, out, flag), "Merging videos...");
        });

        view.getCancelEditBtn().setOnAction(e -> {
            taskManager.cancelEdit();
            view.setEditProcessing(false, 0.0, "Edit cancelled.");
        });
    }

    private void connectExportsDrawer() {
        view.getBrowseExportFolderBtn().setOnAction(e -> browseExportFolder());
        view.getStartExportBtn().setOnAction(e -> startTimelineExport());
        view.getCancelExportBtn().setOnAction(e -> {
            taskManager.cancelExport();
            view.setExporting(false, 0.0, "Cancelling export...");
        });
        view.getOpenExportsFolderBtn().setOnAction(e -> openDirectory(resolveSelectedExportDirectory()));
        view.getPreviewExportBtn().setOnAction(e -> {
            ExportHistory selected = view.getExportTable().getSelectionModel().getSelectedItem();
            if (selected == null) {
                showMessage(Alert.AlertType.WARNING, "Select an export from the list first.");
                return;
            }
            if (!"COMPLETED".equalsIgnoreCase(selected.getExportStatus())) {
                showMessage(Alert.AlertType.WARNING, "Only COMPLETED exports can be previewed.");
                return;
            }
            Path exportPath = Path.of(selected.getOutputPath());
            if (!Files.exists(exportPath)) {
                showMessage(Alert.AlertType.ERROR, "Exported file was not found at:\n" + exportPath);
                return;
            }
            MediaFile mf = new MediaFile();
            mf.setOriginalFilename(selected.getOutputFilename());
            mf.setFilePath(selected.getOutputPath());
            mf.setMediaType("VIDEO");
            previewInCenter(mf);
        });
    }

    private void browseExportFolder() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Select Export Destination Folder");
        Path currentDir = resolveSelectedExportDirectory();
        if (Files.isDirectory(currentDir)) {
            chooser.setInitialDirectory(currentDir.toFile());
        }
        File chosen = chooser.showDialog(stage);
        if (chosen != null) {
            view.getExportFolderField().setText(chosen.getAbsolutePath());
        }
    }

    private Path resolveSelectedExportDirectory() {
        String raw = view.getExportFolderField().getText();
        if (raw != null && !raw.isBlank()) {
            try {
                return Path.of(raw.trim()).toAbsolutePath();
            } catch (Exception ignored) {
            }
        }
        return Path.of(project.getProjectPath(), "Exports").toAbsolutePath();
    }

    private void refreshAllProjectData() {
        refreshMedia();
        refreshTextClips();
        refreshEditHistory();
        refreshExportHistory();
    }

    private void applyCropPreset(String preset) {
        MediaFile v = requireEditVideo();
        if (v == null || v.getWidth() == null || v.getHeight() == null) {
            showMessage(Alert.AlertType.WARNING, "Video dimensions are unknown for presets.");
            return;
        }
        int srcW = v.getWidth();
        int srcH = v.getHeight();
        int targetW;
        int targetH;

        switch (preset) {
            case "HALF" -> {
                targetW = makeEven(srcW / 2);
                targetH = makeEven(srcH / 2);
            }
            case "1:1" -> {
                int side = makeEven(Math.min(srcW, srcH));
                targetW = side;
                targetH = side;
            }
            case "16:9" -> {
                targetW = makeEven(srcW);
                targetH = makeEven((int) Math.round(targetW * 9.0 / 16.0));
                if (targetH > srcH) {
                    targetH = makeEven(srcH);
                    targetW = makeEven((int) Math.round(targetH * 16.0 / 9.0));
                }
            }
            case "9:16" -> {
                targetH = makeEven(srcH);
                targetW = makeEven((int) Math.round(targetH * 9.0 / 16.0));
                if (targetW > srcW) {
                    targetW = makeEven(srcW);
                    targetH = makeEven((int) Math.round(targetW * 16.0 / 9.0));
                }
            }
            default -> {
                return;
            }
        }

        int x = Math.max(0, (srcW - targetW) / 2);
        int y = Math.max(0, (srcH - targetH) / 2);

        view.getCropWField().setText(String.valueOf(targetW));
        view.getCropHField().setText(String.valueOf(targetH));
        view.getCropXField().setText(String.valueOf(x));
        view.getCropYField().setText(String.valueOf(y));
    }

    private int makeEven(int val) {
        int v = Math.max(2, val);
        return (v % 2 == 0) ? v : v - 1;
    }

    private void refreshMedia() {
        try {
            allMediaCache = mediaService.getProjectMedia(project.getProjectId());
            applyMediaFilter();

            List<MediaFile> videos = allMediaCache.stream()
                    .filter(m -> "VIDEO".equalsIgnoreCase(m.getMediaType()))
                    .toList();
            view.setEditVideos(videos);
            updateEditVideoInfo();
        } catch (SQLException e) {
            showMessage(Alert.AlertType.ERROR, "Failed to load media: " + e.getMessage());
        }
    }

    private void refreshTextClips() {
        try {
            List<Track> tracks = timelineService.getTracks(project.getProjectId());
            List<Track> videoTracks = tracks.stream()
                    .filter(t -> "VIDEO".equalsIgnoreCase(t.getTrackType()))
                    .toList();
            view.setVideoTrackTargets(videoTracks);

            List<TimelineClip> texts = new ArrayList<>();
            for (Track track : tracks) {
                if ("OVERLAY".equalsIgnoreCase(track.getTrackType())) {
                    texts.addAll(timelineService.getClips(track.getTrackId()));
                }
            }
            view.setTextItems(texts);
        } catch (SQLException e) {
            showMessage(Alert.AlertType.ERROR, "Failed to load text overlays: " + e.getMessage());
        }
    }

    private void refreshEditHistory() {
        try {
            view.setEditOperations(operationDAO.getOperations(project.getProjectId()));
        } catch (SQLException ignored) {
        }
    }

    private void refreshExportHistory() {
        try {
            view.setExportItems(exportService.getProjectExports(project.getProjectId()));
        } catch (SQLException e) {
            showMessage(Alert.AlertType.ERROR, "Failed to load export history: " + e.getMessage());
        }
    }

    private void updateEditVideoInfo() {
        MediaFile selected = view.getEditVideoSelector().getValue();
        if (selected == null) {
            view.setEditVideoInfo("No videos imported yet.");
            return;
        }
        view.setEditVideoInfo(String.format(
                "%s | Duration: %s | Size: %s",
                selected.getOriginalFilename(),
                selected.getFormattedDuration(),
                selected.getDimensions()
        ));
        if (selected.getWidth() != null && selected.getHeight() != null) {
            view.getCropWField().setText(String.valueOf(selected.getWidth() / 2));
            view.getCropHField().setText(String.valueOf(selected.getHeight() / 2));
        }
        if (selected.getDuration() > 0) {
            double suggestedDur = Math.min(5.0, Math.round(selected.getDuration() * 100.0) / 100.0);
            view.getTrimStartField().setText("0");
            view.getTrimDurationField().setText(String.valueOf(suggestedDur));
        }
    }

    private MediaFile requireEditVideo() {
        MediaFile v = view.getEditVideoSelector().getValue();
        if (v == null) {
            showMessage(Alert.AlertType.WARNING, "Please select a video first.");
        }
        return v;
    }

    private Path createTempEditPath(MediaFile media, String tag) {
        String name = media.getOriginalFilename();
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        return Path.of(project.getProjectPath(), "ProjectData", "Temp",
                stem + "_" + tag + "_" + UUID.randomUUID().toString().substring(0, 6) + ".mp4");
    }

    private void runEditTask(Function<AtomicBoolean, Task<Path>> editTaskFactory, String status) {
        if (taskManager.isEditRunning()) {
            showMessage(Alert.AlertType.INFORMATION, "An FFmpeg edit is already running. Cancel it or wait for it to finish.");
            return;
        }

        AtomicBoolean cancelFlag = new AtomicBoolean(false);
        Task<Path> editTask = editTaskFactory.apply(cancelFlag);

        view.setEditProcessing(true, 0.0, status);

        Task<MediaFile> worker = new Task<>() {
            @Override
            protected MediaFile call() throws Exception {
                editTask.run();
                if (cancelFlag.get() || isCancelled() || editTask.isCancelled()) {
                    throw new CancellationException("Edit cancelled.");
                }
                Path out;
                try {
                    out = editTask.get();
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause();
                    if (cause instanceof CancellationException ce) {
                        throw ce;
                    }
                    throw (cause instanceof Exception e) ? e : new Exception(cause);
                }
                try {
                    if (cancelFlag.get() || isCancelled()) {
                        throw new CancellationException("Edit cancelled.");
                    }
                    updateMessage("Importing processed clip into Media Library...");
                    return mediaService.importMedia(out, project);
                } finally {
                    Files.deleteIfExists(out);
                }
            }
        };

        editTask.progressProperty().addListener((obs, o, n) -> {
            if (worker.isRunning() && !cancelFlag.get() && n != null && n.doubleValue() >= 0) {
                String msg = editTask.getMessage();
                view.setEditProcessing(true, n.doubleValue(), (msg != null && !msg.isBlank()) ? msg : status);
            }
        });
        editTask.messageProperty().addListener((obs, o, n) -> {
            if (worker.isRunning() && !cancelFlag.get() && n != null && !n.isBlank()) {
                view.setEditProcessing(true, Math.max(0.0, editTask.getProgress()), n);
            }
        });
        worker.messageProperty().addListener((obs, o, n) -> {
            if (worker.isRunning() && !cancelFlag.get() && n != null && !n.isBlank()) {
                view.setEditProcessing(true, ProgressIndicator.INDETERMINATE_PROGRESS, n);
            }
        });

        worker.setOnSucceeded(e -> {
            MediaFile imported = worker.getValue();
            projectService.touchProject(project.getProjectId());
            view.setEditProcessing(false, 0.0, "Saved to Media Library: " + imported.getOriginalFilename());
            refreshMedia();
            refreshEditHistory();
            timelineController.refreshMediaAndClips();
            previewInCenter(imported);
        });

        worker.setOnCancelled(e -> view.setEditProcessing(false, 0.0, "Edit cancelled."));

        worker.setOnFailed(e -> {
            Throwable err = worker.getException();
            if (err instanceof CancellationException || cancelFlag.get()) {
                view.setEditProcessing(false, 0.0, "Edit cancelled.");
                return;
            }
            view.setEditProcessing(false, 0.0, "Edit failed.");
            showMessage(Alert.AlertType.ERROR, "FFmpeg failed:\n" + (err != null ? err.getMessage() : "Unknown"));
        });

        if (!taskManager.submitEdit(worker, cancelFlag)) {
            view.setEditProcessing(false, 0.0, "Another edit is already running.");
        }
    }

    // === MULTI-THREADED BATCH MEDIA IMPORT (FIXED THREAD POOL) ===
    private void importMediaFiles() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Import Media Files");
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter(
                        "All Supported Media",
                        "*.mp4", "*.mov", "*.avi", "*.mkv", "*.wmv", "*.webm", "*.flv", "*.m4v",
                        "*.jpg", "*.jpeg", "*.jfif", "*.png", "*.webp", "*.bmp", "*.gif", "*.tif", "*.tiff", "*.heic", "*.avif", "*.ico",
                        "*.mp3", "*.wav", "*.aac", "*.m4a", "*.ogg", "*.flac", "*.wma"
                ),
                new FileChooser.ExtensionFilter(
                        "Images",
                        "*.jpg", "*.jpeg", "*.jfif", "*.png", "*.webp", "*.bmp", "*.gif", "*.tif", "*.tiff", "*.heic", "*.avif", "*.ico"
                ),
                new FileChooser.ExtensionFilter(
                        "Videos",
                        "*.mp4", "*.mov", "*.avi", "*.mkv", "*.wmv", "*.webm", "*.flv", "*.m4v"
                ),
                new FileChooser.ExtensionFilter(
                        "Audio",
                        "*.mp3", "*.wav", "*.aac", "*.m4a", "*.ogg", "*.flac", "*.wma"
                ),
                new FileChooser.ExtensionFilter("All Files", "*.*")
        );

        List<File> files = chooser.showOpenMultipleDialog(stage);
        if (files == null || files.isEmpty()) return;

        view.setMediaImporting(true, 0, "Importing " + files.size() + " file(s)...");
        Task<String> importTask = new Task<>() {
            @Override
            protected String call() {
                AtomicInteger ok = new AtomicInteger(0);
                AtomicInteger completed = new AtomicInteger(0);
                List<String> errs = java.util.Collections.synchronizedList(new ArrayList<>());
                List<Future<?>> futures = new ArrayList<>();
                int total = files.size();

                for (File f : files) {
                    futures.add(taskManager.getImportExecutor().submit(() -> {
                        try {
                            mediaService.importMedia(f.toPath(), project);
                            ok.incrementAndGet();
                        } catch (IOException | SQLException ex) {
                            errs.add(f.getName() + ": " + ex.getMessage());
                        } finally {
                            int done = completed.incrementAndGet();
                            updateProgress(done, total);
                            updateMessage(String.format(Locale.US, "Imported %d / %d (%s)", done, total, f.getName()));
                        }
                    }));
                }

                for (Future<?> future : futures) {
                    try {
                        future.get();
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        break;
                    } catch (ExecutionException ex) {
                        errs.add(ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage());
                    }
                }

                return "Imported " + ok.get() + " file(s)." + (errs.isEmpty() ? "" : "\n" + String.join("\n", errs));
            }
        };

        importTask.progressProperty().addListener((obs, o, n) ->
                view.setMediaImporting(true, n.doubleValue(), importTask.getMessage()));
        importTask.messageProperty().addListener((obs, o, n) ->
                view.setMediaImporting(true, importTask.getProgress(), n));

        importTask.setOnSucceeded(e -> {
            projectService.touchProject(project.getProjectId());
            view.setMediaImporting(false, 0, importTask.getValue());
            refreshMedia();
            timelineController.refreshMediaAndClips();
        });
        importTask.setOnFailed(e -> view.setMediaImporting(false, 0, "Import failed."));

        taskManager.submitImportCoordinator(importTask);
    }

    private void removeSelectedMedia() {
        MediaFile selected = view.getSelectedMedia();
        if (selected == null) {
            showMessage(Alert.AlertType.WARNING, "Click a media card first to select it.");
            return;
        }
        int timelineUsage = 0;
        try {
            timelineUsage = mediaService.countTimelineUsages(selected.getMediaId());
        } catch (SQLException ignored) {
        }

        String prompt = "Remove " + selected.getOriginalFilename() + " from project?";
        if (timelineUsage > 0) {
            prompt += "\n\nThis media is currently used by " + timelineUsage
                    + " clip(s) on the timeline. Those timeline clip(s) will also be removed.";
        }

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, prompt, ButtonType.OK, ButtonType.CANCEL);
        confirm.setHeaderText(null);
        confirm.showAndWait().ifPresent(resp -> {
            if (resp == ButtonType.OK) {
                taskManager.cancelPreview();
                disposePlayer();
                try {
                    mediaService.removeMedia(selected);
                    projectService.touchProject(project.getProjectId());
                    refreshMedia();
                    timelineController.refreshMediaAndClips();
                    onTimelineMutated();
                } catch (IOException | SQLException ex) {
                    showMessage(Alert.AlertType.ERROR, "Could not remove media: " + ex.getMessage());
                }
            }
        });
    }

    // === BACKGROUND FULL TIMELINE EXPORT (WITH LIVE % & CANCEL) ===
    private void startTimelineExport() {
        if (taskManager.isExportRunning()) {
            showMessage(Alert.AlertType.INFORMATION, "An export is already in progress. Cancel it or wait for completion.");
            return;
        }

        String filename = view.getExportFilenameField().getText();
        String format = view.getExportFormatBox().getValue();
        String rawRes = view.getExportResolutionBox().getEditor().getText();
        final String resolution = (rawRes == null || rawRes.isBlank())
                ? view.getExportResolutionBox().getValue()
                : rawRes.trim();
        Integer fps = view.getExportFpsBox().getValue();
        int frameRate = fps != null ? fps : 30;
        Path outputDir = resolveSelectedExportDirectory();

        AtomicBoolean cancelFlag = new AtomicBoolean(false);
        view.setExporting(true, 0.0, "Exporting... 0%");

        Task<Path> task = new Task<>() {
            @Override
            protected Path call() throws Exception {
                FFmpegService.ProgressListener listener = (fraction, detail) -> {
                    if (isCancelled() || cancelFlag.get()) return;
                    updateProgress(fraction, 1.0);
                    updateMessage("Exporting... " + detail);
                };
                return exportService.exportProjectTimeline(
                        project, filename, resolution, frameRate, format, outputDir, listener, cancelFlag
                );
            }
        };

        task.progressProperty().addListener((obs, o, n) -> {
            if (task.isRunning()) {
                view.setExporting(true, Math.max(0.0, n.doubleValue()),
                        task.getMessage() != null ? task.getMessage() : "Exporting...");
            }
        });
        task.messageProperty().addListener((obs, o, n) -> {
            if (task.isRunning() && n != null) {
                view.setExporting(true, Math.max(0.0, task.getProgress()), n);
            }
        });

        task.setOnSucceeded(e -> {
            Path out = task.getValue();
            projectService.touchProject(project.getProjectId());
            view.setExporting(false, 0.0, "Export completed: " + out.getFileName());
            refreshExportHistory();
            showMessage(Alert.AlertType.INFORMATION, "Exported successfully:\n" + out);
        });

        task.setOnCancelled(e -> {
            view.setExporting(false, 0.0, "Export cancelled.");
            refreshExportHistory();
        });

        task.setOnFailed(e -> {
            Throwable err = task.getException();
            if (err instanceof CancellationException || cancelFlag.get()) {
                view.setExporting(false, 0.0, "Export cancelled.");
                refreshExportHistory();
                return;
            }
            view.setExporting(false, 0.0, "Export failed.");
            refreshExportHistory();
            showMessage(Alert.AlertType.ERROR, "Export failed:\n" + (err != null ? err.getMessage() : "Unknown"));
        });

        if (!taskManager.submitExport(task, cancelFlag)) {
            view.setExporting(false, 0.0, "Export already running.");
        }
    }

    // === BACKGROUND 360p FULL TIMELINE PREVIEW RENDER ===
    private void previewFullTimeline() {
        disposePlayer();
        view.hideLiveTextOverlay();
        AtomicBoolean cancelFlag = new AtomicBoolean(false);
        view.setPreviewRendering(true, 0.0, "Rendering preview (360p)... 0%");

        Task<Path> previewTask = new Task<>() {
            @Override
            protected Path call() throws Exception {
                FFmpegService.ProgressListener listener = (fraction, detail) -> {
                    if (isCancelled() || cancelFlag.get()) return;
                    updateProgress(fraction, 1.0);
                    updateMessage("Rendering preview (360p)... " + detail);
                };
                return exportService.renderTimelinePreview(project, listener, cancelFlag);
            }
        };

        previewTask.progressProperty().addListener((obs, o, n) -> {
            if (previewTask.isRunning()) {
                view.setPreviewRendering(true, Math.max(0.0, n.doubleValue()),
                        previewTask.getMessage() != null ? previewTask.getMessage() : "Rendering preview...");
            }
        });
        previewTask.messageProperty().addListener((obs, o, n) -> {
            if (previewTask.isRunning() && n != null) {
                view.setPreviewRendering(true, Math.max(0.0, previewTask.getProgress()), n);
            }
        });

        previewTask.setOnSucceeded(e -> {
            if (cancelFlag.get()) {
                view.setPreviewRendering(false, 0.0, "Preview cancelled.");
                return;
            }
            Path previewFile = previewTask.getValue();
            view.setPreviewRendering(false, 0.0, "Full Timeline Preview");

            MediaFile mf = new MediaFile();
            mf.setOriginalFilename("Full Timeline Preview");
            mf.setFilePath(previewFile.toAbsolutePath().toString());
            mf.setMediaType("VIDEO");
            double startAt = timelineController.getPlayheadSeconds();
            previewInCenter(mf, PreviewMode.FULL_TIMELINE, null, startAt, true);
        });

        previewTask.setOnCancelled(e -> view.setPreviewRendering(false, 0.0, "Preview cancelled."));

        previewTask.setOnFailed(e -> {
            Throwable err = previewTask.getException();
            if (err instanceof CancellationException || cancelFlag.get()) {
                view.setPreviewRendering(false, 0.0, "Preview cancelled.");
                return;
            }
            view.setPreviewRendering(false, 0.0, "Timeline preview failed.");
            showMessage(
                    Alert.AlertType.WARNING,
                    err != null ? err.getMessage() : "Could not render timeline preview."
            );
        });

        taskManager.submitPreview(previewTask, cancelFlag);
    }

    private void previewTimelineClip(TimelineClip clip) {
        if (clip == null) return;

        if ("TEXT".equalsIgnoreCase(clip.getClipType())) {
            TimelineClip bg = timelineController.findTopMediaClipAt(clip.getStartTime());
            if (bg != null && bg.getMediaId() != null) {
                previewTimelineClip(bg);
            }
            refreshTextClips();
            view.selectDrawer(DrawerTab.TEXT);
            selectTextRowById(clip.getClipId());
            view.showLiveTextOverlay(
                    clip.getTextContent(),
                    clip.getFontSize(),
                    clip.getFontFamily(),
                    clip.getTextColor(),
                    clip.isTextBgEnabled(),
                    clip.getTextBgColor(),
                    clip.getTextX(),
                    clip.getTextY()
            );
            view.setStudioTip("Text Selected: Drag text on Preview to move • Drag white corner dot (or mouse wheel) to resize • Toggle Background in Text panel.");
            return;
        }

        if ("AUDIO".equalsIgnoreCase(clip.getClipType())) {
            view.setStudioTip("Audio Clip Selected: Drag edges to trim • Adjust Volume (0–200%), Mute, or Fade In/Out below, then click Apply Audio.");
        } else {
            view.setStudioTip("Clip Selected: Drag center to move • Drag left/right edges to trim • Press S to split at playhead • Pick a Transition below.");
        }

        if (clip.getMediaId() == null) return;
        allMediaCache.stream()
                .filter(m -> m.getMediaId() == clip.getMediaId())
                .findFirst()
                .ifPresent(media -> {
                    double playhead = timelineController.getPlayheadSeconds();
                    double seekSrc = clip.getSourceIn();
                    if (playhead >= clip.getStartTime() && playhead <= clip.getStartTime() + clip.getDuration()) {
                        seekSrc = clip.getSourceIn() + (playhead - clip.getStartTime());
                    }
                    previewInCenter(media, PreviewMode.TIMELINE_CLIP, clip, seekSrc, false);
                });
    }

    private void handlePlayheadScrub(double timelineSec, boolean isFinalRelease) {
        if (activePreviewMode == PreviewMode.FULL_TIMELINE && activePlayer != null) {
            Duration totalDur = activePlayer.getTotalDuration();
            double total = (totalDur != null && totalDur.toSeconds() > 0) ? totalDur.toSeconds() : timelineSec;
            double clamped = Math.max(0.0, Math.min(timelineSec, total));
            activePlayer.seek(Duration.seconds(clamped));
            view.setPlayerProgress(clamped, total);
            return;
        }

        if (activePreviewMode == PreviewMode.TIMELINE_CLIP
                && activePreviewClip != null
                && activePlayer != null
                && timelineSec >= activePreviewClip.getStartTime()
                && timelineSec <= activePreviewClip.getStartTime() + activePreviewClip.getDuration()) {
            double srcSec = activePreviewClip.getSourceIn() + (timelineSec - activePreviewClip.getStartTime());
            Duration totalDur = activePlayer.getTotalDuration();
            double total = (totalDur != null && totalDur.toSeconds() > 0) ? totalDur.toSeconds() : srcSec;
            double clamped = Math.max(0.0, Math.min(srcSec, total));
            activePlayer.seek(Duration.seconds(clamped));
            view.setPlayerProgress(clamped, total);
            return;
        }

        TimelineClip hit = timelineController.findTopMediaClipAt(timelineSec);
        if (hit != null && hit.getMediaId() != null) {
            MediaFile media = allMediaCache.stream()
                    .filter(m -> m.getMediaId() == hit.getMediaId())
                    .findFirst()
                    .orElse(null);

            if (media != null) {
                if (previewService.isImage(media)) {
                    boolean alreadyShowing = activePreviewMode == PreviewMode.TIMELINE_CLIP
                            && activePreviewClip != null
                            && activePreviewClip.getClipId() == hit.getClipId();
                    if (!alreadyShowing) {
                        previewInCenter(media, PreviewMode.TIMELINE_CLIP, hit, null, false);
                    }
                    return;
                }
                if (isFinalRelease) {
                    double srcSec = hit.getSourceIn() + (timelineSec - hit.getStartTime());
                    previewInCenter(media, PreviewMode.TIMELINE_CLIP, hit, srcSec, false);
                }
            }
        } else if (isFinalRelease) {
            if (activePlayer != null && activePlayer.getStatus() == MediaPlayer.Status.PLAYING) {
                activePlayer.pause();
            }
            view.setPreviewStatus(String.format(Locale.US, "Playhead: %.2fs (Empty Gap)", timelineSec), false);
        }
    }

    private void syncPlayheadFromPlayer(double playerSeconds) {
        if (timelineController == null) return;
        if (activePreviewMode == PreviewMode.FULL_TIMELINE) {
            timelineController.setPlayheadSeconds(playerSeconds);
        } else if (activePreviewMode == PreviewMode.TIMELINE_CLIP && activePreviewClip != null) {
            double timelinePos = activePreviewClip.getStartTime()
                    + (playerSeconds - activePreviewClip.getSourceIn());
            double clipEnd = activePreviewClip.getStartTime() + activePreviewClip.getDuration();
            double clamped = Math.max(activePreviewClip.getStartTime(), Math.min(timelinePos, clipEnd));
            timelineController.setPlayheadSeconds(clamped);
        }
    }

    // === EMBEDDED MEDIA PLAYER PREVIEW & CACHED FFMPEG PROXY FALLBACK ===
    private void previewInCenter(MediaFile media) {
        previewInCenter(media, PreviewMode.STANDALONE_MEDIA, null, null, false);
    }

    private void previewInCenter(
            MediaFile media,
            PreviewMode mode,
            TimelineClip timelineClip,
            Double initialSeekSeconds,
            boolean autoPlay) {
        previewInCenter(media, mode, timelineClip, initialSeekSeconds, autoPlay, null, true);
    }

    private void previewInCenter(
            MediaFile media,
            PreviewMode mode,
            TimelineClip timelineClip,
            Double initialSeekSeconds,
            boolean autoPlay,
            Path playbackOverridePath,
            boolean allowProxyFallback) {
        if (!previewService.canPreview(media)) {
            return;
        }

        if (playbackOverridePath == null && mode != PreviewMode.FULL_TIMELINE) {
            taskManager.cancelPreview();
            view.setPreviewRendering(false, 0.0, "");
        }

        disposePlayer();
        this.activePreviewMode = mode;
        this.activePreviewClip = timelineClip;

        if (mode == PreviewMode.TIMELINE_CLIP && timelineClip != null
                && ("VIDEO".equalsIgnoreCase(timelineClip.getClipType())
                || "IMAGE".equalsIgnoreCase(timelineClip.getClipType()))) {
            syncFiltersDrawerToClip(timelineClip);
            view.applyPreviewVisualFilter(
                    timelineClip.getFilterPreset(),
                    timelineClip.getBrightness(),
                    timelineClip.getContrast(),
                    timelineClip.getSaturation(),
                    timelineClip.getBlur()
            );
        } else {
            view.clearPreviewVisualFilter();
            if (mode == PreviewMode.TIMELINE_CLIP) {
                syncFiltersDrawerToClip(null);
            }
        }

        if (previewService.isImage(media)) {
            Image img = new Image(Path.of(media.getFilePath()).toUri().toString());
            view.showImagePreview(img, media.getOriginalFilename());
            return;
        }

        boolean isAudio = previewService.isAudio(media);
        if (!isAudio && !previewService.isVideo(media)) {
            return;
        }

        Path sourcePath = Path.of(media.getFilePath()).toAbsolutePath();
        Path playbackPath = playbackOverridePath != null ? playbackOverridePath.toAbsolutePath() : sourcePath;

        if (allowProxyFallback && playbackOverridePath == null && previewService.requiresPreviewProxy(media)) {
            Path cachedProxy = resolvePreviewProxyPath(media, sourcePath, isAudio);
            if (isProxyUpToDate(sourcePath, cachedProxy)) {
                playbackPath = cachedProxy;
                allowProxyFallback = false;
            } else {
                generateAndPreviewProxy(media, mode, timelineClip, initialSeekSeconds, autoPlay, isAudio, cachedProxy);
                return;
            }
        }

        final boolean canFallbackToProxy = allowProxyFallback;
        final AtomicBoolean fallbackTriggered = new AtomicBoolean(false);
        Runnable triggerProxyFallback = () -> {
            if (!canFallbackToProxy || !fallbackTriggered.compareAndSet(false, true)) {
                return;
            }
            Path cachedProxy = resolvePreviewProxyPath(media, sourcePath, isAudio);
            if (isProxyUpToDate(sourcePath, cachedProxy)) {
                previewInCenter(media, mode, timelineClip, initialSeekSeconds, autoPlay, cachedProxy, false);
            } else {
                generateAndPreviewProxy(media, mode, timelineClip, initialSeekSeconds, autoPlay, isAudio, cachedProxy);
            }
        };

        try {
            Media fxMedia = new Media(playbackPath.toUri().toString());
            MediaPlayer player = new MediaPlayer(fxMedia);
            activePlayer = player;
            player.setVolume(view.getVolumeSlider().getValue());

            fxMedia.setOnError(() -> {
                if (activePlayer != player) return;
                if (canFallbackToProxy) {
                    triggerProxyFallback.run();
                } else {
                    String errMsg = fxMedia.getError() != null ? fxMedia.getError().getMessage() : "Unsupported media";
                    disposePlayer();
                    showMessage(Alert.AlertType.ERROR, "Could not preview media: " + errMsg);
                }
            });

            player.setOnError(() -> {
                if (activePlayer != player) return;
                if (canFallbackToProxy) {
                    triggerProxyFallback.run();
                } else {
                    String errMsg = player.getError() != null ? player.getError().getMessage() : "Playback error";
                    disposePlayer();
                    showMessage(Alert.AlertType.ERROR, "Could not preview media: " + errMsg);
                }
            });

            if (isAudio) {
                view.showAudioPreview(player, media.getOriginalFilename());
            } else {
                view.showVideoPreview(player, media.getOriginalFilename());
            }

            player.setOnReady(() -> {
                if (activePlayer != player) return;
                double total = player.getTotalDuration().toSeconds();
                view.getSeekSlider().setMin(0);
                view.getSeekSlider().setMax(total);
                double startPos = 0.0;
                if (initialSeekSeconds != null && Double.isFinite(initialSeekSeconds)) {
                    startPos = Math.max(0.0, Math.min(initialSeekSeconds, total));
                    if (startPos > 0.0) {
                        player.seek(Duration.seconds(startPos));
                    }
                }
                applyLivePlayerVolume(startPos);
                view.setPlayerProgress(startPos, total);
                syncPlayheadFromPlayer(startPos);
                if (autoPlay) {
                    player.play();
                }
            });

            player.currentTimeProperty().addListener((obs, oldT, newT) -> {
                if (activePlayer == player && player.getTotalDuration() != null) {
                    double cur = newT.toSeconds();
                    double total = player.getTotalDuration().toSeconds();
                    applyLivePlayerVolume(cur);
                    view.setPlayerProgress(cur, total);
                    syncPlayheadFromPlayer(cur);

                    if (activePreviewMode == PreviewMode.TIMELINE_CLIP
                            && activePreviewClip != null
                            && activePreviewClip.getSourceOut() != null
                            && cur >= activePreviewClip.getSourceOut()
                            && player.getStatus() == MediaPlayer.Status.PLAYING) {
                        player.pause();
                    }
                }
            });

            player.statusProperty().addListener((obs, oldS, newS) -> {
                if (activePlayer == player) {
                    view.setPlayerPlaying(newS == MediaPlayer.Status.PLAYING);
                }
            });

            player.setOnEndOfMedia(() -> {
                if (activePlayer != player) return;
                double resetSec = (activePreviewMode == PreviewMode.TIMELINE_CLIP && activePreviewClip != null)
                        ? activePreviewClip.getSourceIn()
                        : 0.0;
                player.seek(Duration.seconds(resetSec));
                player.pause();
                view.setPlayerPlaying(false);
                syncPlayheadFromPlayer(resetSec);
            });
        } catch (Exception ex) {
            if (canFallbackToProxy) {
                triggerProxyFallback.run();
            } else {
                disposePlayer();
                showMessage(Alert.AlertType.ERROR, "Could not preview media: " + ex.getMessage());
            }
        }
    }

    private Path resolvePreviewProxyPath(MediaFile media, Path sourcePath, boolean isAudio) {
        String ext = isAudio ? ".m4a" : ".mp4";
        String filename = media.getMediaId() > 0
                ? "preview_proxy_" + media.getMediaId() + ext
                : "preview_proxy_ext_" + Integer.toHexString(sourcePath.toString().hashCode()) + ext;
        return Path.of(project.getProjectPath(), "ProjectData", "Temp", filename).toAbsolutePath();
    }

    private boolean isProxyUpToDate(Path sourcePath, Path proxyPath) {
        try {
            if (!Files.isRegularFile(proxyPath) || Files.size(proxyPath) <= 0) {
                return false;
            }
            return Files.getLastModifiedTime(proxyPath).compareTo(Files.getLastModifiedTime(sourcePath)) >= 0;
        } catch (IOException e) {
            return false;
        }
    }

    private void generateAndPreviewProxy(
            MediaFile media,
            PreviewMode mode,
            TimelineClip timelineClip,
            Double initialSeekSeconds,
            boolean autoPlay,
            boolean isAudio,
            Path proxyPath) {

        disposePlayer();
        AtomicBoolean cancelFlag = new AtomicBoolean(false);
        String label = "Preparing preview for " + media.getOriginalFilename() + "...";
        view.setPreviewRendering(true, 0.0, label);

        Path sourcePath = Path.of(media.getFilePath()).toAbsolutePath();

        Task<Path> proxyTask = new Task<>() {
            @Override
            protected Path call() throws Exception {
                FFmpegService ffmpeg = settingsService.createFFmpegServiceForUser(project.getUserId());
                FFmpegService.ProgressListener listener = (fraction, detail) -> {
                    if (isCancelled() || cancelFlag.get()) return;
                    updateProgress(fraction, 1.0);
                    updateMessage("Preparing preview... " + detail);
                };
                ffmpeg.createPreviewProxy(sourcePath, proxyPath, isAudio, listener, cancelFlag);
                return proxyPath;
            }
        };

        proxyTask.progressProperty().addListener((obs, o, n) -> {
            if (proxyTask.isRunning()) {
                view.setPreviewRendering(true, Math.max(0.0, n.doubleValue()),
                        proxyTask.getMessage() != null ? proxyTask.getMessage() : label);
            }
        });
        proxyTask.messageProperty().addListener((obs, o, n) -> {
            if (proxyTask.isRunning() && n != null) {
                view.setPreviewRendering(true, Math.max(0.0, proxyTask.getProgress()), n);
            }
        });

        proxyTask.setOnSucceeded(e -> {
            if (cancelFlag.get()) {
                view.setPreviewRendering(false, 0.0, "Preview cancelled.");
                return;
            }
            view.setPreviewRendering(false, 0.0, media.getOriginalFilename());
            previewInCenter(media, mode, timelineClip, initialSeekSeconds, autoPlay, proxyTask.getValue(), false);
        });

        proxyTask.setOnCancelled(e -> view.setPreviewRendering(false, 0.0, "Preview cancelled."));

        proxyTask.setOnFailed(e -> {
            Throwable err = proxyTask.getException();
            if (err instanceof CancellationException || cancelFlag.get()) {
                view.setPreviewRendering(false, 0.0, "Preview cancelled.");
                return;
            }
            view.setPreviewRendering(false, 0.0, "Preview failed.");
            showMessage(
                    Alert.AlertType.ERROR,
                    "Could not prepare preview for " + media.getOriginalFilename() + ":\n"
                            + (err != null ? err.getMessage() : "Unknown error")
            );
        });

        taskManager.submitPreview(proxyTask, cancelFlag);
    }

    private void disposePlayer() {
        view.getPreviewMediaView().setMediaPlayer(null);
        if (activePlayer != null) {
            activePlayer.stop();
            activePlayer.dispose();
            activePlayer = null;
        }
        activePreviewMode = PreviewMode.NONE;
        activePreviewClip = null;
        view.setPlayerPlaying(false);
    }

    private void openDirectory(Path dir) {
        try {
            Files.createDirectories(dir);
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(dir.toFile());
            }
        } catch (IOException e) {
            showMessage(Alert.AlertType.ERROR, "Could not open folder: " + e.getMessage());
        }
    }

    private void applyLivePlayerVolume(double currentSourceSeconds) {
        if (activePlayer == null) return;
        double masterVol = view.getVolumeSlider().getValue();
        double effective = masterVol;

        if (activePreviewMode == PreviewMode.TIMELINE_CLIP && activePreviewClip != null) {
            double clipVol = activePreviewClip.getVolume();
            double relTime = currentSourceSeconds - activePreviewClip.getSourceIn();
            double duration = activePreviewClip.getDuration();
            double fadeGain = 1.0;

            if (activePreviewClip.getFadeIn() > 0.001 && relTime < activePreviewClip.getFadeIn()) {
                fadeGain = Math.min(fadeGain, Math.max(0.0, relTime / activePreviewClip.getFadeIn()));
            }
            if (activePreviewClip.getFadeOut() > 0.001 && relTime > duration - activePreviewClip.getFadeOut()) {
                double remaining = duration - relTime;
                fadeGain = Math.min(fadeGain, Math.max(0.0, remaining / activePreviewClip.getFadeOut()));
            }

            effective = masterVol * clipVol * fadeGain;
        }

        activePlayer.setVolume(Math.max(0.0, Math.min(1.0, effective)));
    }

    private String toHexColor(Color color) {
        if (color == null) return TimelineClip.DEFAULT_TEXT_COLOR;
        int r = (int) Math.round(color.getRed() * 255.0);
        int g = (int) Math.round(color.getGreen() * 255.0);
        int b = (int) Math.round(color.getBlue() * 255.0);
        return String.format("#%02X%02X%02X", r, g, b);
    }

    private void showQuickTipsDialog() {
        Stage dialog = new Stage();
        dialog.initOwner(stage);
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.setTitle("ClipCraft - Quick Tips & Shortcuts");
        dialog.setResizable(false);
        WindowUtil.applyAppIcon(dialog);

        Label title = new Label("ClipCraft Studio — Quick Tips & Shortcuts");
        title.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-text-fill: #FFFFFF;");

        Label subtitle = new Label("Everything you can click, drag, resize, and control with your keyboard:");
        subtitle.setStyle("-fx-font-size: 12px; -fx-text-fill: #9AA0AA;");

        VBox sections = new VBox(
                10,
                buildTipCard("Text Positioning & Live Resizing",
                        "• Select or add a Text overlay to see it live on the Preview.\n" +
                        "• Drag the text body anywhere over the video/image to reposition it.\n" +
                        "• Drag the white bottom-right dot (or scroll the mouse wheel over the text) to resize it live.\n" +
                        "• Overlapping texts automatically stack into visible sub-rows on the Overlay track."),
                buildTipCard("Timeline Drag, Trim & Snap",
                        "• Drag media cards from Media Library straight onto Video or Audio tracks.\n" +
                        "• Drag the center of a clip to move it; drag its left or right edge to trim.\n" +
                        "• Snap: ON magnetically aligns clip edges to nearby clips & the playhead (gold guide line).\n" +
                        "• Snap: OFF lets you place clips freely at any exact millisecond."),
                buildTipCard("Transitions & Audio",
                        "• Select a Video or Image clip → pick Transition (Crossfade, Wipe, Slide, Fade Black) + duration → click Apply.\n" +
                        "• Place two clips back-to-back (Snap ON) for smooth FFmpeg xfade transitions.\n" +
                        "• Use the Audio bar for 0–200% volume, Mute, and Fade In / Fade Out."),
                buildTipCard("Keyboard Shortcuts",
                        "• Space — Play / Pause preview          • Ctrl+Z / Ctrl+Y — Undo / Redo\n" +
                        "• S or Ctrl+B — Split clip at playhead   • Delete / Backspace — Delete selected clip\n" +
                        "• Left / Right — Step playhead ±0.1s (hold Shift for ±1.0s)   • Home — Jump to 00:00.00")
        );

        Button closeBtn = new Button("Got It");
        closeBtn.setStyle(
                "-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; " +
                        "-fx-font-weight: bold; -fx-padding: 7 20; -fx-background-radius: 8; -fx-cursor: hand;"
        );
        closeBtn.setOnAction(e -> dialog.close());
        HBox footer = new HBox(closeBtn);
        footer.setAlignment(Pos.CENTER_RIGHT);

        VBox content = new VBox(12, title, subtitle, sections, footer);
        content.setPadding(new Insets(20, 22, 18, 22));
        content.setStyle("-fx-background-color: #0D0F13; -fx-border-color: #2A2F3A; -fx-border-width: 1;");

        Scene scene = new Scene(content, 580, 510);
        dialog.setScene(scene);
        dialog.showAndWait();
    }

    private VBox buildTipCard(String heading, String body) {
        Label h = new Label(heading);
        h.setStyle("-fx-text-fill: #FFFFFF; -fx-font-size: 13px; -fx-font-weight: bold;");
        Label b = new Label(body);
        b.setStyle("-fx-text-fill: #C5CBD6; -fx-font-size: 11.5px; -fx-line-spacing: 2;");
        b.setWrapText(true);
        VBox card = new VBox(5, h, b);
        card.setPadding(new Insets(10, 12, 10, 12));
        card.setStyle(
                "-fx-background-color: #151820; -fx-border-color: #262C38; " +
                        "-fx-border-radius: 8; -fx-background-radius: 8;"
        );
        return card;
    }

    private void showMessage(Alert.AlertType type, String msg) {
        Alert alert = new Alert(type);
        alert.setTitle("ClipCraft");
        alert.setHeaderText(null);
        alert.setContentText(msg);
        alert.showAndWait();
    }
}
