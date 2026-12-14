package com.clipcraft.view;

import com.clipcraft.model.User;
import com.clipcraft.util.WindowUtil;

import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.stage.Stage;

public class SettingsView {

    private final ComboBox<String> formatBox = new ComboBox<>(
            FXCollections.observableArrayList("MP4", "MOV", "MKV")
    );
    private final ComboBox<String> resolutionBox = new ComboBox<>(
            FXCollections.observableArrayList("1920x1080", "1280x720", "854x480")
    );
    private final ComboBox<Integer> fpsBox = new ComboBox<>(
            FXCollections.observableArrayList(24, 30, 60)
    );
    private final TextField imageDurationField = new TextField("5.0");
    private final TextField ffmpegPathField = new TextField("ffmpeg");
    private final TextField ffprobePathField = new TextField("ffprobe");
    private final Button browseFfmpegButton = new Button("Browse...");
    private final Button browseFfprobeButton = new Button("Browse...");

    private final Button saveButton = new Button("Save Settings");
    private final Button resetButton = new Button("Reset to Defaults");
    private final Button testFfmpegButton = new Button("Test FFmpeg / FFprobe");
    private final Button backButton = new Button("Back to Dashboard");

    private final Label statusLabel = new Label("Customize your ClipCraft defaults.");

    public void show(Stage stage, User user) {

        Label title = new Label("App Settings");
        title.setStyle("-fx-font-size: 26px; -fx-font-weight: bold; -fx-text-fill: white;");

        Label userLabel = new Label("Account: " + user.getUsername() + " (" + user.getEmail() + ")");
        userLabel.setTextFill(Color.LIGHTGRAY);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox header = new HBox(15, new VBox(4, title, userLabel), spacer, backButton);
        header.setAlignment(Pos.CENTER_LEFT);

        GridPane form = new GridPane();
        form.setHgap(15);
        form.setVgap(14);
        form.setPadding(new Insets(24));
        form.setStyle("-fx-background-color: #121419; -fx-background-radius: 12; -fx-border-color: #2A2F3A; -fx-border-radius: 12;");

        formatBox.setPrefWidth(220);
        resolutionBox.setPrefWidth(220);
        fpsBox.setPrefWidth(220);
        imageDurationField.setPrefWidth(220);
        ffmpegPathField.setPrefWidth(360);
        ffprobePathField.setPrefWidth(360);

        form.add(createLabel("Default Export Format:"), 0, 0);
        form.add(formatBox, 1, 0);

        form.add(createLabel("Default Export Resolution:"), 0, 1);
        form.add(resolutionBox, 1, 1);

        form.add(createLabel("Default Export FPS:"), 0, 2);
        form.add(fpsBox, 1, 2);

        form.add(createLabel("Default Image Clip Duration (seconds):"), 0, 3);
        form.add(imageDurationField, 1, 3);

        form.add(createLabel("FFmpeg Executable:"), 0, 4);
        HBox ffmpegRow = new HBox(8, ffmpegPathField, browseFfmpegButton);
        ffmpegRow.setAlignment(Pos.CENTER_LEFT);
        form.add(ffmpegRow, 1, 4);

        form.add(createLabel("FFprobe Executable:"), 0, 5);
        HBox ffprobeRow = new HBox(8, ffprobePathField, browseFfprobeButton);
        ffprobeRow.setAlignment(Pos.CENTER_LEFT);
        form.add(ffprobeRow, 1, 5);

        saveButton.setStyle("-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; -fx-font-weight: bold; -fx-padding: 8 16; -fx-background-radius: 7; -fx-cursor: hand;");
        for (Button b : java.util.List.of(resetButton, testFfmpegButton, backButton, browseFfmpegButton, browseFfprobeButton)) {
            b.setStyle("-fx-background-color: #181B22; -fx-text-fill: #E5E7EB; -fx-border-color: #343A46; -fx-border-radius: 7; -fx-background-radius: 7; -fx-padding: 7 14; -fx-cursor: hand;");
        }

        HBox actions = new HBox(12, saveButton, resetButton, testFfmpegButton);
        actions.setAlignment(Pos.CENTER_LEFT);

        statusLabel.setTextFill(Color.LIGHTGRAY);
        statusLabel.setWrapText(true);

        VBox layout = new VBox(20, header, form, actions, statusLabel);
        layout.setPadding(new Insets(32));
        layout.setStyle("-fx-background-color: #0A0B0E;");

        WindowUtil.applyScene(stage, layout, "ClipCraft - App Settings");
    }

    private Label createLabel(String text) {
        Label label = new Label(text);
        label.setTextFill(Color.LIGHTGRAY);
        return label;
    }

    public ComboBox<String> getFormatBox() {
        return formatBox;
    }

    public ComboBox<String> getResolutionBox() {
        return resolutionBox;
    }

    public ComboBox<Integer> getFpsBox() {
        return fpsBox;
    }

    public TextField getImageDurationField() {
        return imageDurationField;
    }

    public TextField getFfmpegPathField() {
        return ffmpegPathField;
    }

    public TextField getFfprobePathField() {
        return ffprobePathField;
    }

    public Button getBrowseFfmpegButton() {
        return browseFfmpegButton;
    }

    public Button getBrowseFfprobeButton() {
        return browseFfprobeButton;
    }

    public Button getSaveButton() {
        return saveButton;
    }

    public Button getResetButton() {
        return resetButton;
    }

    public Button getTestFfmpegButton() {
        return testFfmpegButton;
    }

    public Button getBackButton() {
        return backButton;
    }

    public void setStatus(String message) {
        statusLabel.setText(message);
    }
}
