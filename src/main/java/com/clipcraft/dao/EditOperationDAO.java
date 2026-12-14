
package com.clipcraft.dao;

import com.clipcraft.database.DatabaseConnection;
import com.clipcraft.model.EditOperation;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Data Access Object for the SQLite EditOperations table, storing both FFmpeg edit logs
 * and serialized JSON snapshots backing persistent timeline Undo/Redo.
 */
public class EditOperationDAO {

    public int addOperation(int projectId, Integer clipId,
                            String operationType,
                            String parametersJson)
            throws SQLException {

        String sql = """
            INSERT INTO EditOperations
            (project_id, clip_id, operation_type, parameters_json)
            VALUES (?, ?, ?, ?)
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, projectId);

            if (clipId == null)
                ps.setNull(2, Types.INTEGER);
            else
                ps.setInt(2, clipId);

            ps.setString(3, operationType);
            ps.setString(4, parametersJson);

            ps.executeUpdate();

            try (Statement st = con.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT last_insert_rowid()")) {

                if (rs.next()) return rs.getInt(1);
            }
        }

        throw new SQLException("Could not save edit operation.");
    }

    public List<EditOperation> getOperations(int projectId)
            throws SQLException {

        List<EditOperation> operations = new ArrayList<>();

        String sql = """
            SELECT * FROM EditOperations
            WHERE project_id = ?
            ORDER BY operation_id ASC
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, projectId);

            try (ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {

                    int clipId = rs.getInt("clip_id");
                    Integer actualClipId =
                            rs.wasNull() ? null : clipId;

                    operations.add(new EditOperation(
                            rs.getInt("operation_id"),
                            rs.getInt("project_id"),
                            actualClipId,
                            rs.getString("operation_type"),
                            rs.getString("parameters_json"),
                            rs.getString("created_at")
                    ));
                }
            }
        }

        return operations;
    }

    public boolean deleteOperation(int operationId)
            throws SQLException {

        String sql = """
            DELETE FROM EditOperations
            WHERE operation_id = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, operationId);
            return ps.executeUpdate() > 0;
        }
    }
}
