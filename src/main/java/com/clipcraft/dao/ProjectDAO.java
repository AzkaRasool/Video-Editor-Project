
package com.clipcraft.dao;

import com.clipcraft.database.DatabaseConnection;
import com.clipcraft.model.Project;

import java.nio.file.Path;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Data Access Object for the SQLite Projects table, including transactional project
 * rename + path relocation across MediaFiles and ExportHistory.
 */
public class ProjectDAO {

    // CREATE PROJECT
    public int createProject(
            int userId,
            String projectName,
            String projectPath) throws SQLException {

        String sql = """
            INSERT INTO Projects
            (user_id, project_name, project_path)
            VALUES (?, ?, ?)
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, userId);
            ps.setString(2, projectName);
            ps.setString(3, projectPath);

            ps.executeUpdate();

            try (Statement st = con.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT last_insert_rowid()")) {

                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        }

        throw new SQLException("Project could not be created.");
    }

    // GET ALL PROJECTS OF A USER
    public List<Project> getProjectsByUser(int userId)
            throws SQLException {

        List<Project> projects = new ArrayList<>();

        String sql = """
            SELECT * FROM Projects
            WHERE user_id = ?
            ORDER BY updated_at DESC
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, userId);

            try (ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {
                    projects.add(mapProject(rs));
                }
            }
        }

        return projects;
    }

    // FIND PROJECT BY ID
    public Optional<Project> findById(int projectId)
            throws SQLException {

        String sql = """
            SELECT * FROM Projects
            WHERE project_id = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, projectId);

            try (ResultSet rs = ps.executeQuery()) {

                if (rs.next()) {
                    return Optional.of(mapProject(rs));
                }
            }
        }

        return Optional.empty();
    }

    // RENAME PROJECT
    public boolean renameProject(
            int projectId, String newName)
            throws SQLException {

        String sql = """
            UPDATE Projects
            SET project_name = ?,
                updated_at = CURRENT_TIMESTAMP
            WHERE project_id = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setString(1, newName);
            ps.setInt(2, projectId);

            return ps.executeUpdate() > 0;
        }
    }

    // UPDATE PROJECT PATH
    public boolean updateProjectPath(
            int projectId, String newPath)
            throws SQLException {

        String sql = """
            UPDATE Projects
            SET project_path = ?,
                updated_at = CURRENT_TIMESTAMP
            WHERE project_id = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setString(1, newPath);
            ps.setInt(2, projectId);

            return ps.executeUpdate() > 0;
        }
    }

    // ATOMICALLY RENAME PROJECT AND RELOCATE MEDIA/EXPORT PATHS INSIDE THE OLD PROJECT DIRECTORY
    public boolean renameProjectAndRelocatePaths(
            int projectId,
            String newName,
            Path oldProjectDir,
            Path newProjectDir) throws SQLException {

        Path normalizedOld = oldProjectDir.toAbsolutePath().normalize();
        Path normalizedNew = newProjectDir.toAbsolutePath().normalize();

        String updateProjectSql = """
            UPDATE Projects
            SET project_name = ?,
                project_path = ?,
                updated_at = CURRENT_TIMESTAMP
            WHERE project_id = ?
            """;
        String selectMediaSql = "SELECT media_id, file_path FROM MediaFiles WHERE project_id = ?";
        String updateMediaSql = "UPDATE MediaFiles SET file_path = ? WHERE media_id = ?";
        String selectExportsSql = "SELECT export_id, output_path FROM ExportHistory WHERE project_id = ?";
        String updateExportSql = "UPDATE ExportHistory SET output_path = ? WHERE export_id = ?";

        try (Connection con = DatabaseConnection.getConnection()) {
            con.setAutoCommit(false);
            try {
                int updatedRows;
                try (PreparedStatement ps = con.prepareStatement(updateProjectSql)) {
                    ps.setString(1, newName);
                    ps.setString(2, normalizedNew.toString());
                    ps.setInt(3, projectId);
                    updatedRows = ps.executeUpdate();
                }

                if (updatedRows == 0) {
                    con.rollback();
                    return false;
                }

                // Relocate MediaFiles.file_path entries stored under the renamed project directory
                List<Object[]> mediaUpdates = new ArrayList<>();
                try (PreparedStatement ps = con.prepareStatement(selectMediaSql)) {
                    ps.setInt(1, projectId);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            int mediaId = rs.getInt("media_id");
                            String relocated = relocateIfInside(
                                    rs.getString("file_path"), normalizedOld, normalizedNew
                            );
                            if (relocated != null) {
                                mediaUpdates.add(new Object[]{relocated, mediaId});
                            }
                        }
                    }
                }
                if (!mediaUpdates.isEmpty()) {
                    try (PreparedStatement ps = con.prepareStatement(updateMediaSql)) {
                        for (Object[] row : mediaUpdates) {
                            ps.setString(1, (String) row[0]);
                            ps.setInt(2, (Integer) row[1]);
                            ps.addBatch();
                        }
                        ps.executeBatch();
                    }
                }

                // Relocate ExportHistory.output_path entries stored inside the project directory
                List<Object[]> exportUpdates = new ArrayList<>();
                try (PreparedStatement ps = con.prepareStatement(selectExportsSql)) {
                    ps.setInt(1, projectId);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            int exportId = rs.getInt("export_id");
                            String relocated = relocateIfInside(
                                    rs.getString("output_path"), normalizedOld, normalizedNew
                            );
                            if (relocated != null) {
                                exportUpdates.add(new Object[]{relocated, exportId});
                            }
                        }
                    }
                }
                if (!exportUpdates.isEmpty()) {
                    try (PreparedStatement ps = con.prepareStatement(updateExportSql)) {
                        for (Object[] row : exportUpdates) {
                            ps.setString(1, (String) row[0]);
                            ps.setInt(2, (Integer) row[1]);
                            ps.addBatch();
                        }
                        ps.executeBatch();
                    }
                }

                con.commit();
                return true;
            } catch (SQLException e) {
                con.rollback();
                throw e;
            }
        }
    }

    private String relocateIfInside(String rawPath, Path oldRoot, Path newRoot) {
        if (rawPath == null || rawPath.isBlank()) {
            return null;
        }
        try {
            Path current = Path.of(rawPath).toAbsolutePath().normalize();
            if (current.startsWith(oldRoot)) {
                Path relative = oldRoot.relativize(current);
                return newRoot.resolve(relative).normalize().toString();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    // TOUCH LAST UPDATED TIMESTAMP
    public boolean touchProject(int projectId) throws SQLException {
        String sql = """
            UPDATE Projects
            SET updated_at = CURRENT_TIMESTAMP
            WHERE project_id = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, projectId);
            return ps.executeUpdate() > 0;
        }
    }

    // DELETE PROJECT
    public boolean deleteProject(int projectId)
            throws SQLException {

        String sql = """
            DELETE FROM Projects
            WHERE project_id = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, projectId);

            return ps.executeUpdate() > 0;
        }
    }

    // CONVERT DATABASE ROW INTO PROJECT OBJECT
    private Project mapProject(ResultSet rs)
            throws SQLException {

        return new Project(
                rs.getInt("project_id"),
                rs.getInt("user_id"),
                rs.getString("project_name"),
                rs.getString("project_path"),
                rs.getString("created_at"),
                rs.getString("updated_at")
        );
    }
}
