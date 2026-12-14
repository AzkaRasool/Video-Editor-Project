
package com.clipcraft.dao;

import com.clipcraft.database.DatabaseConnection;
import com.clipcraft.model.ExportHistory;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Data Access Object for the SQLite ExportHistory table, recording every timeline render's
 * output path, resolution, FPS, format, and status (RENDERING, COMPLETED, CANCELLED, FAILED).
 */
public class ExportHistoryDAO {

    public int addExport(int projectId, String filename,
                         String outputPath, String resolution,
                         Integer frameRate, String format,
                         String status) throws SQLException {

        String sql = """
            INSERT INTO ExportHistory
            (project_id, output_filename, output_path,
             resolution, frame_rate, format, export_status)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, projectId);
            ps.setString(2, filename);
            ps.setString(3, outputPath);
            ps.setString(4, resolution);

            if (frameRate == null)
                ps.setNull(5, Types.INTEGER);
            else
                ps.setInt(5, frameRate);

            ps.setString(6, format);
            ps.setString(7, status);

            ps.executeUpdate();

            try (Statement st = con.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT last_insert_rowid()")) {

                if (rs.next()) return rs.getInt(1);
            }
        }

        throw new SQLException("Could not save export history.");
    }

    public boolean updateExportStatus(int exportId, String status)
            throws SQLException {

        String sql = """
            UPDATE ExportHistory
            SET export_status = ?
            WHERE export_id = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setString(1, status);
            ps.setInt(2, exportId);

            return ps.executeUpdate() > 0;
        }
    }

    public List<ExportHistory> getExportsByProject(int projectId)
            throws SQLException {

        List<ExportHistory> exports = new ArrayList<>();

        String sql = """
            SELECT * FROM ExportHistory
            WHERE project_id = ?
            ORDER BY created_at DESC
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, projectId);

            try (ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {

                    int fps = rs.getInt("frame_rate");
                    Integer actualFps = rs.wasNull() ? null : fps;

                    exports.add(new ExportHistory(
                            rs.getInt("export_id"),
                            rs.getInt("project_id"),
                            rs.getString("output_filename"),
                            rs.getString("output_path"),
                            rs.getString("resolution"),
                            actualFps,
                            rs.getString("format"),
                            rs.getString("export_status"),
                            rs.getString("created_at")
                    ));
                }
            }
        }

        return exports;
    }
}

