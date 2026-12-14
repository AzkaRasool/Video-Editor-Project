
package com.clipcraft.controller;

import com.clipcraft.model.Project;
import com.clipcraft.model.User;
import com.clipcraft.service.ProjectService;
import com.clipcraft.view.DashboardView;
import com.clipcraft.view.LoginView;

import javafx.scene.control.*;
import javafx.stage.Stage;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

/**
 * Controller for the user Home/Dashboard screen: loads, creates, opens, renames,
 * and deletes video projects, and navigates to App Settings or Logout.
 */
public class DashboardController {

    private final Stage stage;
    private final User user;

    private final ProjectService projectService =
            new ProjectService();

    private final DashboardView dashboardView =
            new DashboardView();

    public DashboardController(Stage stage, User user) {

        this.stage = stage;
        this.user = user;
    }

    // DISPLAY DASHBOARD
    public void show() {

        dashboardView.show(
                stage,
                user,
                this
        );
    }

    // LOAD PROJECTS FROM DATABASE
    public void loadProjects() {

        try {

            List<Project> projects =
                    projectService.getUserProjects(
                            user.getUserId()
                    );

            dashboardView.setProjects(projects);

        } catch (SQLException e) {

            e.printStackTrace();

            showMessage(
                    Alert.AlertType.ERROR,
                    "Could not load projects: " + e.getMessage()
            );
        }
    }

    // CREATE PROJECT
    public void createProject() {

        TextInputDialog dialog =
                new TextInputDialog();

        dialog.setTitle("New Project");
        dialog.setHeaderText("Create a new video project");
        dialog.setContentText("Project name:");

        dialog.showAndWait().ifPresent(name -> {

            try {

                int projectId =
                        projectService.createProject(
                                user.getUserId(),
                                name
                        );

                showMessage(
                        Alert.AlertType.INFORMATION,
                        "Project created successfully! ID: "
                                + projectId
                );

                loadProjects();

            } catch (IllegalArgumentException e) {

                showMessage(
                        Alert.AlertType.WARNING,
                        e.getMessage()
                );

            } catch (IOException | SQLException e) {

                e.printStackTrace();

                showMessage(
                        Alert.AlertType.ERROR,
                        "Project creation failed: "
                                + e.getMessage()
                );
            }
        });
    }

    // OPEN PROJECT
    public void openProject(Project project) {

        if (project == null) {

            showMessage(
                    Alert.AlertType.WARNING,
                    "Please select a project first."
            );

            return;
        }

        new EditorStudioController(
                stage,
                project,
                this::show
        ).show();
    }


    // RENAME PROJECT
    public void renameProject(Project project) {

        if (project == null) {

            showMessage(
                    Alert.AlertType.WARNING,
                    "Please select a project first."
            );

            return;
        }

        TextInputDialog dialog =
                new TextInputDialog(
                        project.getProjectName()
                );

        dialog.setTitle("Rename Project");
        dialog.setHeaderText("Rename your project");
        dialog.setContentText("New project name:");

        dialog.showAndWait().ifPresent(newName -> {

            try {

                projectService.renameProject(
                        project,
                        newName
                );

                showMessage(
                        Alert.AlertType.INFORMATION,
                        "Project renamed successfully."
                );

                loadProjects();

            } catch (IllegalArgumentException e) {

                showMessage(
                        Alert.AlertType.WARNING,
                        e.getMessage()
                );

            } catch (IOException | SQLException e) {

                e.printStackTrace();

                showMessage(
                        Alert.AlertType.ERROR,
                        "Rename failed: " + e.getMessage()
                );
            }
        });
    }

    // DELETE PROJECT
    public void deleteProject(Project project) {

        if (project == null) {

            showMessage(
                    Alert.AlertType.WARNING,
                    "Please select a project first."
            );

            return;
        }

        Alert confirmation = new Alert(
                Alert.AlertType.CONFIRMATION
        );

        confirmation.setTitle("Delete Project");

        confirmation.setHeaderText(
                "Delete " + project.getProjectName() + "?"
        );

        confirmation.setContentText(
                "This will permanently delete the project record "
                        + "and its project folder, including its contents."
        );

        confirmation.showAndWait().ifPresent(response -> {

            if (response == ButtonType.OK) {

                try {

                    projectService.deleteProject(project);

                    showMessage(
                            Alert.AlertType.INFORMATION,
                            "Project deleted successfully."
                    );

                    loadProjects();

                } catch (IOException | SQLException e) {

                    e.printStackTrace();

                    showMessage(
                            Alert.AlertType.ERROR,
                            "Deletion failed: " + e.getMessage()
                    );
                }
            }
        });
    }

    // OPEN SETTINGS
    public void openSettings() {

        new SettingsController(
                stage,
                user,
                this::show
        ).show();
    }

    // LOGOUT
    public void logout() {

        new LoginView().show(
                stage,
                new LoginController(stage)
        );
    }

    // DISPLAY MESSAGES
    private void showMessage(
            Alert.AlertType type,
            String message) {

        Alert alert = new Alert(type);

        alert.setTitle("ClipCraft");
        alert.setHeaderText(null);
        alert.setContentText(message);

        alert.showAndWait();
    }
}

