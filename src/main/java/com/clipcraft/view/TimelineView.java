
package com.clipcraft.view;

import com.clipcraft.model.MediaFile;
import com.clipcraft.model.TimelineClip;
import com.clipcraft.model.Track;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.Cursor;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public class TimelineView {

    public static final String MEDIA_DRAG_PREFIX = "CLIPCRAFT_MEDIA:";
    private static final double EDGE_HANDLE_WIDTH = 9.0;

    @FunctionalInterface
    public interface ClipTrimHandler {
        void onTrim(TimelineClip clip, double newStartTime, double newSourceIn, double newSourceOut);
    }

    @FunctionalInterface
    public interface MediaDropHandler {
        void onDrop(int mediaId, Track targetTrack, double dropStartSeconds);
    }

    private enum DragMode {
        MOVE, TRIM_LEFT, TRIM_RIGHT
    }

    private final VBox root = new VBox(12);

    private final ComboBox<Track> trackSelector = new ComboBox<>();
    private final ComboBox<MediaFile> mediaSelector = new ComboBox<>();

    private final TextField startTimeField = new TextField("0");
    private final TextField trimInField = new TextField("0");
    private final TextField trimOutField = new TextField();
    private final TextField textContentField = new TextField();
    private final TextField textDurationField = new TextField("5.0");

    private final TableView<TimelineClip> clipTable =
            new TableView<>();

    private final Button addButton = new Button("Add to Timeline");
    private final Button addTextButton = new Button("Add Text Overlay");
    private final Button updateTextButton = new Button("Update Selected Text");
    private final Button removeButton = new Button("Remove Clip");
    private final Button moveButton = new Button("Move Clip");
    private final Button trimButton = new Button("Trim Clip");
    private final Button splitButton = new Button("Split Clip");
    private final Button exportButton = new Button("Export Timeline");
    private final Button refreshButton = new Button("Refresh");
    private final Button backButton = new Button("Back to Project");

    private final Label statusLabel = new Label("Timeline ready.");

    private final Label heading = new Label("ClipCraft Timeline");
    private final Label trackMediaLabel = new Label("Track and media");
    private final Label textOverlayLabel = new Label("Text overlay (Overlay track)");
    private final Label clipsLabel = new Label("Timeline clips");
    private final Label editLabel = new Label("Clip editing");

    private HBox selectionRow;
    private HBox textRow;
    private HBox trimRow;
    private HBox actionRow;

    // Embedded visual multi-track timeline widgets
    private boolean embeddedMode = false;
    private double pixelsPerSecond = 32.0;
    private double playheadSeconds = 0.0;
    private double currentTotalSeconds = 25.0;
    private final VBox trackHeadersBox = new VBox(2);
    private final VBox lanesBox = new VBox(2);
    private final Pane playheadOverlay = new Pane();
    private final Line playheadLine = new Line();
    private final Polygon playheadHandle = new Polygon(
            -6.0, 0.0,
            6.0, 0.0,
            6.0, 7.0,
            0.0, 14.0,
            -6.0, 7.0
    );
    private final Label playheadBadgeLabel = new Label("00:00.00");
    private final Line dropGuideLine = new Line();
    private final Line snapGuideLine = new Line();
    private final ToggleButton snapToggleButton = new ToggleButton("Snap: ON");
    private Map<Integer, List<TimelineClip>> currentClipsByTrack = Map.of();
    private final Label selectedClipInfoLabel = new Label("Click any clip block to select, drag to move, or drag edges to trim.");
    private final Button zoomOutButton = new Button("-");
    private final Button zoomInButton = new Button("+");

    // Per-clip audio controls (for VIDEO and AUDIO clips)
    private final Slider clipVolumeSlider = new Slider(0, 200, 100);
    private final Label clipVolumeValueLabel = new Label("100%");
    private final TextField fadeInField = new TextField("0.0");
    private final TextField fadeOutField = new TextField("0.0");
    private final Button applyAudioButton = new Button("Apply Audio");
    private final Button muteClipButton = new Button("Mute");

    // Per-clip transition controls (for VIDEO and IMAGE clips)
    private final ComboBox<String> transitionTypeBox = new ComboBox<>(
            FXCollections.observableArrayList(
                    "None", "Crossfade", "Fade Black", "Wipe Left", "Wipe Right",
                    "Slide Left", "Slide Right", "Dissolve"
            )
    );
    private final TextField transitionDurationField = new TextField("0.5");
    private final Button applyTransitionButton = new Button("Apply");

    // Track management controls
    private final Button addVideoTrackButton = new Button("+ Video");
    private final Button addAudioTrackButton = new Button("+ Audio");
    private final Button deleteTrackButton = new Button("- Track");

    private Consumer<TimelineClip> onVisualClipSelect;
    private BiConsumer<TimelineClip, Double> onVisualClipMove;
    private ClipTrimHandler onVisualClipTrim;
    private MediaDropHandler onMediaDrop;
    private Consumer<Track> onTrackSelect;
    private Consumer<Track> onTrackToggleVisible;
    private Consumer<Track> onTrackToggleMute;
    private BiConsumer<Double, Boolean> onPlayheadScrub;
    private Consumer<Boolean> onSnapToggle;

    public TimelineView() {

        root.setPadding(new Insets(20));

        heading.setStyle(
                "-fx-font-size: 26px; -fx-font-weight: bold;"
        );

        trackSelector.setPromptText("Select track");
        mediaSelector.setPromptText("Select media");

        startTimeField.setPromptText("Start time (seconds)");
        trimInField.setPromptText("Source in (seconds)");
        trimOutField.setPromptText("Source out (seconds)");
        textContentField.setPromptText("Overlay text content");
        textContentField.setPrefWidth(260);
        textDurationField.setPromptText("Duration (seconds)");
        textDurationField.setPrefWidth(90);

        trackSelector.setPrefWidth(180);
        mediaSelector.setPrefWidth(260);

        clipTable.setColumnResizePolicy(
                TableView.CONSTRAINED_RESIZE_POLICY
        );

        TableColumn<TimelineClip, String> nameColumn =
                new TableColumn<>("Clip");

        nameColumn.setCellValueFactory(
                new PropertyValueFactory<>("clipName")
        );

        TableColumn<TimelineClip, String> typeColumn =
                new TableColumn<>("Type");

        typeColumn.setCellValueFactory(
                new PropertyValueFactory<>("clipType")
        );

        TableColumn<TimelineClip, Number> startColumn =
                new TableColumn<>("Start");

        startColumn.setCellValueFactory(
                new PropertyValueFactory<>("startTime")
        );

        TableColumn<TimelineClip, Number> durationColumn =
                new TableColumn<>("Duration");

        durationColumn.setCellValueFactory(
                new PropertyValueFactory<>("duration")
        );

        TableColumn<TimelineClip, String> textColumn =
                new TableColumn<>("Text Content");

        textColumn.setCellValueFactory(
                new PropertyValueFactory<>("textContent")
        );

        clipTable.getColumns().addAll(
                nameColumn,
                typeColumn,
                startColumn,
                durationColumn,
                textColumn
        );

        selectionRow = new HBox(
                10,
                trackSelector,
                mediaSelector,
                startTimeField,
                addButton
        );

        textRow = new HBox(
                10,
                textContentField,
                textDurationField,
                addTextButton,
                updateTextButton
        );

        trimRow = new HBox(
                10,
                trimInField,
                trimOutField,
                trimButton,
                splitButton
        );

        actionRow = new HBox(
                10,
                moveButton,
                removeButton,
                exportButton,
                refreshButton,
                backButton
        );

        root.getChildren().addAll(
                heading,
                trackMediaLabel,
                selectionRow,
                textOverlayLabel,
                textRow,
                clipsLabel,
                clipTable,
                editLabel,
                trimRow,
                actionRow,
                statusLabel
        );

        VBox.setVgrow(clipTable, javafx.scene.layout.Priority.ALWAYS);
    }

    public VBox getRoot() {
        return root;
    }

    public ComboBox<Track> getTrackSelector() {
        return trackSelector;
    }

    public ComboBox<MediaFile> getMediaSelector() {
        return mediaSelector;
    }

    public TableView<TimelineClip> getClipTable() {
        return clipTable;
    }

    public Button getAddButton() {
        return addButton;
    }

    public Button getRemoveButton() {
        return removeButton;
    }

    public Button getMoveButton() {
        return moveButton;
    }

    public Button getTrimButton() {
        return trimButton;
    }

    public Button getSplitButton() {
        return splitButton;
    }

    public Button getExportButton() {
        return exportButton;
    }

    public Button getRefreshButton() {
        return refreshButton;
    }

    public Button getBackButton() {
        return backButton;
    }

    public TextField getStartTimeField() {
        return startTimeField;
    }

    public TextField getTrimInField() {
        return trimInField;
    }

    public TextField getTrimOutField() {
        return trimOutField;
    }

    public TextField getTextContentField() {
        return textContentField;
    }

    public TextField getTextDurationField() {
        return textDurationField;
    }

    public Button getAddTextButton() {
        return addTextButton;
    }

    public Button getUpdateTextButton() {
        return updateTextButton;
    }

    public void setTracks(ObservableList<Track> tracks) {
        trackSelector.setItems(tracks);
    }

    public void setMedia(ObservableList<MediaFile> media) {
        mediaSelector.setItems(media);
    }

    public void setClips(ObservableList<TimelineClip> clips) {
        clipTable.setItems(clips);
    }

    public void setStatus(String message) {
        statusLabel.setText(message);
    }

    public boolean isEmbeddedMode() {
        return embeddedMode;
    }

    public void setVisualCallbacks(
            Consumer<TimelineClip> onVisualClipSelect,
            BiConsumer<TimelineClip, Double> onVisualClipMove,
            Consumer<Track> onTrackSelect) {
        this.onVisualClipSelect = onVisualClipSelect;
        this.onVisualClipMove = onVisualClipMove;
        this.onTrackSelect = onTrackSelect;
    }

    public void setOnPlayheadScrub(BiConsumer<Double, Boolean> onPlayheadScrub) {
        this.onPlayheadScrub = onPlayheadScrub;
    }

    public void setOnSnapToggle(Consumer<Boolean> onSnapToggle) {
        this.onSnapToggle = onSnapToggle;
    }

    public void setTrackToggleCallbacks(Consumer<Track> onToggleVisible, Consumer<Track> onToggleMute) {
        this.onTrackToggleVisible = onToggleVisible;
        this.onTrackToggleMute = onToggleMute;
    }

    public void setVisualTrimAndDropCallbacks(ClipTrimHandler onTrim, MediaDropHandler onDrop) {
        this.onVisualClipTrim = onTrim;
        this.onMediaDrop = onDrop;
    }

    public Button getAddVideoTrackButton() {
        return addVideoTrackButton;
    }

    public Button getAddAudioTrackButton() {
        return addAudioTrackButton;
    }

    public Button getDeleteTrackButton() {
        return deleteTrackButton;
    }

    public double getPlayheadSeconds() {
        return playheadSeconds;
    }

    public void setPlayheadSeconds(double seconds) {
        if (!Double.isFinite(seconds) || seconds < 0) {
            seconds = 0.0;
        }
        this.playheadSeconds = seconds;
        updatePlayheadVisual();
    }

    private void updatePlayheadVisual() {
        double x = playheadSeconds * pixelsPerSecond;
        playheadLine.setStartX(x);
        playheadLine.setEndX(x);
        playheadHandle.setLayoutX(x);
        playheadHandle.setLayoutY(0);
        playheadBadgeLabel.setText(formatPlayhead(playheadSeconds));
    }

    private void handleRulerScrub(double mouseX, boolean isFinalRelease) {
        double clampedX = Math.max(0.0, Math.min(mouseX, currentTotalSeconds * pixelsPerSecond));
        double seconds = Math.round((clampedX / pixelsPerSecond) * 100.0) / 100.0;
        setPlayheadSeconds(seconds);
        startTimeField.setText(String.format(Locale.US, "%.2f", seconds));
        if (onPlayheadScrub != null) {
            onPlayheadScrub.accept(seconds, isFinalRelease);
        }
    }

    private String formatPlayhead(double seconds) {
        if (!Double.isFinite(seconds) || seconds < 0) seconds = 0.0;
        int totalCentis = (int) Math.round(seconds * 100.0);
        int minutes = totalCentis / 6000;
        int secs = (totalCentis / 100) % 60;
        int centis = totalCentis % 100;
        return String.format(Locale.US, "%02d:%02d.%02d", minutes, secs, centis);
    }

    public Button getZoomInButton() {
        return zoomInButton;
    }

    public Button getZoomOutButton() {
        return zoomOutButton;
    }

    public Slider getClipVolumeSlider() {
        return clipVolumeSlider;
    }

    public TextField getFadeInField() {
        return fadeInField;
    }

    public TextField getFadeOutField() {
        return fadeOutField;
    }

    public Button getApplyAudioButton() {
        return applyAudioButton;
    }

    public Button getMuteClipButton() {
        return muteClipButton;
    }

    public ComboBox<String> getTransitionTypeBox() {
        return transitionTypeBox;
    }

    public TextField getTransitionDurationField() {
        return transitionDurationField;
    }

    public Button getApplyTransitionButton() {
        return applyTransitionButton;
    }

    public boolean isSnapEnabled() {
        return snapToggleButton.isSelected();
    }

    public String getSelectedTransitionCode() {
        String label = transitionTypeBox.getValue();
        if (label == null) return "NONE";
        return switch (label) {
            case "Crossfade" -> "FADE";
            case "Fade Black" -> "FADEBLACK";
            case "Wipe Left" -> "WIPELEFT";
            case "Wipe Right" -> "WIPERIGHT";
            case "Slide Left" -> "SLIDELEFT";
            case "Slide Right" -> "SLIDERIGHT";
            case "Dissolve" -> "DISSOLVE";
            default -> "NONE";
        };
    }

    public void setSelectedTransitionCode(String code) {
        transitionTypeBox.setValue(TimelineClip.transitionDisplayName(code));
    }

    public void zoomIn() {
        pixelsPerSecond = Math.min(120.0, pixelsPerSecond * 1.25);
    }

    public void zoomOut() {
        pixelsPerSecond = Math.max(12.0, pixelsPerSecond / 1.25);
    }

    public void setSelectedClipInfo(TimelineClip clip) {
        if (clip == null) {
            selectedClipInfoLabel.setText("Click any clip block to select, drag to move, drag edges to trim, or press S to split / Del to remove.");
            setAudioControlsEnabled(false);
            setTransitionControlsEnabled(false);
            return;
        }
        double end = clip.getStartTime() + clip.getDuration();
        boolean supportsAudio = "VIDEO".equalsIgnoreCase(clip.getClipType())
                || "AUDIO".equalsIgnoreCase(clip.getClipType());
        boolean supportsTransition = "VIDEO".equalsIgnoreCase(clip.getClipType())
                || "IMAGE".equalsIgnoreCase(clip.getClipType());
        setAudioControlsEnabled(supportsAudio);
        setTransitionControlsEnabled(supportsTransition);

        if (supportsTransition) {
            setSelectedTransitionCode(clip.getTransitionType());
            double td = clip.hasTransition() ? clip.getTransitionDuration() : 0.5;
            transitionDurationField.setText(String.format(Locale.US, "%.2f", td));
        }

        String transSummary = (supportsTransition && clip.hasTransition())
                ? String.format(Locale.US, "  |  ✦ %s (%.2fs)",
                        TimelineClip.transitionDisplayName(clip.getTransitionType()),
                        clip.getTransitionDuration())
                : "";

        if (supportsAudio) {
            int volPct = (int) Math.round(clip.getVolume() * 100.0);
            clipVolumeSlider.setValue(Math.max(0, Math.min(200, volPct)));
            clipVolumeValueLabel.setText(volPct + "%");
            fadeInField.setText(String.format(Locale.US, "%.2f", clip.getFadeIn()));
            fadeOutField.setText(String.format(Locale.US, "%.2f", clip.getFadeOut()));
            muteClipButton.setText(volPct == 0 ? "Unmute" : "Mute");

            selectedClipInfoLabel.setText(String.format(
                    Locale.US,
                    "Selected: %s  |  %.2fs → %.2fs (%.2fs)  |  Vol: %d%%  Fade: %.1fs / %.1fs%s",
                    clip.getClipName(),
                    clip.getStartTime(),
                    end,
                    clip.getDuration(),
                    volPct,
                    clip.getFadeIn(),
                    clip.getFadeOut(),
                    transSummary
            ));
        } else if ("TEXT".equalsIgnoreCase(clip.getClipType())) {
            selectedClipInfoLabel.setText(String.format(
                    Locale.US,
                    "Selected: %s  |  %.2fs → %.2fs (%.2fs)  |  %dpx %s (%s)",
                    clip.getClipName(),
                    clip.getStartTime(),
                    end,
                    clip.getDuration(),
                    clip.getFontSize(),
                    clip.getTextColor(),
                    clip.getTextPosition()
            ));
        } else {
            selectedClipInfoLabel.setText(String.format(
                    Locale.US,
                    "Selected: %s  |  Start: %.2fs → End: %.2fs (Duration: %.2fs)%s",
                    clip.getClipName(),
                    clip.getStartTime(),
                    end,
                    clip.getDuration(),
                    transSummary
            ));
        }
    }

    private void setAudioControlsEnabled(boolean enabled) {
        clipVolumeSlider.setDisable(!enabled);
        fadeInField.setDisable(!enabled);
        fadeOutField.setDisable(!enabled);
        applyAudioButton.setDisable(!enabled);
        muteClipButton.setDisable(!enabled);
    }

    private void setTransitionControlsEnabled(boolean enabled) {
        transitionTypeBox.setDisable(!enabled);
        transitionDurationField.setDisable(!enabled);
        applyTransitionButton.setDisable(!enabled);
    }

    public void setEmbeddedMode(boolean embedded) {
        this.embeddedMode = embedded;
        if (!embedded) {
            return;
        }

        root.setPadding(new Insets(8, 12, 8, 12));
        root.setSpacing(6);
        root.setMinHeight(0);
        root.setStyle("-fx-background-color: #0D0F13;");
        statusLabel.setStyle("-fx-text-fill: #8E95A2; -fx-font-size: 11px;");
        selectedClipInfoLabel.setStyle("-fx-text-fill: #E5E7EB; -fx-font-weight: bold; -fx-font-size: 12px;");

        Label trackLbl = createDarkLabel("Target Track:");
        trackLbl.setStyle("-fx-text-fill: #CBD5E0; -fx-font-weight: bold;");
        Label startLbl = createDarkLabel("Start (s):");
        Label inLbl = createDarkLabel("Clip In (s):");
        Label outLbl = createDarkLabel("Clip Out (s):");
        Label zoomLbl = createDarkLabel("Zoom:");

        trackSelector.setTooltip(new Tooltip("Choose which track new media clips will be added to."));
        startTimeField.setTooltip(new Tooltip("Start time in seconds (also used as the split point when clicking Split)."));
        trimInField.setTooltip(new Tooltip("Start point inside the source file (e.g. 0 to start from the beginning)."));
        trimOutField.setTooltip(new Tooltip("End point inside the source file (for Images, increase to show longer)."));
        moveButton.setTooltip(new Tooltip("Move the selected clip to the Start (s) time."));
        trimButton.setTooltip(new Tooltip("Update how much of the selected clip plays using Clip In and Clip Out."));
        splitButton.setTooltip(new Tooltip("Cut the selected clip into two parts at the Start (s) timestamp."));
        removeButton.setTooltip(new Tooltip("Remove the selected clip from the timeline (original file stays safe)."));
        zoomOutButton.setTooltip(new Tooltip("Zoom out timeline"));
        zoomInButton.setTooltip(new Tooltip("Zoom in timeline"));
        refreshButton.setTooltip(new Tooltip("Reload tracks and clips from database"));

        trackSelector.setPrefWidth(138);
        trackSelector.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(Track item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.getTrackName());
            }
        });
        trackSelector.setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(Track item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? "Select track" : item.getTrackName());
                setStyle("-fx-text-fill: #F3F4F6; -fx-background-color: transparent; -fx-padding: 0 4 0 4;");
            }
        });
        startTimeField.setPrefWidth(58);
        trimInField.setPrefWidth(54);
        trimOutField.setPrefWidth(54);
        zoomOutButton.setPrefWidth(28);
        zoomInButton.setPrefWidth(28);

        moveButton.setText("Move");
        trimButton.setText("Trim");
        splitButton.setText("Split");
        removeButton.setText("Delete");

        for (Button b : List.of(moveButton, trimButton, splitButton, refreshButton, zoomOutButton, zoomInButton)) {
            b.setStyle("-fx-background-color: #181B22; -fx-text-fill: #E5E7EB; -fx-border-color: #303642; -fx-border-radius: 7; -fx-background-radius: 7; -fx-cursor: hand;");
        }
        removeButton.setStyle("-fx-background-color: #2A1417; -fx-text-fill: #FCA5A5; -fx-border-color: #5C262E; -fx-border-radius: 7; -fx-background-radius: 7; -fx-cursor: hand;");

        // Sleek Stealth Silver timecode pill (matches Preview transport timer)
        Circle playheadDot = new Circle(3.5, Color.WHITE);
        Label playheadTag = new Label("TC");
        playheadTag.setStyle("-fx-text-fill: #8E95A2; -fx-font-size: 9.5px; -fx-font-weight: bold;");
        playheadBadgeLabel.setStyle(
                "-fx-text-fill: #FFFFFF; -fx-font-family: 'Consolas', monospace; " +
                        "-fx-font-weight: bold; -fx-font-size: 12px;"
        );
        playheadBadgeLabel.setMinWidth(62);
        HBox playheadPill = new HBox(6, playheadDot, playheadTag, playheadBadgeLabel);
        playheadPill.setAlignment(Pos.CENTER_LEFT);
        playheadPill.setPadding(new Insets(4, 10, 4, 9));
        playheadPill.setStyle(
                "-fx-background-color: #14171D; -fx-border-color: #3F4654; -fx-border-width: 1.1; " +
                        "-fx-border-radius: 8; -fx-background-radius: 8;"
        );
        Tooltip.install(playheadPill, new Tooltip("Current timeline playhead timecode. Click or drag on the ruler to scrub."));

        snapToggleButton.setSelected(true);
        snapToggleButton.setTooltip(new Tooltip("Magnetic snapping: snap clip edges and drops to neighboring clips & playhead."));
        updateSnapButtonStyle();
        snapToggleButton.selectedProperty().addListener((obs, o, n) -> {
            updateSnapButtonStyle();
            if (onSnapToggle != null) {
                onSnapToggle.accept(Boolean.TRUE.equals(n));
            }
        });

        HBox compactToolbar = new HBox(
                7,
                playheadPill,
                new Separator(javafx.geometry.Orientation.VERTICAL),
                trackLbl, trackSelector,
                startLbl, startTimeField,
                moveButton,
                new Separator(javafx.geometry.Orientation.VERTICAL),
                inLbl, trimInField,
                outLbl, trimOutField,
                trimButton,
                splitButton,
                new Separator(javafx.geometry.Orientation.VERTICAL),
                removeButton,
                snapToggleButton,
                zoomLbl, zoomOutButton, zoomInButton,
                refreshButton
        );
        compactToolbar.setAlignment(Pos.CENTER_LEFT);

        // Compact per-clip audio + transition bar
        Label audioHeading = createDarkLabel("Audio:");
        audioHeading.setStyle("-fx-text-fill: #CBD5E0; -fx-font-weight: bold; -fx-font-size: 11px;");
        clipVolumeSlider.setPrefWidth(96);
        clipVolumeSlider.setTooltip(new Tooltip("Per-clip audio volume (0% = muted, 100% = normal, 200% = boosted)."));
        clipVolumeValueLabel.setStyle("-fx-text-fill: #E2E8F0; -fx-font-size: 11px; -fx-min-width: 34;");
        clipVolumeSlider.valueProperty().addListener((obs, o, n) -> {
            int pct = (int) Math.round(n.doubleValue());
            clipVolumeValueLabel.setText(pct + "%");
            muteClipButton.setText(pct == 0 ? "Unmute" : "Mute");
        });
        fadeInField.setPrefWidth(42);
        fadeOutField.setPrefWidth(42);
        fadeInField.setTooltip(new Tooltip("Audio fade-in duration in seconds."));
        fadeOutField.setTooltip(new Tooltip("Audio fade-out duration in seconds."));
        muteClipButton.setStyle("-fx-background-color: #181B22; -fx-text-fill: #E5E7EB; -fx-border-color: #303642; -fx-border-radius: 7; -fx-background-radius: 7; -fx-font-size: 11px; -fx-cursor: hand;");
        applyAudioButton.setStyle("-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; -fx-background-radius: 7; -fx-font-size: 11px; -fx-font-weight: bold; -fx-cursor: hand;");
        applyAudioButton.setTooltip(new Tooltip("Save volume and fade settings for the selected video/audio clip."));
        setAudioControlsEnabled(false);

        Label transHeading = createDarkLabel("Transition:");
        transHeading.setStyle("-fx-text-fill: #CBD5E0; -fx-font-weight: bold; -fx-font-size: 11px;");
        transitionTypeBox.setValue("None");
        transitionTypeBox.setPrefWidth(104);
        transitionTypeBox.setTooltip(new Tooltip("Transition effect at the start of this Video/Image clip (chains via FFmpeg xfade when touching previous clip)."));
        transitionDurationField.setPrefWidth(42);
        transitionDurationField.setTooltip(new Tooltip("Transition duration in seconds (0.15s – 3.0s)."));
        applyTransitionButton.setStyle("-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; -fx-background-radius: 7; -fx-font-size: 11px; -fx-font-weight: bold; -fx-cursor: hand;");
        applyTransitionButton.setTooltip(new Tooltip("Apply transition to selected Video/Image clip."));
        setTransitionControlsEnabled(false);

        for (Button b : List.of(addVideoTrackButton, addAudioTrackButton)) {
            b.setStyle("-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; -fx-background-radius: 7; -fx-font-size: 11px; -fx-font-weight: bold; -fx-cursor: hand;");
        }
        deleteTrackButton.setStyle("-fx-background-color: #2A1417; -fx-text-fill: #FCA5A5; -fx-border-color: #5C262E; -fx-border-radius: 7; -fx-background-radius: 7; -fx-font-size: 11px; -fx-cursor: hand;");
        addVideoTrackButton.setTooltip(new Tooltip("Add a new Video track (e.g. Video 3, Video 4, Video 5)."));
        addAudioTrackButton.setTooltip(new Tooltip("Add a new Audio track."));
        deleteTrackButton.setTooltip(new Tooltip("Delete the currently selected empty Video or Audio track."));

        Region audioToolbarSpacer = new Region();
        HBox.setHgrow(audioToolbarSpacer, Priority.ALWAYS);

        HBox audioToolbar = new HBox(
                6,
                audioHeading,
                clipVolumeSlider, clipVolumeValueLabel,
                muteClipButton,
                createDarkLabel("In:"), fadeInField,
                createDarkLabel("Out:"), fadeOutField,
                applyAudioButton,
                new Separator(javafx.geometry.Orientation.VERTICAL),
                transHeading,
                transitionTypeBox,
                createDarkLabel("Dur:"), transitionDurationField,
                applyTransitionButton,
                audioToolbarSpacer,
                createDarkLabel("Tracks:"),
                addVideoTrackButton,
                addAudioTrackButton,
                deleteTrackButton
        );
        audioToolbar.setAlignment(Pos.CENTER_LEFT);

        trackHeadersBox.setPrefWidth(152);
        trackHeadersBox.setMinWidth(152);
        trackHeadersBox.setMaxWidth(152);
        trackHeadersBox.setStyle("-fx-background-color: #14161F;");

        playheadLine.setStroke(Color.web("#FFFFFF"));
        playheadLine.setStrokeWidth(1.8);
        playheadLine.setStartY(12);
        playheadLine.endYProperty().bind(lanesBox.heightProperty());
        playheadHandle.setFill(Color.web("#FFFFFF"));

        dropGuideLine.setStroke(Color.web("#90CDF4"));
        dropGuideLine.setStrokeWidth(2.0);
        dropGuideLine.getStrokeDashArray().setAll(5.0, 4.0);
        dropGuideLine.setStartY(24);
        dropGuideLine.endYProperty().bind(lanesBox.heightProperty());
        dropGuideLine.setVisible(false);

        snapGuideLine.setStroke(Color.web("#F6E05E"));
        snapGuideLine.setStrokeWidth(1.6);
        snapGuideLine.setStartY(24);
        snapGuideLine.endYProperty().bind(lanesBox.heightProperty());
        snapGuideLine.setVisible(false);

        playheadOverlay.getChildren().setAll(dropGuideLine, snapGuideLine, playheadLine, playheadHandle);
        playheadOverlay.setMouseTransparent(true);
        playheadOverlay.setPickOnBounds(false);

        StackPane lanesLayer = new StackPane(lanesBox, playheadOverlay);
        StackPane.setAlignment(lanesBox, Pos.TOP_LEFT);
        StackPane.setAlignment(playheadOverlay, Pos.TOP_LEFT);

        ScrollPane lanesHorizontalScroll = new ScrollPane(lanesLayer);
        lanesHorizontalScroll.setFitToHeight(true);
        lanesHorizontalScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        lanesHorizontalScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        lanesHorizontalScroll.setStyle("-fx-background: #11131B; -fx-background-color: #11131B; -fx-border-color: transparent;");
        HBox.setHgrow(lanesHorizontalScroll, Priority.ALWAYS);

        updatePlayheadVisual();

        HBox timelineBody = new HBox(trackHeadersBox, lanesHorizontalScroll);
        timelineBody.setStyle("-fx-background-color: #11131B; -fx-border-color: #2D3748; -fx-border-radius: 4;");

        ScrollPane verticalScroll = new ScrollPane(timelineBody);
        verticalScroll.setFitToWidth(true);
        verticalScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        verticalScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        verticalScroll.setStyle("-fx-background: #11131B; -fx-background-color: #11131B; -fx-border-color: #2D3748;");

        HBox bottomBar = new HBox(12, selectedClipInfoLabel, new Region(), statusLabel);
        HBox.setHgrow(bottomBar.getChildren().get(1), Priority.ALWAYS);
        bottomBar.setAlignment(Pos.CENTER_LEFT);

        root.getChildren().setAll(
                compactToolbar,
                audioToolbar,
                verticalScroll,
                bottomBar
        );
        VBox.setVgrow(verticalScroll, Priority.ALWAYS);
    }

    public void renderVisualTimeline(
            List<Track> tracks,
            Map<Integer, List<TimelineClip>> clipsByTrack,
            TimelineClip selectedClip,
            Track activeTrack) {
        renderVisualTimeline(tracks, clipsByTrack, selectedClip, activeTrack, Map.of());
    }

    public void renderVisualTimeline(
            List<Track> tracks,
            Map<Integer, List<TimelineClip>> clipsByTrack,
            TimelineClip selectedClip,
            Track activeTrack,
            Map<Integer, Double> mediaDurationsById) {

        this.currentClipsByTrack = clipsByTrack != null ? clipsByTrack : Map.of();
        snapGuideLine.setVisible(false);
        trackHeadersBox.getChildren().clear();
        lanesBox.getChildren().clear();

        double maxEndSeconds = 20.0;
        for (List<TimelineClip> list : clipsByTrack.values()) {
            for (TimelineClip clip : list) {
                maxEndSeconds = Math.max(maxEndSeconds, clip.getStartTime() + clip.getDuration());
            }
        }
        double totalSeconds = Math.ceil(Math.max(maxEndSeconds, playheadSeconds) + 5.0);
        this.currentTotalSeconds = totalSeconds;
        double laneWidth = Math.max(700.0, totalSeconds * pixelsPerSecond);

        // 1. Time ruler row
        Label tracksCorner = new Label("Tracks (👁 / 🔊)");
        tracksCorner.setPrefSize(152, 24);
        tracksCorner.setMinSize(152, 24);
        tracksCorner.setMaxSize(152, 24);
        tracksCorner.setAlignment(Pos.CENTER);
        tracksCorner.setStyle("-fx-background-color: #1E2230; -fx-text-fill: #A0AEC0; -fx-font-size: 11px; -fx-font-weight: bold;");
        trackHeadersBox.getChildren().add(tracksCorner);

        Pane rulerPane = new Pane();
        rulerPane.setPrefSize(laneWidth, 24);
        rulerPane.setMinSize(laneWidth, 24);
        rulerPane.setCursor(Cursor.H_RESIZE);
        rulerPane.setStyle("-fx-background-color: #1E2230; -fx-border-color: #2D3748; -fx-border-width: 0 0 1 0;");
        Tooltip.install(rulerPane, new Tooltip("Click or drag on the ruler to scrub the playhead (syncs preview & Split point)."));
        rulerPane.setOnMousePressed(e -> handleRulerScrub(e.getX(), false));
        rulerPane.setOnMouseDragged(e -> handleRulerScrub(e.getX(), false));
        rulerPane.setOnMouseReleased(e -> handleRulerScrub(e.getX(), true));

        int stepSec = pixelsPerSecond < 22 ? 5 : (pixelsPerSecond < 45 ? 2 : 1);
        for (int s = 0; s <= (int) totalSeconds; s++) {
            double x = s * pixelsPerSecond;
            boolean major = (s % stepSec == 0);
            Line tick = new Line(x, major ? 10 : 17, x, 24);
            tick.setStroke(major ? Color.web("#A0AEC0") : Color.web("#4A5568"));
            rulerPane.getChildren().add(tick);
            if (major) {
                Label lbl = new Label(s + "s");
                lbl.setLayoutX(x + 3);
                lbl.setLayoutY(2);
                lbl.setStyle("-fx-text-fill: #CBD5E0; -fx-font-size: 10px;");
                rulerPane.getChildren().add(lbl);
            }
        }
        lanesBox.getChildren().add(rulerPane);

        // Order tracks visually: OVERLAY on top, VIDEO reversed (Video 2 above Video 1), then AUDIO
        List<Track> visualOrder = tracks.stream()
                .sorted(Comparator.comparingInt(this::visualTrackPriority)
                        .thenComparingInt(Track::getTrackOrder))
                .toList();

        Map<Integer, String> trackNamesById = new java.util.HashMap<>();
        for (Track t : tracks) {
            trackNamesById.put(t.getTrackId(), t.getTrackName());
        }

        for (Track track : visualOrder) {
            boolean isCurrentTrack = activeTrack != null && activeTrack.getTrackId() == track.getTrackId();
            boolean isVideo = "VIDEO".equalsIgnoreCase(track.getTrackType());
            boolean isAudio = "AUDIO".equalsIgnoreCase(track.getTrackType());
            boolean isOverlay = "OVERLAY".equalsIgnoreCase(track.getTrackType());

            // Stack overlapping clips (especially Text overlays) into non-overlapping sub-rows
            List<TimelineClip> rawClips = clipsByTrack.getOrDefault(track.getTrackId(), List.of());
            List<TimelineClip> sortedClips = rawClips.stream()
                    .sorted(Comparator.comparingDouble(TimelineClip::getStartTime)
                            .thenComparingInt(TimelineClip::getClipId))
                    .toList();
            Map<Integer, Integer> clipSubRow = new java.util.HashMap<>();
            List<Double> rowEndTimes = new java.util.ArrayList<>();
            for (TimelineClip clip : sortedClips) {
                int assignedRow = -1;
                for (int r = 0; r < rowEndTimes.size(); r++) {
                    if (clip.getStartTime() >= rowEndTimes.get(r) - 0.01) {
                        assignedRow = r;
                        rowEndTimes.set(r, clip.getStartTime() + clip.getDuration());
                        break;
                    }
                }
                if (assignedRow == -1) {
                    assignedRow = rowEndTimes.size();
                    rowEndTimes.add(clip.getStartTime() + clip.getDuration());
                }
                clipSubRow.put(clip.getClipId(), assignedRow);
            }
            int rowCount = Math.max(1, rowEndTimes.size());
            double rowStep = 35.0;
            double laneHeight = Math.max(38.0, rowCount * rowStep + 4.0);

            String headerTitle = trackIcon(track.getTrackType()) + " " + track.getTrackName()
                    + (rowCount > 1 ? " (" + rowCount + ")" : "");
            Label nameLbl = new Label(headerTitle);
            nameLbl.setStyle(track.isVisible()
                    ? "-fx-text-fill: " + (isCurrentTrack ? "white" : "#CBD5E0") + "; -fx-font-size: 11px;" + (isCurrentTrack ? " -fx-font-weight: bold;" : "")
                    : "-fx-text-fill: #718096; -fx-font-size: 11px;");
            nameLbl.setMaxWidth(84);

            Region headerSpacer = new Region();
            HBox.setHgrow(headerSpacer, Priority.ALWAYS);

            HBox header = new HBox(3, nameLbl, headerSpacer);
            header.setAlignment(Pos.CENTER_LEFT);
            header.setPrefSize(152, laneHeight);
            header.setMinSize(152, laneHeight);
            header.setMaxSize(152, laneHeight);
            header.setPadding(new Insets(0, 5, 0, 7));
            header.setStyle(isCurrentTrack
                    ? "-fx-background-color: #2A4365; -fx-cursor: hand;"
                    : "-fx-background-color: #1A1D29; -fx-cursor: hand;");

            if (isVideo || isOverlay) {
                Button visBtn = new Button(track.isVisible() ? "👁" : "✕");
                visBtn.setMinSize(24, 22);
                visBtn.setPrefSize(24, 22);
                visBtn.setStyle(track.isVisible()
                        ? "-fx-background-color: #2D3748; -fx-text-fill: #90CDF4; -fx-font-size: 10px; -fx-padding: 0; -fx-background-radius: 4;"
                        : "-fx-background-color: #4A1C24; -fx-text-fill: #FEB2B2; -fx-font-size: 10px; -fx-padding: 0; -fx-background-radius: 4;");
                visBtn.setTooltip(new Tooltip(track.isVisible()
                        ? "Hide " + track.getTrackName() + " in preview & export"
                        : "Show " + track.getTrackName() + " in preview & export"));
                visBtn.setOnAction(e -> {
                    e.consume();
                    if (onTrackToggleVisible != null) onTrackToggleVisible.accept(track);
                });
                header.getChildren().add(visBtn);
            }

            if (isVideo || isAudio) {
                Button muteBtn = new Button(track.isMuted() ? "🔇" : "🔊");
                muteBtn.setMinSize(24, 22);
                muteBtn.setPrefSize(24, 22);
                muteBtn.setStyle(track.isMuted()
                        ? "-fx-background-color: #742A2A; -fx-text-fill: #FEB2B2; -fx-font-size: 10px; -fx-padding: 0; -fx-background-radius: 4;"
                        : "-fx-background-color: #2D3748; -fx-text-fill: #CBD5E0; -fx-font-size: 10px; -fx-padding: 0; -fx-background-radius: 4;");
                muteBtn.setTooltip(new Tooltip(track.isMuted()
                        ? "Unmute " + track.getTrackName()
                        : "Mute " + track.getTrackName()));
                muteBtn.setOnAction(e -> {
                    e.consume();
                    if (onTrackToggleMute != null) onTrackToggleMute.accept(track);
                });
                header.getChildren().add(muteBtn);
            }

            header.setOnMouseClicked(e -> {
                if (onTrackSelect != null) {
                    onTrackSelect.accept(track);
                }
            });
            trackHeadersBox.getChildren().add(header);

            Pane lane = new Pane();
            lane.setPrefSize(laneWidth, laneHeight);
            lane.setMinSize(laneWidth, laneHeight);
            String normalLaneStyle = isCurrentTrack
                    ? "-fx-background-color: #181E2C;"
                    : "-fx-background-color: #131620;";
            lane.setStyle(normalLaneStyle);
            boolean dimmed = (!track.isVisible() && (isVideo || isOverlay)) || (track.isMuted() && isAudio);
            lane.setOpacity(dimmed ? 0.38 : 1.0);

            for (int s = 0; s <= (int) totalSeconds; s += stepSec) {
                Line gridLine = new Line(s * pixelsPerSecond, 0, s * pixelsPerSecond, laneHeight);
                gridLine.setStroke(Color.web("#1F2433"));
                lane.getChildren().add(gridLine);
            }
            for (int r = 1; r < rowCount; r++) {
                double divY = r * rowStep + 1.5;
                Line subDiv = new Line(0, divY, laneWidth, divY);
                subDiv.setStroke(Color.web("#23293A"));
                subDiv.getStrokeDashArray().setAll(4.0, 4.0);
                lane.getChildren().add(subDiv);
            }

            for (TimelineClip clip : sortedClips) {
                Double maxDur = clip.getMediaId() != null ? mediaDurationsById.get(clip.getMediaId()) : null;
                int subRow = clipSubRow.getOrDefault(clip.getClipId(), 0);
                StackPane block = createClipBlock(clip, selectedClip, trackNamesById, maxDur);
                block.setLayoutY(3.0 + subRow * rowStep);
                lane.getChildren().add(block);
            }
            lane.setOnMouseClicked(e -> {
                if (e.getTarget() == lane) {
                    handleRulerScrub(e.getX(), true);
                }
            });

            // Drag & Drop from Media Library onto compatible Video/Audio track lanes
            if (isVideo || isAudio) {
                lane.setOnDragOver(e -> {
                    Dragboard db = e.getDragboard();
                    if (db.hasString() && isCompatibleMediaPayload(db.getString(), track.getTrackType())) {
                        e.acceptTransferModes(TransferMode.COPY);
                        lane.setStyle("-fx-background-color: #202736; -fx-border-color: #FFFFFF; -fx-border-width: 1.2;");
                        double rawSec = Math.max(0.0, e.getX() / pixelsPerSecond);
                        double[] snappedRef = {Double.NaN};
                        double snappedSec = applySnap(rawSec, null, snappedRef);
                        double dropX = Math.max(0.0, snappedSec * pixelsPerSecond);
                        dropGuideLine.setStartX(dropX);
                        dropGuideLine.setEndX(dropX);
                        dropGuideLine.setVisible(true);
                        showSnapGuide(snappedRef[0]);
                    }
                    e.consume();
                });

                lane.setOnDragExited(e -> {
                    lane.setStyle(normalLaneStyle);
                    dropGuideLine.setVisible(false);
                    snapGuideLine.setVisible(false);
                    e.consume();
                });

                lane.setOnDragDropped(e -> {
                    lane.setStyle(normalLaneStyle);
                    dropGuideLine.setVisible(false);
                    snapGuideLine.setVisible(false);
                    Dragboard db = e.getDragboard();
                    boolean success = false;
                    if (db.hasString() && isCompatibleMediaPayload(db.getString(), track.getTrackType())) {
                        int mediaId = parseMediaIdPayload(db.getString());
                        if (mediaId > 0 && onMediaDrop != null) {
                            double rawSec = Math.max(0.0, e.getX() / pixelsPerSecond);
                            double snappedSec = applySnap(rawSec, null, null);
                            double dropSec = Math.max(0.0, Math.round(snappedSec * 100.0) / 100.0);
                            onMediaDrop.onDrop(mediaId, track, dropSec);
                            success = true;
                        }
                    }
                    e.setDropCompleted(success);
                    e.consume();
                });
            }

            lanesBox.getChildren().add(lane);
        }

        updatePlayheadVisual();
    }

    private boolean isCompatibleMediaPayload(String payload, String trackType) {
        if (payload == null || !payload.startsWith(MEDIA_DRAG_PREFIX)) return false;
        String[] parts = payload.substring(MEDIA_DRAG_PREFIX.length()).split(":");
        if (parts.length < 2) return false;
        String mediaType = parts[1].toUpperCase(Locale.ROOT);
        if ("AUDIO".equals(mediaType)) {
            return "AUDIO".equalsIgnoreCase(trackType);
        }
        return ("VIDEO".equals(mediaType) || "IMAGE".equals(mediaType))
                && "VIDEO".equalsIgnoreCase(trackType);
    }

    private int parseMediaIdPayload(String payload) {
        try {
            String[] parts = payload.substring(MEDIA_DRAG_PREFIX.length()).split(":");
            return Integer.parseInt(parts[0]);
        } catch (Exception e) {
            return -1;
        }
    }

    private StackPane createClipBlock(
            TimelineClip clip,
            TimelineClip selectedClip,
            Map<Integer, String> trackNamesById,
            Double maxSourceDuration) {
        boolean isSelected = selectedClip != null && selectedClip.getClipId() == clip.getClipId();
        boolean flexibleDuration = "IMAGE".equalsIgnoreCase(clip.getClipType())
                || "TEXT".equalsIgnoreCase(clip.getClipType());
        double resolvedMaxSource = maxSourceDuration != null && maxSourceDuration > 0
                ? maxSourceDuration
                : (clip.getSourceOut() != null ? clip.getSourceOut() : clip.getSourceIn() + clip.getDuration());

        double x = Math.max(0, clip.getStartTime() * pixelsPerSecond);
        double width = Math.max(28.0, clip.getDuration() * pixelsPerSecond);

        String bg = switch (clip.getClipType().toUpperCase(Locale.ROOT)) {
            case "VIDEO" -> "#2B6CB0";
            case "IMAGE" -> "#2F855A";
            case "AUDIO" -> "#6B46C1";
            case "TEXT" -> "#C05621";
            default -> "#4A5568";
        };

        String targetLabel = clip.getTargetTrackId() != null
                ? trackNamesById.getOrDefault(clip.getTargetTrackId(), "Track #" + clip.getTargetTrackId())
                : "Global";

        String displayTitle;
        if ("TEXT".equalsIgnoreCase(clip.getClipType()) && clip.getTextContent() != null) {
            String tag = clip.getTargetTrackId() != null ? "T [" + targetLabel + "]: " : "T: ";
            displayTitle = tag + clip.getTextContent();
        } else {
            StringBuilder prefix = new StringBuilder();
            if (("VIDEO".equalsIgnoreCase(clip.getClipType()) || "AUDIO".equalsIgnoreCase(clip.getClipType()))
                    && clip.getVolume() <= 0.001) {
                prefix.append("🔇 ");
            }
            if (("VIDEO".equalsIgnoreCase(clip.getClipType()) || "IMAGE".equalsIgnoreCase(clip.getClipType()))
                    && clip.hasTransition()) {
                prefix.append("✦ ");
            }
            if (("VIDEO".equalsIgnoreCase(clip.getClipType()) || "IMAGE".equalsIgnoreCase(clip.getClipType()))
                    && clip.hasVisualFilter()) {
                prefix.append("🎨 ");
            }
            displayTitle = prefix + clip.getClipName();
        }

        Label text = new Label(displayTitle);
        text.setStyle("-fx-text-fill: white; -fx-font-size: 11px; -fx-font-weight: bold;");
        text.setMaxWidth(Math.max(12, width - 18));
        text.setMouseTransparent(true);

        // Subtle left & right visual trim grip handles
        Rectangle leftGrip = new Rectangle(3, 16, Color.rgb(255, 255, 255, isSelected ? 0.9 : 0.35));
        leftGrip.setArcWidth(2);
        leftGrip.setArcHeight(2);
        leftGrip.setMouseTransparent(true);
        StackPane.setAlignment(leftGrip, Pos.CENTER_LEFT);
        StackPane.setMargin(leftGrip, new Insets(0, 0, 0, 2));

        Rectangle rightGrip = new Rectangle(3, 16, Color.rgb(255, 255, 255, isSelected ? 0.9 : 0.35));
        rightGrip.setArcWidth(2);
        rightGrip.setArcHeight(2);
        rightGrip.setMouseTransparent(true);
        StackPane.setAlignment(rightGrip, Pos.CENTER_RIGHT);
        StackPane.setMargin(rightGrip, new Insets(0, 2, 0, 0));

        StackPane.setAlignment(text, Pos.CENTER_LEFT);
        StackPane.setMargin(text, new Insets(0, 8, 0, 8));

        StackPane block = new StackPane(text, leftGrip, rightGrip);
        block.setLayoutX(x);
        block.setLayoutY(3);
        block.setPrefSize(width, 32);
        block.setMinSize(16, 32);
        block.setMaxHeight(32);
        block.setStyle(isSelected
                ? "-fx-background-color: " + bg + "; -fx-background-radius: 5; -fx-border-color: #FFFFFF; -fx-border-width: 2; -fx-border-radius: 5;"
                : "-fx-background-color: " + bg + "; -fx-background-radius: 5; -fx-border-color: rgba(255,255,255,0.22); -fx-border-width: 1; -fx-border-radius: 5;");

        double end = clip.getStartTime() + clip.getDuration();
        String extraInfo = "";
        if ("VIDEO".equalsIgnoreCase(clip.getClipType()) || "AUDIO".equalsIgnoreCase(clip.getClipType())) {
            extraInfo = String.format(
                    Locale.US,
                    "\nVolume: %d%% | Fade In: %.2fs | Fade Out: %.2fs",
                    (int) Math.round(clip.getVolume() * 100.0),
                    clip.getFadeIn(),
                    clip.getFadeOut()
            );
        } else if ("TEXT".equalsIgnoreCase(clip.getClipType())) {
            extraInfo = String.format(
                    Locale.US,
                    "\nTarget: %s | Style: %dpx | Color: %s | Position: %s",
                    targetLabel,
                    clip.getFontSize(),
                    clip.getTextColor(),
                    clip.getTextPosition()
            );
        }
        if (("VIDEO".equalsIgnoreCase(clip.getClipType()) || "IMAGE".equalsIgnoreCase(clip.getClipType()))
                && clip.hasTransition()) {
            extraInfo += String.format(
                    Locale.US,
                    "\nTransition In: %s (%.2fs)",
                    TimelineClip.transitionDisplayName(clip.getTransitionType()),
                    clip.getTransitionDuration()
            );
        }
        if (("VIDEO".equalsIgnoreCase(clip.getClipType()) || "IMAGE".equalsIgnoreCase(clip.getClipType()))
                && clip.hasVisualFilter()) {
            extraInfo += String.format(
                    Locale.US,
                    "\nFilter: %s | Bright %+d%% | Contrast %d%% | Sat %d%% | Blur %.1f",
                    TimelineClip.filterDisplayName(clip.getFilterPreset()),
                    (int) Math.round(clip.getBrightness() * 100.0),
                    (int) Math.round(clip.getContrast() * 100.0),
                    (int) Math.round(clip.getSaturation() * 100.0),
                    clip.getBlur()
            );
        }
        Tooltip.install(block, new Tooltip(String.format(
                Locale.US,
                "%s (%s)\nStart: %.2fs | End: %.2fs | Duration: %.2fs%s\nTip: Drag center to move, or drag left/right edges to trim",
                displayTitle, clip.getClipType(), clip.getStartTime(), end, clip.getDuration(), extraInfo
        )));

        final double[] dragStartSceneX = new double[1];
        final double[] origLayoutX = new double[1];
        final double[] origWidth = new double[1];
        final DragMode[] dragMode = {DragMode.MOVE};
        final boolean[] dragged = new boolean[1];

        block.setOnMouseMoved(e -> {
            double bw = block.getWidth();
            double edgeZone = Math.min(EDGE_HANDLE_WIDTH, bw / 3.0);
            if (e.getX() <= edgeZone || e.getX() >= bw - edgeZone) {
                block.setCursor(Cursor.H_RESIZE);
            } else {
                block.setCursor(Cursor.OPEN_HAND);
            }
        });

        block.setOnMousePressed(e -> {
            double bw = block.getWidth();
            double edgeZone = Math.min(EDGE_HANDLE_WIDTH, bw / 3.0);
            if (e.getX() <= edgeZone) {
                dragMode[0] = DragMode.TRIM_LEFT;
                block.setCursor(Cursor.H_RESIZE);
            } else if (e.getX() >= bw - edgeZone) {
                dragMode[0] = DragMode.TRIM_RIGHT;
                block.setCursor(Cursor.H_RESIZE);
            } else {
                dragMode[0] = DragMode.MOVE;
                block.setCursor(Cursor.CLOSED_HAND);
            }
            dragStartSceneX[0] = e.getSceneX();
            origLayoutX[0] = block.getLayoutX();
            origWidth[0] = block.getPrefWidth();
            dragged[0] = false;
            block.toFront();
            e.consume();
        });

        block.setOnMouseDragged(e -> {
            double delta = e.getSceneX() - dragStartSceneX[0];
            if (Math.abs(delta) > 3) {
                dragged[0] = true;
            }
            if (!dragged[0]) {
                e.consume();
                return;
            }

            double minDurSec = 0.25;
            double[] snappedTarget = {Double.NaN};
            if (dragMode[0] == DragMode.MOVE) {
                double rawStart = Math.max(0.0, (origLayoutX[0] + delta) / pixelsPerSecond);
                double snappedStart = applyMoveSnap(rawStart, clip.getDuration(), clip.getClipId(), snappedTarget);
                double nextX = Math.max(0.0, snappedStart * pixelsPerSecond);
                block.setLayoutX(nextX);
                showSnapGuide(snappedTarget[0]);
                double previewStart = Math.round(snappedStart * 100.0) / 100.0;
                selectedClipInfoLabel.setText(String.format(
                        Locale.US,
                        "Moving '%s' → Start: %.2fs (End: %.2fs)%s",
                        clip.getClipName(), previewStart, previewStart + clip.getDuration(),
                        Double.isFinite(snappedTarget[0]) ? "  [Snapped]" : ""
                ));
            } else if (dragMode[0] == DragMode.TRIM_RIGHT) {
                double deltaSec = delta / pixelsPerSecond;
                double rawEnd = clip.getStartTime() + clip.getDuration() + deltaSec;
                double snappedEnd = applySnap(rawEnd, clip.getClipId(), snappedTarget);
                double newDur = snappedEnd - clip.getStartTime();
                if (!flexibleDuration) {
                    double maxDurFromSourceIn = Math.max(minDurSec, resolvedMaxSource - clip.getSourceIn());
                    newDur = Math.min(newDur, maxDurFromSourceIn);
                }
                newDur = Math.max(minDurSec, newDur);
                double nextW = Math.max(16.0, newDur * pixelsPerSecond);
                block.setPrefWidth(nextW);
                text.setMaxWidth(Math.max(12, nextW - 18));
                showSnapGuide(snappedTarget[0]);
                selectedClipInfoLabel.setText(String.format(
                        Locale.US,
                        "Trimming '%s' → End: %.2fs (Duration: %.2fs)%s",
                        clip.getClipName(), clip.getStartTime() + newDur, newDur,
                        Double.isFinite(snappedTarget[0]) ? "  [Snapped]" : ""
                ));
            } else if (dragMode[0] == DragMode.TRIM_LEFT) {
                double deltaSec = delta / pixelsPerSecond;
                double rawStart = Math.max(0.0, clip.getStartTime() + deltaSec);
                double snappedStart = applySnap(rawStart, clip.getClipId(), snappedTarget);
                deltaSec = snappedStart - clip.getStartTime();
                // Cannot drag left past timeline 0s
                deltaSec = Math.max(deltaSec, -clip.getStartTime());
                // Cannot drag right past clipEnd - minDurSec
                deltaSec = Math.min(deltaSec, clip.getDuration() - minDurSec);
                // For video/audio, cannot drag left before source 0.0s
                if (!flexibleDuration) {
                    deltaSec = Math.max(deltaSec, -clip.getSourceIn());
                }
                double newStart = clip.getStartTime() + deltaSec;
                double newDur = clip.getDuration() - deltaSec;
                double nextX = Math.max(0.0, newStart * pixelsPerSecond);
                double nextW = Math.max(16.0, newDur * pixelsPerSecond);
                block.setLayoutX(nextX);
                block.setPrefWidth(nextW);
                text.setMaxWidth(Math.max(12, nextW - 18));
                showSnapGuide(snappedTarget[0]);
                selectedClipInfoLabel.setText(String.format(
                        Locale.US,
                        "Trimming '%s' → Start: %.2fs | End: %.2fs (Duration: %.2fs)%s",
                        clip.getClipName(), newStart, newStart + newDur, newDur,
                        Double.isFinite(snappedTarget[0]) ? "  [Snapped]" : ""
                ));
            }
            e.consume();
        });

        block.setOnMouseReleased(e -> {
            block.setCursor(Cursor.OPEN_HAND);
            snapGuideLine.setVisible(false);
            if (!dragged[0]) {
                if (onVisualClipSelect != null) {
                    onVisualClipSelect.accept(clip);
                }
            } else if (dragMode[0] == DragMode.MOVE) {
                double newStart = Math.round((block.getLayoutX() / pixelsPerSecond) * 100.0) / 100.0;
                if (onVisualClipMove != null) {
                    onVisualClipMove.accept(clip, newStart);
                }
            } else if (dragMode[0] == DragMode.TRIM_RIGHT) {
                double newDur = Math.max(0.25, Math.round((block.getPrefWidth() / pixelsPerSecond) * 100.0) / 100.0);
                double newSourceIn = flexibleDuration ? 0.0 : clip.getSourceIn();
                double newSourceOut = newSourceIn + newDur;
                if (onVisualClipTrim != null) {
                    onVisualClipTrim.onTrim(clip, clip.getStartTime(), newSourceIn, newSourceOut);
                }
            } else if (dragMode[0] == DragMode.TRIM_LEFT) {
                double newStart = Math.max(0.0, Math.round((block.getLayoutX() / pixelsPerSecond) * 100.0) / 100.0);
                double newDur = Math.max(0.25, Math.round((block.getPrefWidth() / pixelsPerSecond) * 100.0) / 100.0);
                double shift = newStart - clip.getStartTime();
                double newSourceIn = flexibleDuration ? 0.0 : Math.max(0.0, clip.getSourceIn() + shift);
                double newSourceOut = newSourceIn + newDur;
                if (onVisualClipTrim != null) {
                    onVisualClipTrim.onTrim(clip, newStart, newSourceIn, newSourceOut);
                }
            }
            e.consume();
        });

        return block;
    }

    private void updateSnapButtonStyle() {
        if (snapToggleButton.isSelected()) {
            snapToggleButton.setText("Snap: ON");
            snapToggleButton.setStyle(
                    "-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; " +
                            "-fx-font-weight: bold; -fx-font-size: 11px; -fx-background-radius: 7; -fx-cursor: hand;"
            );
        } else {
            snapToggleButton.setText("Snap: OFF");
            snapToggleButton.setStyle(
                    "-fx-background-color: #181B22; -fx-text-fill: #9AA0AA; " +
                            "-fx-border-color: #303642; -fx-border-radius: 7; -fx-background-radius: 7; " +
                            "-fx-font-size: 11px; -fx-cursor: hand;"
            );
        }
    }

    private List<Double> collectSnapPoints(Integer excludeClipId) {
        List<Double> points = new java.util.ArrayList<>();
        points.add(0.0);
        points.add(playheadSeconds);
        for (List<TimelineClip> list : currentClipsByTrack.values()) {
            for (TimelineClip other : list) {
                if (excludeClipId != null && other.getClipId() == excludeClipId) {
                    continue;
                }
                points.add(other.getStartTime());
                points.add(other.getStartTime() + other.getDuration());
            }
        }
        return points;
    }

    private double applySnap(double rawSec, Integer excludeClipId, double[] snappedTargetOut) {
        if (snappedTargetOut != null && snappedTargetOut.length > 0) {
            snappedTargetOut[0] = Double.NaN;
        }
        if (!isSnapEnabled()) {
            return rawSec;
        }
        double thresholdSec = 10.0 / Math.max(1.0, pixelsPerSecond);
        double bestTarget = rawSec;
        double bestDiff = thresholdSec;
        boolean snapped = false;
        for (double target : collectSnapPoints(excludeClipId)) {
            double diff = Math.abs(rawSec - target);
            if (diff <= bestDiff) {
                bestDiff = diff;
                bestTarget = target;
                snapped = true;
            }
        }
        if (snapped && snappedTargetOut != null && snappedTargetOut.length > 0) {
            snappedTargetOut[0] = bestTarget;
        }
        return bestTarget;
    }

    private double applyMoveSnap(double rawStart, double clipDuration, int clipId, double[] snappedTargetOut) {
        if (snappedTargetOut != null && snappedTargetOut.length > 0) {
            snappedTargetOut[0] = Double.NaN;
        }
        if (!isSnapEnabled()) {
            return rawStart;
        }
        double thresholdSec = 10.0 / Math.max(1.0, pixelsPerSecond);
        double bestStart = rawStart;
        double bestTarget = Double.NaN;
        double bestDiff = thresholdSec;
        List<Double> targets = collectSnapPoints(clipId);
        double rawEnd = rawStart + clipDuration;

        for (double target : targets) {
            double startDiff = Math.abs(rawStart - target);
            if (startDiff <= bestDiff) {
                bestDiff = startDiff;
                bestStart = Math.max(0.0, target);
                bestTarget = target;
            }
            double endDiff = Math.abs(rawEnd - target);
            if (endDiff <= bestDiff && target - clipDuration >= 0.0) {
                bestDiff = endDiff;
                bestStart = Math.max(0.0, target - clipDuration);
                bestTarget = target;
            }
        }
        if (Double.isFinite(bestTarget) && snappedTargetOut != null && snappedTargetOut.length > 0) {
            snappedTargetOut[0] = bestTarget;
        }
        return bestStart;
    }

    private void showSnapGuide(double snappedSeconds) {
        if (Double.isFinite(snappedSeconds) && snappedSeconds >= 0.0) {
            double x = snappedSeconds * pixelsPerSecond;
            snapGuideLine.setStartX(x);
            snapGuideLine.setEndX(x);
            snapGuideLine.setVisible(true);
        } else {
            snapGuideLine.setVisible(false);
        }
    }

    private int visualTrackPriority(Track t) {
        return switch (t.getTrackType().toUpperCase(Locale.ROOT)) {
            case "OVERLAY" -> 0;
            case "VIDEO" -> 1000 - t.getTrackOrder();
            case "AUDIO" -> 2000 + t.getTrackOrder();
            default -> 3000;
        };
    }

    private String trackIcon(String type) {
        return switch (type.toUpperCase(Locale.ROOT)) {
            case "VIDEO" -> "🎬";
            case "AUDIO" -> "🎵";
            case "OVERLAY" -> "T";
            default -> "•";
        };
    }

    private Label createDarkLabel(String text) {
        Label lbl = new Label(text);
        lbl.setStyle("-fx-text-fill: #CBD5E0; -fx-font-size: 12px;");
        return lbl;
    }
}

