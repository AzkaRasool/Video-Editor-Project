package com.clipcraft.controller;

import com.clipcraft.model.User;
import com.clipcraft.service.AuthenticationService;
import com.clipcraft.util.WindowUtil;
import com.clipcraft.view.LoginView;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;

import java.security.GeneralSecurityException;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Optional;

/**
 * Controller for the Login screen: authenticates users via AuthenticationService,
 * manages Remember Me state, handles password reset modal, and navigates to the Dashboard.
 */
public class LoginController {

    private final Stage stage;

    private final AuthenticationService authService =
            new AuthenticationService();

    public LoginController(Stage stage) {
        this.stage = stage;
    }

    public void show() {
        new LoginView().show(stage, this);
    }

    public String getRememberedLogin() {
        return authService.getRememberedLogin();
    }

    public void login(String identifier, char[] password) {
        login(identifier, password, false);
    }

    public void login(String identifier, char[] password, boolean rememberMe) {

        try {

            if (identifier == null || identifier.isBlank()
                    || password.length == 0) {

                showMessage(
                        Alert.AlertType.WARNING,
                        "Please enter your username/email and password."
                );

                return;
            }

            Optional<User> user =
                    authService.login(identifier, password);

            if (user.isPresent()) {

                if (rememberMe) {
                    authService.saveRememberedLogin(identifier);
                } else {
                    authService.clearRememberedLogin();
                }

                User loggedInUser = user.get();

                new DashboardController(
                        stage,
                        loggedInUser
                ).show();

            } else {

                showMessage(
                        Alert.AlertType.ERROR,
                        "Invalid username/email or password."
                );
            }

        } catch (SQLException | GeneralSecurityException e) {

            e.printStackTrace();

            showMessage(
                    Alert.AlertType.ERROR,
                    "Login failed: " + e.getMessage()
            );

        } finally {
            Arrays.fill(password, '\0');
        }
    }

    public void openForgotPassword() {
        Stage dialog = new Stage();
        dialog.initOwner(stage);
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.setTitle("ClipCraft - Reset Password");
        dialog.setResizable(false);
        WindowUtil.applyAppIcon(dialog);

        Label title = new Label("Reset Password");
        title.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: #FFFFFF;");

        Label subtitle = new Label("Verify your registered email and username to set a new password.");
        subtitle.setStyle("-fx-font-size: 12px; -fx-text-fill: #9AA0AA;");
        subtitle.setWrapText(true);

        TextField emailField = new TextField();
        emailField.setPromptText("Registered email");
        String remembered = getRememberedLogin();
        if (remembered.contains("@")) {
            emailField.setText(remembered);
        }

        TextField usernameField = new TextField();
        usernameField.setPromptText("Registered username");

        PasswordField newPassMasked = new PasswordField();
        newPassMasked.setPromptText("New password (min 8 characters)");
        TextField newPassVisible = new TextField();
        newPassVisible.setPromptText("New password (min 8 characters)");
        newPassVisible.setVisible(false);
        newPassVisible.setManaged(false);
        newPassMasked.textProperty().bindBidirectional(newPassVisible.textProperty());

        PasswordField confirmField = new PasswordField();
        confirmField.setPromptText("Confirm new password");

        Button eyeBtn = new Button();
        eyeBtn.setGraphic(WindowUtil.createEyeIcon(true, Color.web("#9AA0AA")));
        eyeBtn.setStyle("-fx-background-color: transparent; -fx-cursor: hand; -fx-padding: 4;");
        final boolean[] visible = {false};
        eyeBtn.setOnAction(e -> {
            visible[0] = !visible[0];
            newPassVisible.setVisible(visible[0]);
            newPassVisible.setManaged(visible[0]);
            newPassMasked.setVisible(!visible[0]);
            newPassMasked.setManaged(!visible[0]);
            eyeBtn.setGraphic(WindowUtil.createEyeIcon(!visible[0], Color.web(visible[0] ? "#FFFFFF" : "#9AA0AA")));
        });

        HBox emailBox = buildModalInputBox(WindowUtil.createMailIcon(Color.web("#8E95A2")), emailField, null);
        HBox userBox = buildModalInputBox(WindowUtil.createUserIcon(Color.web("#8E95A2")), usernameField, null);
        StackPane newPassStack = new StackPane(newPassMasked, newPassVisible);
        HBox.setHgrow(newPassStack, Priority.ALWAYS);
        HBox newPassBox = buildModalInputBox(WindowUtil.createLockIcon(Color.web("#8E95A2")), newPassStack, eyeBtn);
        HBox confirmBox = buildModalInputBox(WindowUtil.createLockIcon(Color.web("#8E95A2")), confirmField, null);

        for (TextField tf : new TextField[]{emailField, usernameField, newPassMasked, newPassVisible, confirmField}) {
            tf.setStyle("-fx-background-color: transparent; -fx-text-fill: #F3F4F6; -fx-font-size: 13px; -fx-border-color: transparent;");
            tf.setMaxWidth(Double.MAX_VALUE);
        }

        Label errorLabel = new Label();
        errorLabel.setStyle("-fx-text-fill: #FCA5A5; -fx-font-size: 12px;");
        errorLabel.setWrapText(true);
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);

