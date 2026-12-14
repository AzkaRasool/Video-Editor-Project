package com.clipcraft.controller;

import com.clipcraft.model.User;
import com.clipcraft.service.AppSettingsService;
import com.clipcraft.service.AppSettingsService.UserSettings;
import com.clipcraft.view.SettingsView;

import javafx.scene.control.Alert;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.sql.SQLException;

/**
 * Controller for App Settings: loads/saves per-user export defaults and custom
 * FFmpeg/FFprobe executable paths, and verifies binaries with -version checks.
 */
public class SettingsController {

    private final Stage stage;
    private final User user;
    private final Runnable backAction;

    private final AppSettingsService settingsService = new AppSettingsService();
    private final SettingsView view = new SettingsView();

    public SettingsController(Stage stage, User user, Runnable backAction) {
        this.stage = stage;
        this.user = user;
        this.backAction = backAction;
    }

    public void show() {
        view.show(stage, user);
        connectActions();
        loadSettings();
    }

    private void connectActions() {
        view.getBackButton().setOnAction(event -> {
            if (backAction != null) {
                backAction.run();
            }
        });

        view.getSaveButton().setOnAction(event -> saveSettings());
        view.getResetButton().setOnAction(event -> resetSettings());
        view.getTestFfmpegButton().setOnAction(event -> testBinaries());
        view.getBrowseFfmpegButton().setOnAction(event -> browseExecutable("Select FFmpeg Executable", view.getFfmpegPathField()));
        view.getBrowseFfprobeButton().setOnAction(event -> browseExecutable("Select FFprobe Executable", view.getFfprobePathField()));
    }

    private void browseExecutable(String title, javafx.scene.control.TextField targetField) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("Executables", "*.exe", "*"),
                new FileChooser.ExtensionFilter("All Files", "*.*")
        );
        String current = targetField.getText();
        if (current != null && !current.isBlank()) {
            File currentFile = new File(current.trim());
            File parent = currentFile.isDirectory() ? currentFile : currentFile.getParentFile();
            if (parent != null && parent.isDirectory()) {
                chooser.setInitialDirectory(parent);
            }
        }
        File chosen = chooser.showOpenDialog(stage);
        if (chosen != null) {
            targetField.setText(chosen.getAbsolutePath());
        }
    }

    private void loadSettings() {
        try {
            UserSettings settings = settingsService.loadSettings(user.getUserId());
            view.getFormatBox().setValue(settings.exportFormat());
            view.getResolutionBox().setValue(settings.exportResolution());
            view.getFpsBox().setValue(settings.exportFps());
            view.getImageDurationField().setText(String.valueOf(settings.imageDuration()));
            view.getFfmpegPathField().setText(settings.ffmpegPath());
            view.getFfprobePathField().setText(settings.ffprobePath());
            view.setStatus("Settings loaded from SQLite.");
        } catch (SQLException e) {
            showMessage(Alert.AlertType.ERROR, "Could not load settings: " + e.getMessage());
        }
    }

    private void saveSettings() {
        try {
            String format = view.getFormatBox().getValue();
            String resolution = view.getResolutionBox().getValue();
            Integer fps = view.getFpsBox().getValue();
            double imageDuration = Double.parseDouble(view.getImageDurationField().getText().trim());
            String ffmpegPath = view.getFfmpegPathField().getText();
            String ffprobePath = view.getFfprobePathField().getText();

            UserSettings updated = new UserSettings(
                    format != null ? format : AppSettingsService.DEFAULT_EXPORT_FORMAT,
                    resolution != null ? resolution : AppSettingsService.DEFAULT_EXPORT_RESOLUTION,
                    fps != null ? fps : AppSettingsService.DEFAULT_EXPORT_FPS,
                    imageDuration,
                    ffmpegPath,
                    ffprobePath
            );

            settingsService.saveSettings(user.getUserId(), updated);
            view.setStatus("Settings saved to SQLite.");
            showMessage(Alert.AlertType.INFORMATION, "Settings saved successfully!");
        } catch (NumberFormatException e) {
            showMessage(Alert.AlertType.WARNING, "Default image duration must be a valid number.");
        } catch (IllegalArgumentException e) {
            showMessage(Alert.AlertType.WARNING, e.getMessage());
        } catch (SQLException e) {
            showMessage(Alert.AlertType.ERROR, "Could not save settings: " + e.getMessage());
        }
    }

    private void resetSettings() {
        try {
            settingsService.resetToDefaults(user.getUserId());
            loadSettings();
            view.setStatus("Settings reset to defaults.");
            showMessage(Alert.AlertType.INFORMATION, "Settings reset to defaults.");
        } catch (SQLException e) {
            showMessage(Alert.AlertType.ERROR, "Could not reset settings: " + e.getMessage());
        }
    }

    private void testBinaries() {
        try {
            String ffmpegInfo = settingsService.verifyBinary(
                    view.getFfmpegPathField().getText(),
                    AppSettingsService.DEFAULT_FFMPEG_PATH
            );
            String ffprobeInfo = settingsService.verifyBinary(
                    view.getFfprobePathField().getText(),
                    AppSettingsService.DEFAULT_FFPROBE_PATH
            );
            view.setStatus("FFmpeg & FFprobe verified successfully.");
            showMessage(
                    Alert.AlertType.INFORMATION,
                    "FFmpeg OK: " + ffmpegInfo + "\nFFprobe OK: " + ffprobeInfo
            );
        } catch (Exception e) {
            view.setStatus("Binary verification failed.");
            showMessage(Alert.AlertType.ERROR, "Verification failed:\n" + e.getMessage());
        }
    }

    private void showMessage(Alert.AlertType type, String message) {
        Alert alert = new Alert(type);
        alert.setTitle("ClipCraft");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}
