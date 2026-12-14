
package com.clipcraft.controller;

import com.clipcraft.service.AuthenticationService;
import com.clipcraft.view.LoginView;
import com.clipcraft.view.RegisterView;

import javafx.scene.control.Alert;
import javafx.stage.Stage;

import java.security.GeneralSecurityException;
import java.sql.SQLException;
import java.util.Arrays;

/**
 * Controller for account registration: performs live offline email checks and registers
 * new users through AuthenticationService.
 */
public class RegisterController {

    private final Stage stage;

    private final AuthenticationService authService =
            new AuthenticationService();

    public RegisterController(Stage stage) {
        this.stage = stage;
    }

    public void show() {
        new RegisterView().show(stage, this);
    }

    public String checkEmailStatusOffline(String rawEmail) {
        if (rawEmail == null || rawEmail.trim().isEmpty()) {
            return "";
        }
        if (!authService.isValidEmailFormat(rawEmail)) {
            return "INVALID:Enter a valid email format (e.g. name@example.com)";
        }
        try {
            if (authService.isEmailRegisteredLocally(rawEmail)) {
                return "TAKEN:This email is already registered on this device";
            }
            return "OK:Valid email format & available";
        } catch (SQLException e) {
            return "OK:Valid email format";
        }
    }

    public void register(String username, String email,
                         char[] password) {

        try {

            int userId = authService.register(
                    username,
                    email,
                    password
            );

            showMessage(
                    Alert.AlertType.INFORMATION,
                    "Account created successfully! User ID: " + userId
            );

            openLogin();

        } catch (IllegalArgumentException e) {

            showMessage(
                    Alert.AlertType.WARNING,
                    e.getMessage()
            );

        } catch (SQLException | GeneralSecurityException e) {

            e.printStackTrace();

            showMessage(
                    Alert.AlertType.ERROR,
                    "Registration failed: " + e.getMessage()
            );

        } finally {
            Arrays.fill(password, '\0');
        }
    }

    public void openLogin() {
        new LoginView().show(
                stage,
                new LoginController(stage)
        );
    }

    private void showMessage(Alert.AlertType type, String message) {

        Alert alert = new Alert(type);
        alert.setTitle("ClipCraft");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}