        Button resetBtn = new Button("Reset Password");
        resetBtn.setMaxWidth(Double.MAX_VALUE);
        resetBtn.setStyle(
                "-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; " +
                        "-fx-font-weight: bold; -fx-font-size: 13px; -fx-padding: 10 16; -fx-background-radius: 8; -fx-cursor: hand;"
        );

        Button cancelBtn = new Button("Cancel");
        cancelBtn.setMaxWidth(Double.MAX_VALUE);
        cancelBtn.setStyle(
                "-fx-background-color: #16181E; -fx-text-fill: #D4D8E0; " +
                        "-fx-border-color: #3A3F4B; -fx-border-radius: 8; -fx-background-radius: 8; -fx-padding: 9 16; -fx-cursor: hand;"
        );

        resetBtn.setOnAction(e -> {
            char[] newPass = newPassMasked.getText().toCharArray();
            char[] confirm = confirmField.getText().toCharArray();
            try {
                if (!Arrays.equals(newPass, confirm)) {
                    throw new IllegalArgumentException("Passwords do not match.");
                }
                authService.resetPassword(emailField.getText(), usernameField.getText(), newPass);
                dialog.close();
                showMessage(Alert.AlertType.INFORMATION, "Password updated successfully! You can now sign in.");
            } catch (IllegalArgumentException ex) {
                errorLabel.setText(ex.getMessage());
                errorLabel.setVisible(true);
                errorLabel.setManaged(true);
            } catch (SQLException | GeneralSecurityException ex) {
                errorLabel.setText("Reset failed: " + ex.getMessage());
                errorLabel.setVisible(true);
                errorLabel.setManaged(true);
            } finally {
                Arrays.fill(newPass, '\0');
                Arrays.fill(confirm, '\0');
            }
        });

        cancelBtn.setOnAction(e -> dialog.close());

        HBox buttons = new HBox(10, cancelBtn, resetBtn);
        HBox.setHgrow(cancelBtn, Priority.ALWAYS);
        HBox.setHgrow(resetBtn, Priority.ALWAYS);

        VBox layout = new VBox(12, title, subtitle, emailBox, userBox, newPassBox, confirmBox, errorLabel, buttons);
        layout.setPadding(new Insets(26));
        layout.setStyle("-fx-background-color: #101216; -fx-border-color: #323743; -fx-border-width: 1;");

        Scene scene = new Scene(layout, 420, 410);
        scene.getStylesheets().add(WindowUtil.getMonochromeCssUri());
        dialog.setScene(scene);
        dialog.showAndWait();
    }

    private HBox buildModalInputBox(javafx.scene.Node leftIcon, javafx.scene.Node fieldNode, javafx.scene.Node rightNode) {
        HBox box = new HBox(10);
        box.setAlignment(Pos.CENTER_LEFT);
        box.setPadding(new Insets(6, 12, 6, 12));
        box.setStyle(
                "-fx-background-color: #16181F; -fx-border-color: #2E333E; " +
                        "-fx-border-radius: 8; -fx-background-radius: 8; -fx-min-height: 40;"
        );
        HBox.setHgrow(fieldNode, Priority.ALWAYS);
        box.getChildren().addAll(leftIcon, fieldNode);
        if (rightNode != null) {
            box.getChildren().add(rightNode);
        }
        return box;
    }

    public void openRegistration() {
        new RegisterController(stage).show();
    }

    public void logout() {
        show();
    }

    private void showMessage(Alert.AlertType type, String message) {

        Alert alert = new Alert(type);
        alert.setTitle("ClipCraft");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}
