package com.clipcraft.view;

import com.clipcraft.model.EditOperation;
import com.clipcraft.model.ExportHistory;
import com.clipcraft.model.MediaFile;
import com.clipcraft.model.Project;
import com.clipcraft.model.TimelineClip;
import com.clipcraft.model.Track;
import com.clipcraft.util.WindowUtil;

import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.BoundingBox;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.effect.ColorAdjust;
import javafx.scene.effect.DropShadow;
import javafx.scene.effect.Effect;
import javafx.scene.effect.GaussianBlur;
import javafx.scene.effect.SepiaTone;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.*;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.stage.Stage;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class EditorStudioView {

    public enum DrawerTab {
        MEDIA, TEXT, FILTERS, EDIT_TOOLS, EXPORTS
    }

    public record TextTargetOption(Integer trackId, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    @FunctionalInterface
    public interface TextTransformHandler {
        void onTransform(double normX, double normY, int fontSize, boolean positionChanged);
    }

    // Top bar
    private final Button backToProjectsButton = new Button("← Projects");
    private final Button undoButton = new Button("↶ Undo");
    private final Button redoButton = new Button("↷ Redo");
    private final Button quickTipsButton = new Button("? Tips");
    private final Button openFolderButton = new Button("Open Folder");
    private final Button topExportButton = new Button("Export");

    // Left icon rail
    private final ToggleGroup railGroup = new ToggleGroup();
    private final ToggleButton mediaTabBtn = createRailButton("Media");
    private final ToggleButton textTabBtn = createRailButton("Text");
    private final ToggleButton filtersTabBtn = createRailButton("Filters");
    private final ToggleButton toolsTabBtn = createRailButton("Edit");
    private final ToggleButton exportsTabBtn = createRailButton("Export");

    private final StackPane drawerContainer = new StackPane();

    // Media drawer controls
    private final ToggleGroup mediaFilterGroup = new ToggleGroup();
    private final ToggleButton filterAllBtn = new ToggleButton("All");
    private final ToggleButton filterVideoBtn = new ToggleButton("Videos");
    private final ToggleButton filterImageBtn = new ToggleButton("Images");
    private final ToggleButton filterAudioBtn = new ToggleButton("Audio");
    private final TextField mediaSearchField = new TextField();
    private final FlowPane mediaCardsPane = new FlowPane(10, 10);
    private final Button importMediaBtn = new Button("+ Import Media");
    private final Button removeMediaBtn = new Button("Remove Selected");
    private final ProgressBar mediaProgressBar = new ProgressBar(0);
    private final Label mediaStatusLabel = new Label("Click to preview, drag onto any track, or click '+ Timeline'.");
    private MediaFile selectedMedia;
    private java.util.function.Consumer<MediaFile> onMediaSelectAction;
    private java.util.function.Consumer<MediaFile> onMediaAddAction;
    private Project currentProject;

    // Text drawer controls
    private final TextField textInputField = new TextField();
    private final TextField textStartField = new TextField("0");
    private final TextField textDurationField = new TextField("5.0");
    private final ComboBox<String> textFontFamilyBox = new ComboBox<>(
            FXCollections.observableArrayList(
                    "Arial Bold", "Arial", "Arial Italic", "Impact",
                    "Georgia", "Times New Roman", "Segoe UI",
                    "Trebuchet MS", "Consolas", "Ink Free", "Comic Sans MS"
            )
    );
    private final ComboBox<Integer> textFontSizeBox = new ComboBox<>(
            FXCollections.observableArrayList(16, 20, 28, 36, 40, 48, 60, 72, 96, 120)
    );
    private final ColorPicker textColorPicker = new ColorPicker(Color.WHITE);
    private final CheckBox textBgCheckBox = new CheckBox("Background");
    private final ColorPicker textBgColorPicker = new ColorPicker(Color.BLACK);
    private final ComboBox<String> textPositionBox = new ComboBox<>(
            FXCollections.observableArrayList(
                    "BOTTOM", "CENTER", "TOP",
                    "BOTTOM_LEFT", "BOTTOM_RIGHT", "TOP_LEFT", "TOP_RIGHT",
                    "CUSTOM"
            )
    );
    private final Label textCoordsHintLabel = new Label("Drag text to move • Drag white corner dot (or scroll) to resize • X: 50%, Y: 88%");
    private final ComboBox<TextTargetOption> textTargetTrackBox = new ComboBox<>();
    private final Button matchSelectedClipBtn = new Button("Match Selected Clip");
    private final Button addTextBtn = new Button("Add Text to Timeline");
    private final Button updateTextBtn = new Button("Update Selected");
    private final Button deleteTextBtn = new Button("Delete Text");
    private final TableView<TimelineClip> textClipsTable = new TableView<>();
    private final ObservableList<TimelineClip> textItems = FXCollections.observableArrayList();
    private final java.util.Map<Integer, String> videoTrackNameMap = new java.util.HashMap<>();

    // Filters / Color Adjustments drawer controls
    private final Label filterTargetClipLabel = new Label("Select a Video or Image clip on the timeline.");
    private final ToggleGroup filterPresetGroup = new ToggleGroup();
    private final java.util.Map<String, ToggleButton> filterPresetButtons = new java.util.LinkedHashMap<>();
    private final Slider brightnessSlider = new Slider(-0.50, 0.50, 0.0);
    private final Label brightnessValueLabel = new Label("0%");
    private final Slider contrastSlider = new Slider(0.50, 1.80, 1.0);
    private final Label contrastValueLabel = new Label("100%");
    private final Slider saturationSlider = new Slider(0.0, 2.0, 1.0);
    private final Label saturationValueLabel = new Label("100%");
    private final Slider blurSlider = new Slider(0.0, 10.0, 0.0);
    private final Label blurValueLabel = new Label("0.0");
    private final Button applyFilterBtn = new Button("Apply to Selected Clip");
    private final Button resetFilterBtn = new Button("Reset");
    private final Label filterStatusLabel = new Label("Live preview updates as you drag sliders.");
    private String activeFilterPreset = TimelineClip.DEFAULT_FILTER_PRESET;

    // Edit tools drawer controls
    private final ComboBox<MediaFile> editVideoSelector = new ComboBox<>();
    private final ComboBox<MediaFile> editMergeSecondSelector = new ComboBox<>();
    private final Label editVideoInfoLabel = new Label("Select a video to edit.");
    private final TextField trimStartField = new TextField("0");
    private final TextField trimDurationField = new TextField("5");
    private final Button trimBtn = new Button("Create Trimmed Clip");
    private final TextField cropWField = new TextField("640");
    private final TextField cropHField = new TextField("360");
    private final TextField cropXField = new TextField("0");
    private final TextField cropYField = new TextField("0");
    private final Button cropHalfBtn = new Button("Half");
    private final Button cropSquareBtn = new Button("1:1");
    private final Button crop169Btn = new Button("16:9");
    private final Button crop916Btn = new Button("9:16");
    private final Button cropBtn = new Button("Create Cropped Clip");
    private final ComboBox<Integer> rotateBox = new ComboBox<>(FXCollections.observableArrayList(90, 180, 270));
    private final Button rotateBtn = new Button("Create Rotated Clip");
    private final ComboBox<String> speedBox = new ComboBox<>(FXCollections.observableArrayList("0.5", "0.75", "1.25", "1.5", "2.0"));
    private final Button speedBtn = new Button("Create Speed Clip");
    private final Button mergeBtn = new Button("Merge Both Videos");
    private final Button cancelEditBtn = new Button("Cancel");
    private final ProgressBar editProgressBar = new ProgressBar(0);
    private final Label editStatusLabel = new Label("Processed videos are saved to Media Library.");
    private final TableView<EditOperation> editHistoryTable = new TableView<>();
    private final ObservableList<EditOperation> editOperations = FXCollections.observableArrayList();

    // Exports drawer controls
    private final TextField exportFilenameField = new TextField();
    private final TextField exportFolderField = new TextField();
    private final Button browseExportFolderBtn = new Button("Browse...");
    private final ComboBox<String> exportFormatBox = new ComboBox<>(FXCollections.observableArrayList("MP4", "MOV", "MKV"));
    private final ComboBox<String> exportResolutionBox = new ComboBox<>(FXCollections.observableArrayList("1920x1080", "1280x720", "854x480"));
    private final ComboBox<Integer> exportFpsBox = new ComboBox<>(FXCollections.observableArrayList(24, 30, 60));
    private final Button startExportBtn = new Button("Start Export");
    private final Button cancelExportBtn = new Button("Cancel");
    private final Button previewExportBtn = new Button("Preview Export");
    private final Button openExportsFolderBtn = new Button("Exports Folder");
    private final ProgressBar exportProgressBar = new ProgressBar(0);
    private final Label exportStatusLabel = new Label("Ready to render your timeline.");
    private final TableView<ExportHistory> exportTable = new TableView<>();
    private final ObservableList<ExportHistory> exportItems = FXCollections.observableArrayList();

    // Embedded center preview player
    private final MediaView previewMediaView = new MediaView();
    private final ImageView previewImageView = new ImageView();
    private final Label previewPlaceholderLabel = new Label("Select any video, image, or audio from Media, or click 'Preview Timeline'");
    private final Label previewNowPlayingLabel = new Label("Player Ready");
    private final ProgressBar previewProgressBar = new ProgressBar(0);
    private final Button cancelPreviewBtn = new Button("Cancel");
    private final Pane textOverlayLayer = new Pane();
    private final StackPane draggableTextBox = new StackPane();
    private final Label draggableTextOverlay = new Label();
    private final Circle textResizeHandle = new Circle(6.5, Color.WHITE);
    private StackPane previewScreen;
    private double overlayNormX = TimelineClip.DEFAULT_TEXT_X;
    private double overlayNormY = TimelineClip.DEFAULT_TEXT_Y;
    private int overlayFontSize = TimelineClip.DEFAULT_FONT_SIZE;
    private String overlayFontFamily = TimelineClip.DEFAULT_FONT_FAMILY;
    private String overlayHexColor = TimelineClip.DEFAULT_TEXT_COLOR;
    private boolean overlayBgEnabled = TimelineClip.DEFAULT_TEXT_BG_ENABLED;
    private String overlayBgHexColor = TimelineClip.DEFAULT_TEXT_BG_COLOR;
    private TextTransformHandler onTextOverlayTransformed;
    private final Button playPauseBtn = new Button("Play");
    private final Button previewTimelineBtn = new Button("Preview Timeline");
    private final Slider seekSlider = new Slider();
    private final Slider volumeSlider = new Slider(0, 1, 0.7);
    private final Label timeLabel = new Label("00:00.00 / 00:00.00");
    private final Label studioTipLabel = new Label("Tip: Double-click any media card or drag & drop it onto a Video/Audio track below.");

    // Bottom timeline slot
    private final BorderPane timelineHost = new BorderPane();

    private VBox mediaDrawer;
    private VBox textDrawer;
    private VBox filtersDrawer;
    private VBox toolsDrawer;
    private VBox exportsDrawer;

    public void show(Stage stage, Project project) {

        // 1. Top Header Bar (with ClipCraft vector logo)
        Node brandLogo = WindowUtil.createBrandLogo(30, false);

        Label brandLabel = new Label("ClipCraft");
        brandLabel.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-text-fill: #FFFFFF;");

        Label sepLabel = new Label(" | ");
        sepLabel.setStyle("-fx-text-fill: #4A515E; -fx-font-size: 16px;");

        Label projectTitle = new Label(project.getProjectName());
        projectTitle.setStyle("-fx-font-size: 15px; -fx-font-weight: bold; -fx-text-fill: #D4D8E0;");

        Region topSpacer = new Region();
        HBox.setHgrow(topSpacer, Priority.ALWAYS);

        styleSubtleButton(backToProjectsButton);
        styleSubtleButton(undoButton);
        styleSubtleButton(redoButton);
        undoButton.setDisable(true);
        redoButton.setDisable(true);
        undoButton.setTooltip(new Tooltip("Nothing to undo (Ctrl+Z)"));
        redoButton.setTooltip(new Tooltip("Nothing to redo (Ctrl+Y)"));
        styleSubtleButton(quickTipsButton);
        quickTipsButton.setTooltip(new Tooltip("View Quick Tips & Keyboard Shortcuts"));
        styleSubtleButton(openFolderButton);
        stylePrimaryButton(topExportButton);

        HBox topBar = new HBox(
                10,
                backToProjectsButton,
                brandLogo,
                brandLabel,
                sepLabel,
                projectTitle,
                topSpacer,
                undoButton,
                redoButton,
                quickTipsButton,
                openFolderButton,
                topExportButton
        );
        topBar.setAlignment(Pos.CENTER_LEFT);
        topBar.setPadding(new Insets(10, 18, 10, 16));
        topBar.setStyle("-fx-background-color: #0D0F13; -fx-border-color: #232730; -fx-border-width: 0 0 1 0;");

        // 2. Left Icon Menu Rail
        VBox iconRail = new VBox(8, mediaTabBtn, textTabBtn, filtersTabBtn, toolsTabBtn, exportsTabBtn);
        iconRail.setPadding(new Insets(12, 8, 12, 8));
        iconRail.setPrefWidth(78);
        iconRail.setMinWidth(78);
        iconRail.setMaxWidth(78);
        iconRail.setMinHeight(0);
        iconRail.setAlignment(Pos.TOP_CENTER);
        iconRail.setStyle("-fx-background-color: #101216; -fx-border-color: #232730; -fx-border-width: 0 1 0 0;");

        railGroup.selectedToggleProperty().addListener((obs, oldT, newT) -> updateRailStyles());

        // 3. Build Drawers
        mediaDrawer = buildMediaDrawer(project);
        textDrawer = buildTextDrawer();
        filtersDrawer = buildFiltersDrawer();
        toolsDrawer = buildToolsDrawer();
        exportsDrawer = buildExportsDrawer(project);

        drawerContainer.getChildren().setAll(mediaDrawer);
        drawerContainer.setMinWidth(260);
        drawerContainer.setPrefWidth(460);
        drawerContainer.setMinHeight(0);
        drawerContainer.setStyle("-fx-background-color: #121419;");

        // 4. Center Embedded Preview Player
        VBox previewPane = buildPreviewPane();
        previewPane.setMinWidth(300);
        previewPane.setMinHeight(0);

        // Resizable Horizontal SplitPane between Media/Tools Drawer and Preview
        SplitPane horizontalSplit = new SplitPane(drawerContainer, previewPane);
        horizontalSplit.setOrientation(Orientation.HORIZONTAL);
        horizontalSplit.setDividerPositions(0.38);
        horizontalSplit.setMinHeight(0);
        HBox.setHgrow(horizontalSplit, Priority.ALWAYS);

        HBox upperWorkspace = new HBox(iconRail, horizontalSplit);
        upperWorkspace.setMinHeight(140);
        upperWorkspace.setStyle("-fx-background-color: #0A0B0E;");

        // 5. Bottom Timeline Host (Resizable Vertical SplitPane)
        timelineHost.setStyle("-fx-background-color: #0D0F13;");
        timelineHost.setMinHeight(110);

        SplitPane verticalSplit = new SplitPane(upperWorkspace, timelineHost);
        verticalSplit.setOrientation(Orientation.VERTICAL);
        verticalSplit.setDividerPositions(0.56);

        BorderPane root = new BorderPane();
        root.getStyleClass().add("studio-root");
        root.setTop(topBar);
        root.setCenter(verticalSplit);
        root.setStyle("-fx-background-color: #0A0B0E;");

        selectDrawer(DrawerTab.MEDIA);

        WindowUtil.applyScene(stage, root, "ClipCraft Studio - " + project.getProjectName());
    }

    private ToggleButton createRailButton(String label) {
        ToggleButton btn = new ToggleButton(label);
        btn.setToggleGroup(railGroup);
        btn.setContentDisplay(ContentDisplay.TOP);
        btn.setGraphicTextGap(5);
        btn.setMaxWidth(Double.MAX_VALUE);
        btn.setPrefHeight(58);
        btn.setStyle("-fx-text-alignment: center; -fx-alignment: center; -fx-cursor: hand;");
        return btn;
    }

    private void updateRailStyles() {
        applyRailButtonStyle(mediaTabBtn, WindowUtil.createMediaIcon(mediaTabBtn.isSelected() ? Color.web("#0A0B0E") : Color.web("#9AA0AA")));
        applyRailButtonStyle(textTabBtn, WindowUtil.createTextIcon(textTabBtn.isSelected() ? Color.web("#0A0B0E") : Color.web("#9AA0AA")));
        applyRailButtonStyle(filtersTabBtn, WindowUtil.createFiltersIcon(filtersTabBtn.isSelected() ? Color.web("#0A0B0E") : Color.web("#9AA0AA")));
        applyRailButtonStyle(toolsTabBtn, WindowUtil.createScissorsIcon(toolsTabBtn.isSelected() ? Color.web("#0A0B0E") : Color.web("#9AA0AA")));
        applyRailButtonStyle(exportsTabBtn, WindowUtil.createExportIcon(exportsTabBtn.isSelected() ? Color.web("#0A0B0E") : Color.web("#9AA0AA")));
    }

    private void applyRailButtonStyle(ToggleButton btn, Node icon) {
        btn.setGraphic(icon);
        if (btn.isSelected()) {
            btn.setStyle(
                    "-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; " +
                            "-fx-font-weight: bold; -fx-font-size: 11px; -fx-background-radius: 10; -fx-cursor: hand;"
            );
        } else {
            btn.setStyle(
                    "-fx-background-color: transparent; -fx-text-fill: #9AA0AA; " +
                            "-fx-font-size: 11px; -fx-background-radius: 10; -fx-cursor: hand;"
            );
        }
    }

    public void selectDrawer(DrawerTab tab) {
        switch (tab) {
            case MEDIA -> {
                mediaTabBtn.setSelected(true);
                drawerContainer.getChildren().setAll(mediaDrawer);
            }
            case TEXT -> {
                textTabBtn.setSelected(true);
                drawerContainer.getChildren().setAll(textDrawer);
            }
            case FILTERS -> {
                filtersTabBtn.setSelected(true);
                drawerContainer.getChildren().setAll(filtersDrawer);
            }
            case EDIT_TOOLS -> {
                toolsTabBtn.setSelected(true);
                drawerContainer.getChildren().setAll(toolsDrawer);
            }
            case EXPORTS -> {
                exportsTabBtn.setSelected(true);
                drawerContainer.getChildren().setAll(exportsDrawer);
            }
        }
        updateRailStyles();
    }

    private VBox buildMediaDrawer(Project project) {
        this.currentProject = project;
        Label heading = createHeading("Media Library");

        stylePrimaryButton(importMediaBtn);
        styleSubtleButton(removeMediaBtn);

        HBox topButtons = new HBox(8, importMediaBtn, removeMediaBtn);
        topButtons.setAlignment(Pos.CENTER_LEFT);

        mediaSearchField.setPromptText("Search media by name...");
        mediaSearchField.setMaxWidth(Double.MAX_VALUE);

        for (ToggleButton tb : List.of(filterAllBtn, filterVideoBtn, filterImageBtn, filterAudioBtn)) {
            tb.setToggleGroup(mediaFilterGroup);
        }
        filterAllBtn.setSelected(true);
        mediaFilterGroup.selectedToggleProperty().addListener((obs, o, n) -> updateFilterStyles());
        updateFilterStyles();

        HBox filterRow = new HBox(6, filterAllBtn, filterVideoBtn, filterImageBtn, filterAudioBtn);
        filterRow.setAlignment(Pos.CENTER_LEFT);

        mediaCardsPane.setPadding(new Insets(6));
        mediaCardsPane.setStyle("-fx-background-color: #0D0F13;");

        ScrollPane cardsScroll = new ScrollPane(mediaCardsPane);
        cardsScroll.setFitToWidth(true);
        cardsScroll.setStyle("-fx-background: #0D0F13; -fx-background-color: #0D0F13; -fx-border-color: #262A34; -fx-border-radius: 8;");

        mediaProgressBar.setMaxWidth(Double.MAX_VALUE);
        mediaProgressBar.setVisible(false);
        mediaStatusLabel.setStyle("-fx-text-fill: #9AA0AA; -fx-font-size: 11.5px;");
        mediaStatusLabel.setWrapText(true);

        VBox box = new VBox(9, heading, topButtons, mediaSearchField, filterRow, cardsScroll, mediaProgressBar, mediaStatusLabel);
        VBox.setVgrow(cardsScroll, Priority.ALWAYS);
        box.setMinHeight(0);
        box.setPadding(new Insets(14));
        return box;
    }

    private void updateFilterStyles() {
        for (Toggle t : mediaFilterGroup.getToggles()) {
            ToggleButton tb = (ToggleButton) t;
            if (tb.isSelected()) {
                tb.setStyle("-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; -fx-font-weight: bold; -fx-background-radius: 14; -fx-padding: 4 12; -fx-cursor: hand;");
            } else {
                tb.setStyle("-fx-background-color: #181B22; -fx-text-fill: #B8BFC9; -fx-border-color: #2D323D; -fx-border-radius: 14; -fx-background-radius: 14; -fx-padding: 4 12; -fx-cursor: hand;");
            }
        }
    }

    private VBox buildTextDrawer() {
        Label heading = createHeading("Text Overlays");
        Label hint = new Label("Add text captions at any time in your video.");
        hint.setTextFill(Color.LIGHTGRAY);
        hint.setWrapText(true);

        textInputField.setPromptText("Type text to show on screen...");
        textStartField.setPrefWidth(80);
        textDurationField.setPrefWidth(80);

        HBox timingRow = new HBox(
                8,
                createMutedLabel("Start (s):"), textStartField,
                createMutedLabel("Duration (s):"), textDurationField
        );
        timingRow.setAlignment(Pos.CENTER_LEFT);

        textFontFamilyBox.setValue(TimelineClip.DEFAULT_FONT_FAMILY);
        textFontFamilyBox.setPrefWidth(148);
        textFontSizeBox.setValue(TimelineClip.DEFAULT_FONT_SIZE);
        textFontSizeBox.setPrefWidth(68);
        textColorPicker.setValue(Color.WHITE);
        textColorPicker.setPrefWidth(88);
        textPositionBox.setValue(TimelineClip.DEFAULT_TEXT_POSITION);
        textPositionBox.setPrefWidth(116);

        textBgCheckBox.setSelected(TimelineClip.DEFAULT_TEXT_BG_ENABLED);
        textBgCheckBox.setStyle("-fx-text-fill: #D4D8E0; -fx-font-size: 12px;");
        textBgColorPicker.setValue(Color.BLACK);
        textBgColorPicker.setPrefWidth(88);
        textBgColorPicker.setDisable(!textBgCheckBox.isSelected());
        textBgCheckBox.selectedProperty().addListener((obs, o, sel) -> textBgColorPicker.setDisable(!sel));

        HBox fontRow = new HBox(
                6,
                createMutedLabel("Font:"), textFontFamilyBox,
                createMutedLabel("Size:"), textFontSizeBox,
                createMutedLabel("Color:"), textColorPicker
        );
        fontRow.setAlignment(Pos.CENTER_LEFT);

        HBox bgPosRow = new HBox(
                8,
                textBgCheckBox,
                textBgColorPicker,
                createMutedLabel("Pos:"), textPositionBox
        );
        bgPosRow.setAlignment(Pos.CENTER_LEFT);

        textTargetTrackBox.setPrefWidth(190);
        textTargetTrackBox.setTooltip(new Tooltip("Attach text to a specific Video track, or show globally across all videos."));
        styleSubtleButton(matchSelectedClipBtn);
        matchSelectedClipBtn.setTooltip(new Tooltip("Copy Start, Duration, and Target Video Track from the selected timeline clip."));

        HBox targetRow = new HBox(
                8,
                createMutedLabel("Show On:"), textTargetTrackBox,
                matchSelectedClipBtn
        );
        targetRow.setAlignment(Pos.CENTER_LEFT);

        stylePrimaryButton(addTextBtn);
        styleSubtleButton(updateTextBtn);
        styleSubtleButton(deleteTextBtn);

        HBox btnRow = new HBox(8, addTextBtn, updateTextBtn, deleteTextBtn);
        btnRow.setAlignment(Pos.CENTER_LEFT);

        TableColumn<TimelineClip, String> textCol = new TableColumn<>("Text");
        textCol.setCellValueFactory(new PropertyValueFactory<>("textContent"));
        textCol.setPrefWidth(130);

        TableColumn<TimelineClip, String> targetCol = new TableColumn<>("Target");
        targetCol.setCellValueFactory(cell -> {
            Integer tid = cell.getValue().getTargetTrackId();
            String label = tid == null ? "Global" : videoTrackNameMap.getOrDefault(tid, "Video #" + tid);
            return new SimpleStringProperty(label);
        });
        targetCol.setPrefWidth(72);

        TableColumn<TimelineClip, Number> startCol = new TableColumn<>("Start");
        startCol.setCellValueFactory(new PropertyValueFactory<>("startTime"));
        startCol.setPrefWidth(48);

        TableColumn<TimelineClip, Number> durCol = new TableColumn<>("Dur");
        durCol.setCellValueFactory(new PropertyValueFactory<>("duration"));
        durCol.setPrefWidth(45);

        TableColumn<TimelineClip, String> styleCol = new TableColumn<>("Style");
        styleCol.setCellValueFactory(new PropertyValueFactory<>("styleSummary"));
        styleCol.setPrefWidth(95);

        textClipsTable.getColumns().setAll(textCol, targetCol, startCol, durCol, styleCol);
        if (!textClipsTable.getStyleClass().contains("stealth-table")) {
            textClipsTable.getStyleClass().add("stealth-table");
        }
        textClipsTable.setItems(textItems);
        textClipsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        textClipsTable.setPlaceholder(new Label("No text overlays added yet."));

        textCoordsHintLabel.setStyle("-fx-text-fill: #9AA0AA; -fx-font-size: 11px;");
        textCoordsHintLabel.setWrapText(true);

        VBox box = new VBox(9, heading, hint, textInputField, timingRow, fontRow, bgPosRow, textCoordsHintLabel, targetRow, btnRow, textClipsTable);
        VBox.setVgrow(textClipsTable, Priority.ALWAYS);
        box.setMinHeight(0);
        box.setPadding(new Insets(14));
        return box;
    }

    private VBox buildFiltersDrawer() {
        Label heading = createHeading("Color & Filters");
        filterTargetClipLabel.setStyle("-fx-text-fill: #D4D8E0; -fx-font-size: 12px; -fx-font-weight: bold;");
        filterTargetClipLabel.setWrapText(true);

        Label presetHeading = createMutedLabel("Presets:");
        FlowPane presetPane = new FlowPane(7, 7);
        filterPresetButtons.clear();

        String[][] presets = {
                {"NONE", "Normal"},
                {"GRAYSCALE", "Grayscale"},
                {"BW_DRAMATIC", "B&W Dramatic"},
                {"WARM", "Warm"},
                {"COOL", "Cool"},
                {"VINTAGE", "Vintage"},
                {"VIVID", "Vivid"},
                {"SOFT_BLUR", "Soft Blur"}
        };

        for (String[] p : presets) {
            ToggleButton btn = new ToggleButton(p[1]);
            btn.setUserData(p[0]);
            btn.setToggleGroup(filterPresetGroup);
            filterPresetButtons.put(p[0], btn);
            presetPane.getChildren().add(btn);
        }
        filterPresetButtons.get("NONE").setSelected(true);
        filterPresetGroup.selectedToggleProperty().addListener((obs, o, n) -> updateFilterPresetStyles());
        updateFilterPresetStyles();

        VBox slidersCard = new VBox(
                10,
                buildSliderRow("Brightness", brightnessSlider, brightnessValueLabel),
                buildSliderRow("Contrast", contrastSlider, contrastValueLabel),
                buildSliderRow("Saturation", saturationSlider, saturationValueLabel),
                buildSliderRow("Blur", blurSlider, blurValueLabel)
        );
        slidersCard.setPadding(new Insets(12));
        slidersCard.setStyle(
                "-fx-background-color: #14171D; -fx-border-color: #262A34; " +
                        "-fx-border-radius: 10; -fx-background-radius: 10;"
        );

        brightnessSlider.valueProperty().addListener((obs, o, n) ->
                brightnessValueLabel.setText(String.format("%+d%%", (int) Math.round(n.doubleValue() * 100.0))));
        contrastSlider.valueProperty().addListener((obs, o, n) ->
                contrastValueLabel.setText(String.format("%d%%", (int) Math.round(n.doubleValue() * 100.0))));
        saturationSlider.valueProperty().addListener((obs, o, n) ->
                saturationValueLabel.setText(String.format("%d%%", (int) Math.round(n.doubleValue() * 100.0))));
        blurSlider.valueProperty().addListener((obs, o, n) ->
                blurValueLabel.setText(String.format(java.util.Locale.US, "%.1f", n.doubleValue())));

        stylePrimaryButton(applyFilterBtn);
        styleSubtleButton(resetFilterBtn);
        HBox btnRow = new HBox(8, applyFilterBtn, resetFilterBtn);
        btnRow.setAlignment(Pos.CENTER_LEFT);

        filterStatusLabel.setStyle("-fx-text-fill: #9AA0AA; -fx-font-size: 11.5px;");
        filterStatusLabel.setWrapText(true);

        VBox box = new VBox(
                11,
                heading,
                filterTargetClipLabel,
                presetHeading,
                presetPane,
                slidersCard,
                btnRow,
                filterStatusLabel
        );
        box.setMinHeight(0);
        box.setPadding(new Insets(14));
        return box;
    }

    private VBox buildSliderRow(String title, Slider slider, Label valueLbl) {
        Label nameLbl = createMutedLabel(title);
        nameLbl.setStyle("-fx-text-fill: #E5E7EB; -fx-font-size: 12px; -fx-font-weight: bold;");
        valueLbl.setStyle("-fx-text-fill: #FFFFFF; -fx-font-family: 'Consolas', monospace; -fx-font-size: 11.5px;");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(6, nameLbl, spacer, valueLbl);
        header.setAlignment(Pos.CENTER_LEFT);
        slider.setMaxWidth(Double.MAX_VALUE);
        return new VBox(4, header, slider);
    }

    private void updateFilterPresetStyles() {
        for (ToggleButton tb : filterPresetButtons.values()) {
            if (tb.isSelected()) {
                tb.setStyle(
                        "-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; " +
                                "-fx-font-weight: bold; -fx-font-size: 11.5px; " +
                                "-fx-background-radius: 14; -fx-padding: 5 12; -fx-cursor: hand;"
                );
            } else {
                tb.setStyle(
                        "-fx-background-color: #181B22; -fx-text-fill: #B8BFC9; " +
                                "-fx-border-color: #2D323D; -fx-border-radius: 14; " +
                                "-fx-background-radius: 14; -fx-font-size: 11.5px; " +
                                "-fx-padding: 5 12; -fx-cursor: hand;"
                );
            }
        }
    }

    public void applyPreviewVisualFilter(String preset, double brightness, double contrast, double saturation, double blur) {
        String p = preset == null ? "NONE" : preset.trim().toUpperCase(java.util.Locale.ROOT);
        boolean isDefault = "NONE".equals(p)
                && Math.abs(brightness) <= 0.005
                && Math.abs(contrast - 1.0) <= 0.005
                && Math.abs(saturation - 1.0) <= 0.005
                && blur <= 0.05;
        if (isDefault) {
            clearPreviewVisualFilter();
            return;
        }

        ColorAdjust ca = new ColorAdjust();
        ca.setBrightness(Math.max(-1.0, Math.min(1.0, brightness)));
        ca.setContrast(Math.max(-1.0, Math.min(1.0, contrast - 1.0)));
        ca.setSaturation(Math.max(-1.0, Math.min(1.0, saturation - 1.0)));
        if ("WARM".equals(p)) {
            ca.setHue(-0.04);
        } else if ("COOL".equals(p)) {
            ca.setHue(0.06);
        }

        Effect chain = ca;
        if ("VINTAGE".equals(p)) {
            SepiaTone sepia = new SepiaTone(0.55);
            sepia.setInput(chain);
            chain = sepia;
        }
        if (blur > 0.05) {
            GaussianBlur gb = new GaussianBlur(Math.min(24.0, blur * 2.2));
            gb.setInput(chain);
            chain = gb;
        }

        previewMediaView.setEffect(chain);
        previewImageView.setEffect(chain);
    }

    public void clearPreviewVisualFilter() {
        previewMediaView.setEffect(null);
        previewImageView.setEffect(null);
    }

    private VBox buildToolsDrawer() {
        Label heading = createHeading("FFmpeg Video Tools");

        editVideoSelector.setPromptText("Select a video to edit");
        editVideoSelector.setMaxWidth(Double.MAX_VALUE);
        editVideoInfoLabel.setTextFill(Color.LIGHTGRAY);
        editVideoInfoLabel.setWrapText(true);

        TabPane toolTabs = new TabPane();
        toolTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        // Tab 1: Trim
        trimStartField.setPrefWidth(80);
        trimDurationField.setPrefWidth(80);
        stylePrimaryButton(trimBtn);
        Label trimHint = createMutedLabel("Cuts a shorter clip from the selected video and saves it to Media.");
        trimHint.setWrapText(true);
        VBox trimTabContent = new VBox(
                10,
                trimHint,
                new HBox(10, createMutedLabel("Start at (s):"), trimStartField,
                        createMutedLabel("Keep length (s):"), trimDurationField),
                trimBtn
        );
        trimTabContent.setPadding(new Insets(12));
        trimTabContent.setStyle("-fx-background-color: #14171D; -fx-border-color: #262A34; -fx-border-width: 1 0 0 0;");

        // Tab 2: Crop
        cropWField.setPrefWidth(65);
        cropHField.setPrefWidth(65);
        cropXField.setPrefWidth(65);
        cropYField.setPrefWidth(65);
        for (Button b : List.of(cropHalfBtn, cropSquareBtn, crop169Btn, crop916Btn)) {
            styleSubtleButton(b);
        }
        stylePrimaryButton(cropBtn);
        HBox presetRow = new HBox(6, createMutedLabel("Presets:"), cropHalfBtn, cropSquareBtn, crop169Btn, crop916Btn);
        presetRow.setAlignment(Pos.CENTER_LEFT);
        GridPane cropGrid = new GridPane();
        cropGrid.setHgap(10);
        cropGrid.setVgap(8);
        cropGrid.add(createMutedLabel("Width:"), 0, 0);
        cropGrid.add(cropWField, 1, 0);
        cropGrid.add(createMutedLabel("Height:"), 2, 0);
        cropGrid.add(cropHField, 3, 0);
        cropGrid.add(createMutedLabel("Left X:"), 0, 1);
        cropGrid.add(cropXField, 1, 1);
        cropGrid.add(createMutedLabel("Top Y:"), 2, 1);
        cropGrid.add(cropYField, 3, 1);
        VBox cropTabContent = new VBox(8, presetRow, cropGrid, cropBtn);
        cropTabContent.setPadding(new Insets(10, 12, 12, 12));
        cropTabContent.setStyle("-fx-background-color: #14171D; -fx-border-color: #262A34; -fx-border-width: 1 0 0 0;");

        // Tab 3: Rotate
        rotateBox.getSelectionModel().selectFirst();
        rotateBox.setPrefWidth(110);
        stylePrimaryButton(rotateBtn);
        VBox rotateTabContent = new VBox(
                10,
                createMutedLabel("Rotate clockwise by degrees:"),
                new HBox(10, rotateBox, rotateBtn)
        );
        rotateTabContent.setPadding(new Insets(12));
        rotateTabContent.setStyle("-fx-background-color: #14171D; -fx-border-color: #262A34; -fx-border-width: 1 0 0 0;");

        // Tab 4: Speed
        speedBox.setEditable(true);
        speedBox.getSelectionModel().select("1.5");
        speedBox.setPrefWidth(110);
        stylePrimaryButton(speedBtn);
        Button s05 = new Button("0.5x");
        Button s15 = new Button("1.5x");
        Button s20 = new Button("2.0x");
        for (Button sb : List.of(s05, s15, s20)) {
            styleSubtleButton(sb);
        }
        s05.setOnAction(e -> speedBox.getEditor().setText("0.5"));
        s15.setOnAction(e -> speedBox.getEditor().setText("1.5"));
        s20.setOnAction(e -> speedBox.getEditor().setText("2.0"));
        VBox speedTabContent = new VBox(
                10,
                createMutedLabel("Speed multiplier (0.25 slow to 4.0 fast):"),
                new HBox(6, s05, s15, s20),
                new HBox(10, speedBox, speedBtn)
        );
        speedTabContent.setPadding(new Insets(12));
        speedTabContent.setStyle("-fx-background-color: #14171D; -fx-border-color: #262A34; -fx-border-width: 1 0 0 0;");

        // Tab 5: Merge
        editMergeSecondSelector.setPromptText("Second video to append");
        editMergeSecondSelector.setMaxWidth(Double.MAX_VALUE);
        stylePrimaryButton(mergeBtn);
        Label mergeHint = createMutedLabel("Joins the selected video + second video (auto-matches size, FPS & audio).");
        mergeHint.setWrapText(true);
        VBox mergeTabContent = new VBox(10, mergeHint, editMergeSecondSelector, mergeBtn);
        mergeTabContent.setPadding(new Insets(12));
        mergeTabContent.setStyle("-fx-background-color: #14171D; -fx-border-color: #262A34; -fx-border-width: 1 0 0 0;");

        toolTabs.getTabs().addAll(
                new Tab("Trim", trimTabContent),
                new Tab("Crop", cropTabContent),
                new Tab("Rotate", rotateTabContent),
                new Tab("Speed", speedTabContent),
                new Tab("Merge", mergeTabContent)
        );
        toolTabs.setMinHeight(232);
        toolTabs.setPrefHeight(238);

        editProgressBar.setMaxWidth(Double.MAX_VALUE);
        editProgressBar.setVisible(false);
        editProgressBar.setManaged(false);
        styleDangerButton(cancelEditBtn);
        cancelEditBtn.setVisible(false);
        cancelEditBtn.setManaged(false);
        HBox editProgressRow = new HBox(8, editProgressBar, cancelEditBtn);
        editProgressRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(editProgressBar, Priority.ALWAYS);
        editStatusLabel.setStyle("-fx-text-fill: #9AA0AA; -fx-font-size: 11.5px;");
        editStatusLabel.setWrapText(true);

        TableColumn<EditOperation, String> opCol = new TableColumn<>("Recent Edit");
        opCol.setCellValueFactory(new PropertyValueFactory<>("operationType"));
        opCol.setPrefWidth(120);

        TableColumn<EditOperation, String> paramCol = new TableColumn<>("Details");
        paramCol.setCellValueFactory(new PropertyValueFactory<>("parametersJson"));
        paramCol.setPrefWidth(240);

        editHistoryTable.getColumns().setAll(opCol, paramCol);
        if (!editHistoryTable.getStyleClass().contains("stealth-table")) {
            editHistoryTable.getStyleClass().add("stealth-table");
        }
        editHistoryTable.setItems(editOperations);
        editHistoryTable.setMinHeight(40);
        editHistoryTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        editHistoryTable.setPlaceholder(new Label("No edits yet."));

        VBox box = new VBox(
                9,
                heading,
                editVideoSelector,
                editVideoInfoLabel,
                toolTabs,
                editProgressRow,
                editStatusLabel,
                editHistoryTable
        );
        VBox.setVgrow(editHistoryTable, Priority.ALWAYS);
        box.setMinHeight(0);
        box.setPadding(new Insets(14));
        return box;
    }

    private VBox buildExportsDrawer(Project project) {
        Label heading = createHeading("Export Video");

        if (exportFilenameField.getText().isBlank()) {
            exportFilenameField.setText(project.getProjectName().replaceAll("\\s+", "_") + "_export");
        }
        if (exportFolderField.getText().isBlank()) {
            exportFolderField.setText(Path.of(project.getProjectPath(), "Exports").toAbsolutePath().toString());
        }
        exportFolderField.setPromptText("Choose destination folder...");
        exportFolderField.setTooltip(new Tooltip("Destination drive/folder where the exported video will be saved."));
        styleSubtleButton(browseExportFolderBtn);
        browseExportFolderBtn.setTooltip(new Tooltip("Browse and select any drive or folder to save the exported video."));

        exportFormatBox.setValue("MP4");
        exportResolutionBox.setValue("1280x720");
        exportFpsBox.setValue(30);

        exportFilenameField.setPrefWidth(210);
        exportFormatBox.setPrefWidth(90);
        exportResolutionBox.setPrefWidth(130);
        exportResolutionBox.setEditable(true);
        exportResolutionBox.setTooltip(new Tooltip("Pick a preset or enter custom WIDTHxHEIGHT (even numbers, e.g. 1080x1920)."));
        exportFpsBox.setPrefWidth(80);

        HBox row1 = new HBox(8, createMutedLabel("Name:"), exportFilenameField, createMutedLabel("Fmt:"), exportFormatBox);
        row1.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(exportFilenameField, Priority.ALWAYS);

        HBox folderRow = new HBox(8, createMutedLabel("Save To:"), exportFolderField, browseExportFolderBtn);
        folderRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(exportFolderField, Priority.ALWAYS);

        HBox row2 = new HBox(8, createMutedLabel("Size:"), exportResolutionBox, createMutedLabel("FPS:"), exportFpsBox);
        row2.setAlignment(Pos.CENTER_LEFT);

        stylePrimaryButton(startExportBtn);
        styleDangerButton(cancelExportBtn);
        cancelExportBtn.setVisible(false);
        cancelExportBtn.setManaged(false);
        styleSubtleButton(previewExportBtn);
        styleSubtleButton(openExportsFolderBtn);

        HBox btnRow = new HBox(8, startExportBtn, cancelExportBtn, previewExportBtn, openExportsFolderBtn);
        btnRow.setAlignment(Pos.CENTER_LEFT);

        exportProgressBar.setMaxWidth(Double.MAX_VALUE);
        exportProgressBar.setVisible(false);
        exportProgressBar.setManaged(false);
        exportStatusLabel.setStyle("-fx-text-fill: #9AA0AA; -fx-font-size: 11.5px;");
        exportStatusLabel.setWrapText(true);

        TableColumn<ExportHistory, String> fileCol = new TableColumn<>("Exported File");
        fileCol.setCellValueFactory(new PropertyValueFactory<>("outputFilename"));
        fileCol.setPrefWidth(190);

        TableColumn<ExportHistory, String> resCol = new TableColumn<>("Size");
        resCol.setCellValueFactory(new PropertyValueFactory<>("resolution"));
        resCol.setPrefWidth(85);

        TableColumn<ExportHistory, Integer> fpsCol = new TableColumn<>("FPS");
        fpsCol.setCellValueFactory(new PropertyValueFactory<>("frameRate"));
        fpsCol.setPrefWidth(50);

        TableColumn<ExportHistory, String> stCol = new TableColumn<>("Status");
        stCol.setCellValueFactory(new PropertyValueFactory<>("exportStatus"));
        stCol.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String status, boolean empty) {
                super.updateItem(status, empty);
                if (empty || status == null) {
                    setText(null);
                    setStyle("");
                    return;
                }
                setText(status);
                if ("COMPLETED".equalsIgnoreCase(status)) {
                    setStyle("-fx-text-fill: #68D391; -fx-font-weight: bold;");
                } else if ("FAILED".equalsIgnoreCase(status)) {
                    setStyle("-fx-text-fill: #FC8181; -fx-font-weight: bold;");
                } else if ("CANCELLED".equalsIgnoreCase(status)) {
                    setStyle("-fx-text-fill: #F6AD55; -fx-font-weight: bold;");
                } else {
                    setStyle("-fx-text-fill: #D4D8E0; -fx-font-weight: bold;");
                }
            }
        });
        stCol.setPrefWidth(95);

        exportTable.getColumns().setAll(fileCol, resCol, fpsCol, stCol);
        if (!exportTable.getStyleClass().contains("stealth-table")) {
            exportTable.getStyleClass().add("stealth-table");
        }
        exportTable.setItems(exportItems);
        exportTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        exportTable.setMinHeight(50);
        exportTable.setPlaceholder(new Label("No exports yet."));

        VBox box = new VBox(10, heading, row1, folderRow, row2, btnRow, exportProgressBar, exportStatusLabel, exportTable);
        VBox.setVgrow(exportTable, Priority.ALWAYS);
        box.setMinHeight(0);
        box.setPadding(new Insets(14));
        return box;
    }

    private VBox buildPreviewPane() {
        previewPlaceholderLabel.setStyle("-fx-text-fill: #8E95A2; -fx-font-size: 13.5px;");
        previewPlaceholderLabel.setWrapText(true);

        previewMediaView.setPreserveRatio(true);
        previewImageView.setPreserveRatio(true);
        previewImageView.setVisible(false);
        previewImageView.setManaged(false);
        previewMediaView.setVisible(false);
        previewMediaView.setManaged(false);

        textOverlayLayer.setPickOnBounds(false);
        textOverlayLayer.setManaged(true);

        draggableTextOverlay.setMouseTransparent(true);
        textResizeHandle.setStroke(Color.web("#0A0B0E"));
        textResizeHandle.setStrokeWidth(1.6);
        textResizeHandle.setCursor(Cursor.SE_RESIZE);
        Tooltip.install(textResizeHandle, new Tooltip("Drag diagonally to resize text size"));

        StackPane.setAlignment(draggableTextOverlay, Pos.CENTER);
        StackPane.setAlignment(textResizeHandle, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(textResizeHandle, new Insets(0, -5, -5, 0));

        draggableTextBox.getChildren().setAll(draggableTextOverlay, textResizeHandle);
        draggableTextBox.setVisible(false);
        draggableTextBox.setCursor(Cursor.MOVE);
        Tooltip.install(draggableTextBox, new Tooltip("Drag text to move • Drag bottom-right white handle (or mouse wheel) to resize"));
        setupDraggableTextOverlay();
        textOverlayLayer.getChildren().setAll(draggableTextBox);

        previewScreen = new StackPane(previewMediaView, previewImageView, previewPlaceholderLabel, textOverlayLayer) {
            @Override
            protected double computeMinWidth(double height) {
                return 160;
            }

            @Override
            protected double computeMinHeight(double width) {
                return 80;
            }

            @Override
            protected double computePrefHeight(double width) {
                return 260;
            }
        };
        previewScreen.setStyle(
                "-fx-background-color: #060709; -fx-background-radius: 10; " +
                        "-fx-border-color: #232730; -fx-border-radius: 10;"
        );

        previewMediaView.fitWidthProperty().bind(javafx.beans.binding.Bindings.max(1.0, previewScreen.widthProperty().subtract(16)));
        previewMediaView.fitHeightProperty().bind(javafx.beans.binding.Bindings.max(1.0, previewScreen.heightProperty().subtract(16)));
        previewImageView.fitWidthProperty().bind(javafx.beans.binding.Bindings.max(1.0, previewScreen.widthProperty().subtract(16)));
        previewImageView.fitHeightProperty().bind(javafx.beans.binding.Bindings.max(1.0, previewScreen.heightProperty().subtract(16)));

        previewScreen.widthProperty().addListener((obs, o, n) -> layoutDraggableTextOverlay());
        previewScreen.heightProperty().addListener((obs, o, n) -> layoutDraggableTextOverlay());
        previewMediaView.boundsInParentProperty().addListener((obs, o, n) -> layoutDraggableTextOverlay());
        previewImageView.boundsInParentProperty().addListener((obs, o, n) -> layoutDraggableTextOverlay());

        playPauseBtn.setDisable(true);
        playPauseBtn.setGraphic(WindowUtil.createPlayIcon(Color.web("#0A0B0E")));
        playPauseBtn.setGraphicTextGap(6);
        stylePrimaryButton(playPauseBtn);
        playPauseBtn.setMinWidth(78);

        seekSlider.setDisable(true);
        volumeSlider.setDisable(true);
        volumeSlider.setPrefWidth(92);

        HBox.setHgrow(seekSlider, Priority.ALWAYS);

        // Non-jittering fixed-width monospace timer pill
        timeLabel.setStyle(
                "-fx-background-color: #14171D; -fx-border-color: #2D323D; " +
                        "-fx-border-radius: 6; -fx-background-radius: 6; " +
                        "-fx-text-fill: #F3F4F6; -fx-font-family: 'Consolas', monospace; " +
                        "-fx-font-weight: bold; -fx-font-size: 11.5px; -fx-padding: 5 10;"
        );
        timeLabel.setMinWidth(148);
        timeLabel.setAlignment(Pos.CENTER);

        previewNowPlayingLabel.setStyle("-fx-text-fill: #B8BFC9; -fx-font-size: 12px; -fx-font-weight: bold;");

        previewTimelineBtn.setGraphic(WindowUtil.createPlayIcon(Color.web("#FFFFFF")));
        previewTimelineBtn.setGraphicTextGap(6);
        previewTimelineBtn.setStyle(
                "-fx-background-color: #242933; -fx-text-fill: #FFFFFF; " +
                        "-fx-border-color: #4A515E; -fx-border-radius: 8; -fx-background-radius: 8; " +
                        "-fx-font-weight: bold; -fx-padding: 6 12; -fx-cursor: hand;"
        );
        previewTimelineBtn.setTooltip(new Tooltip("Render and play your entire combined timeline right here"));

        HBox transportBar = new HBox(
                10,
                playPauseBtn,
                seekSlider,
                timeLabel,
                WindowUtil.createVolumeIcon(Color.web("#9AA0AA")),
                volumeSlider,
                previewTimelineBtn
        );
        transportBar.setAlignment(Pos.CENTER_LEFT);
        transportBar.setPadding(new Insets(8, 12, 8, 12));
        transportBar.setStyle(
                "-fx-background-color: #101216; -fx-background-radius: 10; " +
                        "-fx-border-color: #232730; -fx-border-radius: 10;"
        );

        previewProgressBar.setPrefWidth(160);
        previewProgressBar.setMaxHeight(10);
        previewProgressBar.setVisible(false);
        previewProgressBar.setManaged(false);
        styleDangerButton(cancelPreviewBtn);
        cancelPreviewBtn.setVisible(false);
        cancelPreviewBtn.setManaged(false);

        Region previewHeaderSpacer = new Region();
        HBox.setHgrow(previewHeaderSpacer, Priority.ALWAYS);
        HBox previewHeader = new HBox(10, previewNowPlayingLabel, previewHeaderSpacer, previewProgressBar, cancelPreviewBtn);
        previewHeader.setAlignment(Pos.CENTER_LEFT);

        Label tipBadge = new Label("i");
        tipBadge.setMinSize(18, 18);
        tipBadge.setPrefSize(18, 18);
        tipBadge.setAlignment(Pos.CENTER);
        tipBadge.setStyle(
                "-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; " +
                        "-fx-font-weight: bold; -fx-font-size: 11px; -fx-background-radius: 9;"
        );
        studioTipLabel.setStyle("-fx-text-fill: #D4D8E0; -fx-font-size: 11.5px;");
        HBox studioTipBar = new HBox(8, tipBadge, studioTipLabel);
        studioTipBar.setAlignment(Pos.CENTER_LEFT);
        studioTipBar.setPadding(new Insets(5, 10, 5, 10));
        studioTipBar.setStyle(
                "-fx-background-color: #13161D; -fx-border-color: #262C38; " +
                        "-fx-border-radius: 8; -fx-background-radius: 8;"
        );

        VBox previewPane = new VBox(7, previewHeader, previewScreen, transportBar, studioTipBar);
        VBox.setVgrow(previewScreen, Priority.ALWAYS);
        previewPane.setPadding(new Insets(10, 16, 8, 16));
        previewPane.setStyle("-fx-background-color: #0A0B0E;");
        return previewPane;
    }

    private void setupDraggableTextOverlay() {
        final double[] startSceneX = new double[1];
        final double[] startSceneY = new double[1];
        final double[] origLayoutX = new double[1];
        final double[] origLayoutY = new double[1];
        final boolean[] moved = new boolean[1];

        // 1. Drag body to reposition text anywhere on the frame
        draggableTextBox.setOnMousePressed(e -> {
            startSceneX[0] = e.getSceneX();
            startSceneY[0] = e.getSceneY();
            origLayoutX[0] = draggableTextBox.getLayoutX();
            origLayoutY[0] = draggableTextBox.getLayoutY();
            moved[0] = false;
            draggableTextBox.setCursor(Cursor.CLOSED_HAND);
            e.consume();
        });

        draggableTextBox.setOnMouseDragged(e -> {
            double dx = e.getSceneX() - startSceneX[0];
            double dy = e.getSceneY() - startSceneY[0];
            if (Math.abs(dx) > 2 || Math.abs(dy) > 2) {
                moved[0] = true;
            }
            Bounds frame = getActiveFrameBounds();
            double tw = draggableTextBox.getWidth();
            double th = draggableTextBox.getHeight();

            double nextX = Math.max(frame.getMinX() + 4, Math.min(origLayoutX[0] + dx, frame.getMaxX() - tw - 4));
            double nextY = Math.max(frame.getMinY() + 4, Math.min(origLayoutY[0] + dy, frame.getMaxY() - th - 4));
            draggableTextBox.relocate(nextX, nextY);

            double centerX = nextX + tw / 2.0;
            double centerY = nextY + th / 2.0;
            overlayNormX = clampNormalized((centerX - frame.getMinX()) / Math.max(1.0, frame.getWidth()));
            overlayNormY = clampNormalized((centerY - frame.getMinY()) / Math.max(1.0, frame.getHeight()));
            updateCoordsHint();
            e.consume();
        });

        draggableTextBox.setOnMouseReleased(e -> {
            draggableTextBox.setCursor(Cursor.MOVE);
            if (moved[0] && onTextOverlayTransformed != null) {
                onTextOverlayTransformed.onTransform(overlayNormX, overlayNormY, overlayFontSize, true);
            }
            e.consume();
        });

        // 2. Drag bottom-right corner handle diagonally to resize font size live!
        final double[] resizeStartX = new double[1];
        final double[] resizeStartY = new double[1];
        final int[] origFontSize = new int[1];
        final boolean[] resized = new boolean[1];

        textResizeHandle.setOnMousePressed(e -> {
            resizeStartX[0] = e.getSceneX();
            resizeStartY[0] = e.getSceneY();
            origFontSize[0] = overlayFontSize;
            resized[0] = false;
            e.consume();
        });

        textResizeHandle.setOnMouseDragged(e -> {
            double dx = e.getSceneX() - resizeStartX[0];
            double dy = e.getSceneY() - resizeStartY[0];
            double delta = (dx * 0.55) + (dy * 0.85);
            if (Math.abs(delta) > 2) {
                resized[0] = true;
            }
            int nextSize = Math.max(12, Math.min(160, (int) Math.round(origFontSize[0] + delta * 0.6)));
            if (nextSize != overlayFontSize) {
                overlayFontSize = nextSize;
                updateCoordsHint();
                layoutDraggableTextOverlay();
            }
            e.consume();
        });

        textResizeHandle.setOnMouseReleased(e -> {
            if (resized[0] && onTextOverlayTransformed != null) {
                onTextOverlayTransformed.onTransform(overlayNormX, overlayNormY, overlayFontSize, false);
            }
            e.consume();
        });

        // 3. Mouse wheel on the text box also adjusts font size smoothly
        draggableTextBox.setOnScroll(e -> {
            int step = e.getDeltaY() > 0 ? 3 : -3;
            int nextSize = Math.max(12, Math.min(160, overlayFontSize + step));
            if (nextSize != overlayFontSize) {
                overlayFontSize = nextSize;
                updateCoordsHint();
                layoutDraggableTextOverlay();
                if (onTextOverlayTransformed != null) {
                    onTextOverlayTransformed.onTransform(overlayNormX, overlayNormY, overlayFontSize, false);
                }
            }
            e.consume();
        });
    }

    private Bounds getActiveFrameBounds() {
        if (previewImageView.isVisible() && previewImageView.getImage() != null) {
            Bounds b = previewImageView.getBoundsInParent();
            if (b.getWidth() > 20 && b.getHeight() > 20) return b;
        }
        if (previewMediaView.isVisible() && previewMediaView.getMediaPlayer() != null) {
            Bounds b = previewMediaView.getBoundsInParent();
            if (b.getWidth() > 20 && b.getHeight() > 20) return b;
        }
        double w = previewScreen != null ? Math.max(160, previewScreen.getWidth() - 16) : 640;
        double h = previewScreen != null ? Math.max(90, previewScreen.getHeight() - 16) : 360;
        return new BoundingBox(8, 8, w, h);
    }

    public void showLiveTextOverlay(
            String text,
            int fontSize,
            String fontFamily,
            String hexColor,
            boolean bgEnabled,
            String bgHexColor,
            double normX,
            double normY) {
        if (text == null || text.isBlank()) {
            draggableTextBox.setVisible(false);
            return;
        }
        this.overlayFontSize = Math.max(12, Math.min(160, fontSize > 0 ? fontSize : TimelineClip.DEFAULT_FONT_SIZE));
        this.overlayFontFamily = (fontFamily == null || fontFamily.isBlank()) ? TimelineClip.DEFAULT_FONT_FAMILY : fontFamily;
        this.overlayHexColor = (hexColor == null || hexColor.isBlank()) ? TimelineClip.DEFAULT_TEXT_COLOR : hexColor;
        this.overlayBgEnabled = bgEnabled;
        this.overlayBgHexColor = (bgHexColor == null || bgHexColor.isBlank()) ? TimelineClip.DEFAULT_TEXT_BG_COLOR : bgHexColor;
        this.overlayNormX = clampNormalized(normX);
        this.overlayNormY = clampNormalized(normY);

        draggableTextOverlay.setText(text.trim());
        draggableTextBox.setVisible(true);
        updateCoordsHint();
        layoutDraggableTextOverlay();
    }

    public void hideLiveTextOverlay() {
        draggableTextBox.setVisible(false);
    }

    public void setOnTextOverlayTransformed(TextTransformHandler callback) {
        this.onTextOverlayTransformed = callback;
    }

    public double getOverlayNormX() { return overlayNormX; }
    public double getOverlayNormY() { return overlayNormY; }
    public int getOverlayFontSize() { return overlayFontSize; }

    public void setOverlayNormalizedCoords(double nx, double ny) {
        this.overlayNormX = clampNormalized(nx);
        this.overlayNormY = clampNormalized(ny);
        updateCoordsHint();
        layoutDraggableTextOverlay();
    }

    private void layoutDraggableTextOverlay() {
        if (!draggableTextBox.isVisible() || previewScreen == null) {
            return;
        }
        Bounds frame = getActiveFrameBounds();
        double scaledFont = Math.max(10.0, overlayFontSize * (frame.getHeight() / 720.0));
        String fxFontCss = resolveJavaFxFontCss(overlayFontFamily);
        String bgCss = overlayBgEnabled
                ? "-fx-background-color: " + hexToRgbaCss(overlayBgHexColor, 0.60) + "; -fx-background-radius: 5;"
                : "-fx-background-color: transparent;";

        draggableTextOverlay.setStyle(String.format(
                java.util.Locale.US,
                "%s -fx-font-size: %.1fpx; -fx-text-fill: %s; -fx-padding: 4 8 4 8;",
                fxFontCss, scaledFont, overlayHexColor
        ));

        if (!overlayBgEnabled) {
            DropShadow ds = new DropShadow();
            ds.setColor(Color.rgb(0, 0, 0, 0.80));
            ds.setRadius(4.0);
            ds.setOffsetX(1.5);
            ds.setOffsetY(1.5);
            draggableTextOverlay.setEffect(ds);
        } else {
            draggableTextOverlay.setEffect(null);
        }

        draggableTextBox.setStyle(
                bgCss + " -fx-border-color: rgba(255, 255, 255, 0.72); -fx-border-style: segments(5, 4); " +
                        "-fx-border-width: 1.1; -fx-border-radius: 5;"
        );

        draggableTextBox.applyCss();
        draggableTextBox.autosize();

        double tw = draggableTextBox.prefWidth(-1);
        double th = draggableTextBox.prefHeight(-1);
        double cx = frame.getMinX() + overlayNormX * frame.getWidth();
        double cy = frame.getMinY() + overlayNormY * frame.getHeight();

        double left = Math.max(frame.getMinX() + 4, Math.min(cx - tw / 2.0, frame.getMaxX() - tw - 4));
        double top = Math.max(frame.getMinY() + 4, Math.min(cy - th / 2.0, frame.getMaxY() - th - 4));
        draggableTextBox.relocate(left, top);
    }

    private String resolveJavaFxFontCss(String fontStyle) {
        String key = fontStyle == null ? "" : fontStyle.trim().toLowerCase(java.util.Locale.ROOT);
        return switch (key) {
            case "arial" -> "-fx-font-family: 'Arial'; -fx-font-weight: normal; -fx-font-style: normal;";
            case "arial italic" -> "-fx-font-family: 'Arial'; -fx-font-weight: normal; -fx-font-style: italic;";
            case "impact" -> "-fx-font-family: 'Impact'; -fx-font-weight: bold; -fx-font-style: normal;";
            case "georgia" -> "-fx-font-family: 'Georgia'; -fx-font-weight: bold; -fx-font-style: normal;";
            case "times new roman" -> "-fx-font-family: 'Times New Roman'; -fx-font-weight: bold; -fx-font-style: normal;";
            case "segoe ui" -> "-fx-font-family: 'Segoe UI'; -fx-font-weight: bold; -fx-font-style: normal;";
            case "trebuchet ms" -> "-fx-font-family: 'Trebuchet MS'; -fx-font-weight: bold; -fx-font-style: normal;";
            case "consolas" -> "-fx-font-family: 'Consolas'; -fx-font-weight: bold; -fx-font-style: normal;";
            case "ink free" -> "-fx-font-family: 'Ink Free'; -fx-font-weight: normal; -fx-font-style: normal;";
            case "comic sans ms" -> "-fx-font-family: 'Comic Sans MS'; -fx-font-weight: bold; -fx-font-style: normal;";
            default -> "-fx-font-family: 'Arial'; -fx-font-weight: bold; -fx-font-style: normal;";
        };
    }

    private String hexToRgbaCss(String hex, double alpha) {
        try {
            Color c = Color.web(hex);
            return String.format(
                    java.util.Locale.US,
                    "rgba(%d, %d, %d, %.2f)",
                    (int) Math.round(c.getRed() * 255),
                    (int) Math.round(c.getGreen() * 255),
                    (int) Math.round(c.getBlue() * 255),
                    alpha
            );
        } catch (Exception e) {
            return "rgba(0, 0, 0, 0.60)";
        }
    }

    private void updateCoordsHint() {
        textCoordsHintLabel.setText(String.format(
                java.util.Locale.US,
                "Drag text to move • Drag corner dot to resize • Size: %dpx • X: %d%%, Y: %d%%",
                overlayFontSize,
                Math.round(overlayNormX * 100.0),
                Math.round(overlayNormY * 100.0)
        ));
    }

    private double clampNormalized(double val) {
        if (!Double.isFinite(val)) return 0.5;
        return Math.round(Math.max(0.04, Math.min(0.96, val)) * 1000.0) / 1000.0;
    }

    private Label createHeading(String text) {
        Label label = new Label(text);
        label.setStyle("-fx-font-size: 16.5px; -fx-font-weight: bold; -fx-text-fill: #FFFFFF;");
        return label;
    }

    private Label createMutedLabel(String text) {
        Label label = new Label(text);
        label.setStyle("-fx-text-fill: #9AA0AA; -fx-font-size: 12px;");
        return label;
    }

    private void stylePrimaryButton(Button btn) {
        btn.setStyle(
                "-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; " +
                        "-fx-font-weight: bold; -fx-padding: 6 14; " +
                        "-fx-background-radius: 8; -fx-cursor: hand;"
        );
    }

    private void styleSubtleButton(Button btn) {
        btn.setStyle(
                "-fx-background-color: #181B22; -fx-text-fill: #E5E7EB; " +
                        "-fx-border-color: #303642; -fx-border-radius: 8; " +
                        "-fx-background-radius: 8; -fx-padding: 6 12; -fx-cursor: hand;"
        );
    }

    private void styleDangerButton(Button btn) {
        btn.setStyle(
                "-fx-background-color: #2A1417; -fx-text-fill: #FCA5A5; " +
                        "-fx-border-color: #5C262E; -fx-border-radius: 8; " +
                        "-fx-background-radius: 8; -fx-font-weight: bold; " +
                        "-fx-padding: 5 12; -fx-cursor: hand;"
        );
    }

    public void setTimelineContent(Node timelineRoot) {
        timelineHost.setCenter(timelineRoot);
    }

    public void showVideoPreview(MediaPlayer player, String title) {
        previewImageView.setImage(null);
        previewImageView.setVisible(false);
        previewImageView.setManaged(false);

        previewPlaceholderLabel.setVisible(false);
        previewPlaceholderLabel.setManaged(false);

        previewMediaView.setMediaPlayer(player);
        previewMediaView.setVisible(true);
        previewMediaView.setManaged(true);

        previewNowPlayingLabel.setText("Previewing Video: " + title);
        playPauseBtn.setDisable(false);
        seekSlider.setDisable(false);
        volumeSlider.setDisable(false);
    }

    public void showAudioPreview(MediaPlayer player, String title) {
        previewImageView.setImage(null);
        previewImageView.setVisible(false);
        previewImageView.setManaged(false);

        previewMediaView.setMediaPlayer(player);
        previewMediaView.setVisible(false);
        previewMediaView.setManaged(false);

        previewPlaceholderLabel.setText("🎵 Playing Audio: " + title);
        previewPlaceholderLabel.setVisible(true);
        previewPlaceholderLabel.setManaged(true);

        previewNowPlayingLabel.setText("Previewing Audio: " + title);
        playPauseBtn.setDisable(false);
        seekSlider.setDisable(false);
        volumeSlider.setDisable(false);
    }

    public void showImagePreview(Image image, String title) {
        previewMediaView.setMediaPlayer(null);
        previewMediaView.setVisible(false);
        previewMediaView.setManaged(false);

        previewPlaceholderLabel.setVisible(false);
        previewPlaceholderLabel.setManaged(false);

        previewImageView.setImage(image);
        previewImageView.setVisible(true);
        previewImageView.setManaged(true);

        previewNowPlayingLabel.setText("Viewing Image: " + title);
        playPauseBtn.setDisable(true);
        setPlayerPlaying(false);
        seekSlider.setDisable(true);
        seekSlider.setValue(0);
        timeLabel.setText("00:00.00 / 00:00.00");
        volumeSlider.setDisable(true);
    }

    public void setPlayerProgress(double current, double total) {
        if (!seekSlider.isValueChanging()) {
            seekSlider.setValue(current);
        }
        timeLabel.setText(formatTime(current) + " / " + formatTime(total));
    }

    public void setPlayerPlaying(boolean playing) {
        playPauseBtn.setText(playing ? "Pause" : "Play");
        playPauseBtn.setGraphic(playing
                ? WindowUtil.createPauseIcon(Color.web("#0A0B0E"))
                : WindowUtil.createPlayIcon(Color.web("#0A0B0E")));
    }

    private String formatTime(double seconds) {
        if (!Double.isFinite(seconds) || seconds < 0) seconds = 0;
        int totalCentis = (int) Math.round(seconds * 100.0);
        int m = totalCentis / 6000;
        int s = (totalCentis / 100) % 60;
        int cs = totalCentis % 100;
        return String.format("%02d:%02d.%02d", m, s, cs);
    }

    // Getters for Controller binding
    public Button getBackToProjectsButton() { return backToProjectsButton; }
    public Button getUndoButton() { return undoButton; }
    public Button getRedoButton() { return redoButton; }
    public Button getQuickTipsButton() { return quickTipsButton; }
    public Button getOpenFolderButton() { return openFolderButton; }
    public Button getTopExportButton() { return topExportButton; }

    public void setStudioTip(String tip) {
        if (tip != null && !tip.isBlank()) {
            studioTipLabel.setText(tip);
        }
    }

    public void updateUndoRedoState(boolean canUndo, String undoDesc, boolean canRedo, String redoDesc) {
        undoButton.setDisable(!canUndo);
        redoButton.setDisable(!canRedo);
        undoButton.setTooltip(new Tooltip(
                canUndo && undoDesc != null
                        ? "Undo: " + undoDesc + " (Ctrl+Z)"
                        : "Nothing to undo (Ctrl+Z)"
        ));
        redoButton.setTooltip(new Tooltip(
                canRedo && redoDesc != null
                        ? "Redo: " + redoDesc + " (Ctrl+Y)"
                        : "Nothing to redo (Ctrl+Y)"
        ));
    }
    public ToggleButton getMediaTabBtn() { return mediaTabBtn; }
    public ToggleButton getTextTabBtn() { return textTabBtn; }
    public ToggleButton getFiltersTabBtn() { return filtersTabBtn; }
    public ToggleButton getToolsTabBtn() { return toolsTabBtn; }
    public ToggleButton getExportsTabBtn() { return exportsTabBtn; }

    public java.util.Map<String, ToggleButton> getFilterPresetButtons() { return filterPresetButtons; }
    public Slider getBrightnessSlider() { return brightnessSlider; }
    public Slider getContrastSlider() { return contrastSlider; }
    public Slider getSaturationSlider() { return saturationSlider; }
    public Slider getBlurSlider() { return blurSlider; }
    public Button getApplyFilterBtn() { return applyFilterBtn; }
    public Button getResetFilterBtn() { return resetFilterBtn; }
    public String getActiveFilterPreset() { return activeFilterPreset; }
    public void setActiveFilterPreset(String preset) {
        this.activeFilterPreset = TimelineClip.normalizeFilterPreset(preset);
        ToggleButton btn = filterPresetButtons.get(this.activeFilterPreset);
        if (btn != null) {
            btn.setSelected(true);
        } else {
            filterPresetGroup.selectToggle(null);
        }
        updateFilterPresetStyles();
    }
    public void setFilterTargetLabel(String text, boolean enabled) {
        filterTargetClipLabel.setText(text);
        brightnessSlider.setDisable(!enabled);
        contrastSlider.setDisable(!enabled);
        saturationSlider.setDisable(!enabled);
        blurSlider.setDisable(!enabled);
        applyFilterBtn.setDisable(!enabled);
        resetFilterBtn.setDisable(!enabled);
        for (ToggleButton b : filterPresetButtons.values()) {
            b.setDisable(!enabled);
        }
    }
    public void setFilterStatus(String msg) {
        filterStatusLabel.setText(msg);
    }

    public void setMediaCallbacks(
            java.util.function.Consumer<MediaFile> onSelect,
            java.util.function.Consumer<MediaFile> onAddToTimeline) {
        this.onMediaSelectAction = onSelect;
        this.onMediaAddAction = onAddToTimeline;
    }

    public void renderMediaCards(List<MediaFile> list) {
        mediaCardsPane.getChildren().clear();

        if (list.isEmpty()) {
            Label empty = new Label("No matching media. Click '+ Import Media' to add files.");
            empty.setTextFill(Color.LIGHTGRAY);
            empty.setPadding(new Insets(16));
            mediaCardsPane.getChildren().add(empty);
            return;
        }

        for (MediaFile media : list) {
            mediaCardsPane.getChildren().add(createMediaCard(media));
        }
    }

    private VBox createMediaCard(MediaFile media) {
        boolean isSelected = selectedMedia != null && selectedMedia.getMediaId() == media.getMediaId();

        StackPane thumbBox = new StackPane();
        thumbBox.setPrefSize(192, 96);
        thumbBox.setMinSize(192, 96);
        thumbBox.setMaxSize(192, 96);
        thumbBox.setStyle("-fx-background-color: #0B0C10; -fx-background-radius: 6;");

        Path thumbPath = currentProject != null
                ? Path.of(currentProject.getProjectPath(), "ProjectData", "Thumbnails",
                media.getMediaId() + "_thumbnail.jpg")
                : null;

        if (thumbPath != null && Files.exists(thumbPath)) {
            ImageView iv = new ImageView(new Image(thumbPath.toUri().toString(), 192, 96, true, true, true));
            iv.setFitWidth(192);
            iv.setFitHeight(96);
            iv.setPreserveRatio(true);
            thumbBox.getChildren().add(iv);
        } else if ("IMAGE".equalsIgnoreCase(media.getMediaType())) {
            ImageView iv = new ImageView(new Image(Path.of(media.getFilePath()).toUri().toString(), 192, 96, true, true, true));
            iv.setFitWidth(192);
            iv.setFitHeight(96);
            iv.setPreserveRatio(true);
            thumbBox.getChildren().add(iv);
        } else {
            String badgeText = "AUDIO".equalsIgnoreCase(media.getMediaType()) ? "🎵 AUDIO" : "🎬 VIDEO";
            Label placeholder = new Label(badgeText);
            placeholder.setStyle("-fx-text-fill: #90CDF4; -fx-font-weight: bold; -fx-font-size: 13px;");
            thumbBox.getChildren().add(placeholder);
        }

        String cornerText = "IMAGE".equalsIgnoreCase(media.getMediaType())
                ? "IMG"
                : media.getFormattedDuration();
        Label cornerBadge = new Label(cornerText);
        cornerBadge.setStyle(
                "-fx-background-color: rgba(0,0,0,0.75); -fx-text-fill: white; " +
                        "-fx-font-size: 10px; -fx-padding: 2 5; -fx-background-radius: 4;"
        );
        StackPane.setAlignment(cornerBadge, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(cornerBadge, new Insets(4));
        thumbBox.getChildren().add(cornerBadge);

        Label nameLbl = new Label(media.getOriginalFilename());
        nameLbl.setStyle("-fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: 12px;");
        nameLbl.setMaxWidth(192);
        Tooltip.install(nameLbl, new Tooltip(media.getOriginalFilename()));

        Label metaLbl = new Label(media.getMediaType() + " • " + media.getFormattedSize());
        metaLbl.setStyle("-fx-text-fill: #A0AEC0; -fx-font-size: 10px;");

        Button addBtn = new Button("+ Timeline");
        addBtn.setStyle("-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; -fx-font-weight: bold; -fx-font-size: 11px; -fx-padding: 3 9; -fx-background-radius: 6; -fx-cursor: hand;");
        addBtn.setOnAction(e -> {
            e.consume();
            selectedMedia = media;
            if (onMediaAddAction != null) onMediaAddAction.accept(media);
        });

        HBox footer = new HBox(6, metaLbl, new Region(), addBtn);
        HBox.setHgrow(footer.getChildren().get(1), Priority.ALWAYS);
        footer.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(5, thumbBox, nameLbl, footer);
        card.setPrefWidth(206);
        card.setPadding(new Insets(8));
        card.setStyle(isSelected
                ? "-fx-background-color: #1D212B; -fx-background-radius: 10; -fx-border-color: #FFFFFF; -fx-border-width: 1.5; -fx-border-radius: 10; -fx-cursor: hand;"
                : "-fx-background-color: #15181F; -fx-background-radius: 10; -fx-border-color: #262A34; -fx-border-width: 1; -fx-border-radius: 10; -fx-cursor: hand;");

        card.setOnMouseClicked(e -> {
            selectedMedia = media;
            if (onMediaSelectAction != null) onMediaSelectAction.accept(media);
            if (e.getClickCount() == 2 && onMediaAddAction != null) {
                onMediaAddAction.accept(media);
            }
        });

        card.setOnDragDetected(e -> {
            selectedMedia = media;
            Dragboard db = card.startDragAndDrop(TransferMode.COPY);
            ClipboardContent content = new ClipboardContent();
            content.putString(TimelineView.MEDIA_DRAG_PREFIX + media.getMediaId() + ":" + media.getMediaType());
            db.setContent(content);
            try {
                db.setDragView(card.snapshot(null, null), e.getX(), e.getY());
            } catch (Exception ignored) {
            }
            e.consume();
        });

        return card;
    }

    public MediaFile getSelectedMedia() { return selectedMedia; }
    public ToggleButton getFilterAllBtn() { return filterAllBtn; }
    public ToggleButton getFilterVideoBtn() { return filterVideoBtn; }
    public ToggleButton getFilterImageBtn() { return filterImageBtn; }
    public ToggleButton getFilterAudioBtn() { return filterAudioBtn; }
    public ToggleGroup getMediaFilterGroup() { return mediaFilterGroup; }
    public TextField getMediaSearchField() { return mediaSearchField; }
    public Button getImportMediaBtn() { return importMediaBtn; }
    public Button getRemoveMediaBtn() { return removeMediaBtn; }
    public void setMediaImporting(boolean busy, double progress, String msg) {
        mediaProgressBar.setVisible(busy);
        mediaProgressBar.setProgress(progress);
        mediaStatusLabel.setText(msg);
        importMediaBtn.setDisable(busy);
        removeMediaBtn.setDisable(busy);
    }

    public TextField getTextInputField() { return textInputField; }
    public TextField getTextStartField() { return textStartField; }
    public TextField getTextDurationField() { return textDurationField; }
    public ComboBox<String> getTextFontFamilyBox() { return textFontFamilyBox; }
    public ComboBox<Integer> getTextFontSizeBox() { return textFontSizeBox; }
    public ColorPicker getTextColorPicker() { return textColorPicker; }
    public CheckBox getTextBgCheckBox() { return textBgCheckBox; }
    public ColorPicker getTextBgColorPicker() { return textBgColorPicker; }
    public ComboBox<String> getTextPositionBox() { return textPositionBox; }
    public ComboBox<TextTargetOption> getTextTargetTrackBox() { return textTargetTrackBox; }
    public Button getMatchSelectedClipBtn() { return matchSelectedClipBtn; }
    public void setVideoTrackTargets(List<Track> videoTracks) {
        TextTargetOption prev = textTargetTrackBox.getValue();
        Integer prevId = prev != null ? prev.trackId() : null;

        videoTrackNameMap.clear();
        ObservableList<TextTargetOption> options = FXCollections.observableArrayList();
        TextTargetOption globalOpt = new TextTargetOption(null, "All Videos (Global)");
        options.add(globalOpt);
        TextTargetOption toSelect = globalOpt;

        for (Track t : videoTracks) {
            videoTrackNameMap.put(t.getTrackId(), t.getTrackName());
            TextTargetOption opt = new TextTargetOption(t.getTrackId(), t.getTrackName() + " Only");
            options.add(opt);
            if (prevId != null && prevId.equals(t.getTrackId())) {
                toSelect = opt;
            }
        }

        textTargetTrackBox.setItems(options);
        textTargetTrackBox.setValue(toSelect);
        textClipsTable.refresh();
    }
    public void selectTextTargetTrack(Integer targetTrackId) {
        for (TextTargetOption opt : textTargetTrackBox.getItems()) {
            if (java.util.Objects.equals(opt.trackId(), targetTrackId)) {
                textTargetTrackBox.setValue(opt);
                return;
            }
        }
        if (!textTargetTrackBox.getItems().isEmpty()) {
            textTargetTrackBox.getSelectionModel().selectFirst();
        }
    }
    public Button getAddTextBtn() { return addTextBtn; }
    public Button getUpdateTextBtn() { return updateTextBtn; }
    public Button getDeleteTextBtn() { return deleteTextBtn; }
    public TableView<TimelineClip> getTextClipsTable() { return textClipsTable; }
    public void setTextItems(List<TimelineClip> list) { textItems.setAll(list); }

    public ComboBox<MediaFile> getEditVideoSelector() { return editVideoSelector; }
    public ComboBox<MediaFile> getEditMergeSecondSelector() { return editMergeSecondSelector; }
    public void setEditVideos(List<MediaFile> videos) {
        editVideoSelector.setItems(FXCollections.observableArrayList(videos));
        editMergeSecondSelector.setItems(FXCollections.observableArrayList(videos));
        if (!videos.isEmpty()) {
            if (editVideoSelector.getValue() == null) editVideoSelector.getSelectionModel().selectFirst();
            if (editMergeSecondSelector.getValue() == null) editMergeSecondSelector.getSelectionModel().selectLast();
        }
    }
    public void setEditVideoInfo(String info) { editVideoInfoLabel.setText(info); }
    public TextField getTrimStartField() { return trimStartField; }
    public TextField getTrimDurationField() { return trimDurationField; }
    public Button getTrimBtn() { return trimBtn; }
    public TextField getCropWField() { return cropWField; }
    public TextField getCropHField() { return cropHField; }
    public TextField getCropXField() { return cropXField; }
    public TextField getCropYField() { return cropYField; }
    public Button getCropHalfBtn() { return cropHalfBtn; }
    public Button getCropSquareBtn() { return cropSquareBtn; }
    public Button getCrop169Btn() { return crop169Btn; }
    public Button getCrop916Btn() { return crop916Btn; }
    public Button getCropBtn() { return cropBtn; }
    public ComboBox<Integer> getRotateBox() { return rotateBox; }
    public Button getRotateBtn() { return rotateBtn; }
    public ComboBox<String> getSpeedBox() { return speedBox; }
    public Button getSpeedBtn() { return speedBtn; }
    public Button getMergeBtn() { return mergeBtn; }
    public Button getCancelEditBtn() { return cancelEditBtn; }
    public void setEditProcessing(boolean busy, String msg) {
        setEditProcessing(busy, busy ? ProgressIndicator.INDETERMINATE_PROGRESS : 0.0, msg);
    }
    public void setEditProcessing(boolean busy, double progress, String msg) {
        editProgressBar.setVisible(busy);
        editProgressBar.setManaged(busy);
        editProgressBar.setProgress(busy ? progress : 0);
        cancelEditBtn.setVisible(busy);
        cancelEditBtn.setManaged(busy);
        editStatusLabel.setText(msg);
        trimBtn.setDisable(busy);
        cropBtn.setDisable(busy);
        rotateBtn.setDisable(busy);
        speedBtn.setDisable(busy);
        mergeBtn.setDisable(busy);
    }
    public void setEditOperations(List<EditOperation> ops) { editOperations.setAll(ops); }

    public TextField getExportFilenameField() { return exportFilenameField; }
    public TextField getExportFolderField() { return exportFolderField; }
    public Button getBrowseExportFolderBtn() { return browseExportFolderBtn; }
    public ComboBox<String> getExportFormatBox() { return exportFormatBox; }
    public ComboBox<String> getExportResolutionBox() { return exportResolutionBox; }
    public ComboBox<Integer> getExportFpsBox() { return exportFpsBox; }
    public Button getStartExportBtn() { return startExportBtn; }
    public Button getCancelExportBtn() { return cancelExportBtn; }
    public Button getPreviewExportBtn() { return previewExportBtn; }
    public Button getOpenExportsFolderBtn() { return openExportsFolderBtn; }
    public TableView<ExportHistory> getExportTable() { return exportTable; }
    public void setExportItems(List<ExportHistory> list) { exportItems.setAll(list); }
    public void setExporting(boolean busy, String msg) {
        setExporting(busy, busy ? ProgressIndicator.INDETERMINATE_PROGRESS : 0.0, msg);
    }
    public void setExporting(boolean busy, double progress, String msg) {
        exportProgressBar.setVisible(busy);
        exportProgressBar.setManaged(busy);
        exportProgressBar.setProgress(busy ? progress : 0);
        cancelExportBtn.setVisible(busy);
        cancelExportBtn.setManaged(busy);
        exportStatusLabel.setText(msg);
        startExportBtn.setDisable(busy);
        previewExportBtn.setDisable(busy);
        browseExportFolderBtn.setDisable(busy);
    }

    public Button getPlayPauseBtn() { return playPauseBtn; }
    public Button getPreviewTimelineBtn() { return previewTimelineBtn; }
    public Button getCancelPreviewBtn() { return cancelPreviewBtn; }
    public void setPreviewStatus(String text, boolean busy) {
        setPreviewRendering(busy, busy ? ProgressIndicator.INDETERMINATE_PROGRESS : 0.0, text);
    }
    public void setPreviewRendering(boolean busy, double progress, String text) {
        previewNowPlayingLabel.setText(text);
        previewTimelineBtn.setDisable(busy);
        previewProgressBar.setVisible(busy);
        previewProgressBar.setManaged(busy);
        previewProgressBar.setProgress(busy ? progress : 0);
        cancelPreviewBtn.setVisible(busy);
        cancelPreviewBtn.setManaged(busy);
    }
    public Slider getSeekSlider() { return seekSlider; }
    public Slider getVolumeSlider() { return volumeSlider; }
    public MediaView getPreviewMediaView() { return previewMediaView; }
}
