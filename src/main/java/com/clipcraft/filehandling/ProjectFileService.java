
package com.clipcraft.filehandling;

import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDateTime;

/**
 * File-handling service that creates, renames, and recursively deletes per-user project
 * directory structures (Media, Exports, ProjectData, and project.clipcraft) via Java NIO.
 */
public class ProjectFileService {

    private final Path rootDirectory =
            Paths.get("ClipCraftProjects").toAbsolutePath();

    // Create a complete project folder
    public Path createProjectFolders(
            int userId, String projectName)
            throws IOException {

        String safeName = validateFolderName(projectName);

        Path userDirectory =
                rootDirectory.resolve("User_" + userId);

        Path projectDirectory =
                userDirectory.resolve(safeName);

        Files.createDirectories(
                projectDirectory.resolve("Media")
        );

        Files.createDirectories(
                projectDirectory.resolve("Exports")
        );

        Files.createDirectories(
                projectDirectory.resolve("ProjectData")
        );

        createProjectFile(projectDirectory);

        return projectDirectory;
    }

    // Create project metadata file
    private void createProjectFile(Path directory)
            throws IOException {

        Path projectFile =
                directory.resolve("project.clipcraft");

        String content =
                "CLIPCRAFT_PROJECT\n" +
                        "Version=1.0\n" +
                        "Created=" + LocalDateTime.now() + "\n";

        Files.writeString(
                projectFile,
                content,
                StandardOpenOption.CREATE_NEW
        );
    }

    // Rename project directory
    public Path renameProjectFolder(
            String oldPath, String newName)
            throws IOException {

        Path oldDirectory = Paths.get(oldPath);

        if (!Files.isDirectory(oldDirectory)) {
            throw new IOException(
                    "Project directory does not exist."
            );
        }

        String safeName = validateFolderName(newName);

        Path newDirectory =
                oldDirectory.resolveSibling(safeName);

        if (Files.exists(newDirectory)) {
            throw new IOException(
                    "A folder with this name already exists."
            );
        }

        return Files.move(oldDirectory, newDirectory);
    }

    // Delete project directory
    public void deleteProjectFolder(String projectPath)
            throws IOException {

        Path directory = Paths.get(projectPath);

        if (!Files.exists(directory)) {
            return;
        }

        try (var paths = Files.walk(directory)) {

            paths.sorted((a, b) ->
                    b.compareTo(a)
            ).forEach(path -> {

                try {
                    Files.delete(path);
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            });

        } catch (java.io.UncheckedIOException e) {
            throw e.getCause();
        }
    }

    // Validate directory names
    private String validateFolderName(String name) {

        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException(
                    "Project name cannot be empty."
            );
        }

        String trimmed = name.trim();

        if (trimmed.length() > 80 ||
                trimmed.matches(".*[\\\\/:*?\"<>|].*") ||
                trimmed.equals(".") ||
                trimmed.equals("..")) {

            throw new IllegalArgumentException(
                    "Invalid project name."
            );
        }

        return trimmed;
    }
}

