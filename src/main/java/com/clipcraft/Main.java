
package com.clipcraft;

import com.clipcraft.database.DatabaseInitializer;
import com.clipcraft.controller.LoginController;

import javafx.application.Application;
import javafx.scene.control.Alert;
import javafx.stage.Stage;

import java.sql.SQLException;

/**
 * Application entry point for ClipCraft.
 * Initializes the SQLite database schema and launches the JavaFX Login screen.
 */
public class Main extends Application {

    @Override
    public void start(Stage stage) {

        try {

            // Initialize SQLite database
            DatabaseInitializer.initialize();

            // Display login screen
            LoginController controller =
                    new LoginController(stage);

            controller.show();

        } catch (SQLException e) {

            e.printStackTrace();

            Alert alert = new Alert(Alert.AlertType.ERROR);

            alert.setTitle("Database Error");
            alert.setHeaderText("ClipCraft could not start");
            alert.setContentText(e.getMessage());

            alert.showAndWait();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
