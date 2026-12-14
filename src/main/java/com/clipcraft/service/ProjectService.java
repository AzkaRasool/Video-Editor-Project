
package com.clipcraft.service;

import com.clipcraft.dao.ProjectDAO;
import com.clipcraft.filehandling.ProjectFileService;
import com.clipcraft.model.Project;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;

/**
 * Coordinates project lifecycle operations (create, list, rename, delete) by keeping
 * the local folder hierarchy (ProjectFileService) synchronized with SQLite (ProjectDAO).
 */
public class ProjectService {

    private final ProjectDAO projectDAO = new ProjectDAO();

    private final ProjectFileService fileService =
            new ProjectFileService();

    // CREATE PROJECT
    public int createProject(
            int userId, String projectName)
            throws SQLException, IOException {

        if (projectName == null ||
                projectName.trim().isEmpty()) {

            throw new IllegalArgumentException(
                    "Project name is required."
            );
        }

        String name = projectName.trim();

        // Create folders first
        Path projectPath =
                fileService.createProjectFolders(
                        userId, name
                );

        try {

            // Save information in database
            return projectDAO.createProject(
                    userId,
                    name,
                    projectPath.toString()
            );

        } catch (SQLException e) {

            // Remove newly created folders if database insertion fails
            try {
                fileService.deleteProjectFolder(
                        projectPath.toString()
                );
            } catch (IOException cleanupError) {
                e.addSuppressed(cleanupError);
            }

            throw e;
        }
    }

    // GET USER PROJECTS
    public List<Project> getUserProjects(int userId)
            throws SQLException {

        return projectDAO.getProjectsByUser(userId);
    }

    // RENAME PROJECT
    public boolean renameProject(
            Project project, String newName)
            throws SQLException, IOException {

        if (newName == null || newName.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "Project name cannot be empty."
            );
        }

        String name = newName.trim();
        Path oldPath = Path.of(project.getProjectPath()).toAbsolutePath().normalize();

        Path newPath = fileService.renameProjectFolder(
                project.getProjectPath(),
                name
        ).toAbsolutePath().normalize();

        try {

            boolean updated = projectDAO.renameProjectAndRelocatePaths(
                    project.getProjectId(),
                    name,
                    oldPath,
                    newPath
            );

            if (!updated) {
                throw new SQLException(
                        "Project record was not updated."
                );
            }

            project.setProjectName(name);
            project.setProjectPath(newPath.toString());

            return true;

        } catch (SQLException e) {

            // Restore old folder name if database update fails
            try {
                fileService.renameProjectFolder(
                        newPath.toString(),
                        oldPath.getFileName().toString()
                );
            } catch (IOException rollbackError) {
                e.addSuppressed(rollbackError);
            }

            throw e;
        }
    }

    // TOUCH LAST UPDATED TIMESTAMP
    public void touchProject(int projectId) {
        try {
            projectDAO.touchProject(projectId);
        } catch (SQLException ignored) {
        }
    }

    // DELETE PROJECT
    public boolean deleteProject(Project project)
            throws SQLException, IOException {

        // First delete database record
        boolean deleted = projectDAO.deleteProject(
                project.getProjectId()
        );

        if (deleted) {
            fileService.deleteProjectFolder(
                    project.getProjectPath()
            );
        }

        return deleted;
    }
}

