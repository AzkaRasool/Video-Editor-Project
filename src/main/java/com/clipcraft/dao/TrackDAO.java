
package com.clipcraft.dao;

import com.clipcraft.database.DatabaseConnection;
import com.clipcraft.model.Track;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Data Access Object for the SQLite Tracks table (VIDEO, AUDIO, OVERLAY tracks,
 * visibility/mute flags, ordering, and deletion).
 */
public class TrackDAO {

    public int createTrack(int projectId, String name,
                           String type, int order)
            throws SQLException {

        String sql = """
            INSERT INTO Tracks
            (project_id, track_name, track_type, track_order)
            VALUES (?, ?, ?, ?)
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, projectId);
            ps.setString(2, name);
            ps.setString(3, type);
            ps.setInt(4, order);

            ps.executeUpdate();

            try (Statement st = con.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT last_insert_rowid()")) {

                if (rs.next()) return rs.getInt(1);
            }
        }

        throw new SQLException("Could not create track.");
    }

    public List<Track> getTracksByProject(int projectId)
            throws SQLException {

        List<Track> tracks = new ArrayList<>();

        String sql = """
            SELECT * FROM Tracks
            WHERE project_id = ?
            ORDER BY track_order ASC
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, projectId);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    tracks.add(new Track(
                            rs.getInt("track_id"),
                            rs.getInt("project_id"),
                            rs.getString("track_name"),
                            rs.getString("track_type"),
                            rs.getInt("track_order"),
                            rs.getInt("is_visible") != 0,
                            rs.getInt("is_muted") != 0
                    ));
                }
            }
        }

        return tracks;
    }

    public boolean setTrackVisible(int trackId, boolean visible) throws SQLException {
        String sql = "UPDATE Tracks SET is_visible = ? WHERE track_id = ?";
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, visible ? 1 : 0);
            ps.setInt(2, trackId);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean setTrackMuted(int trackId, boolean muted) throws SQLException {
        String sql = "UPDATE Tracks SET is_muted = ? WHERE track_id = ?";
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, muted ? 1 : 0);
            ps.setInt(2, trackId);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean deleteTrack(int trackId) throws SQLException {

        String sql = "DELETE FROM Tracks WHERE track_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, trackId);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean renameTrack(int trackId, String newName)
            throws SQLException {

        String sql = """
            UPDATE Tracks
            SET track_name = ?
            WHERE track_id = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setString(1, newName);
            ps.setInt(2, trackId);

            return ps.executeUpdate() > 0;
        }
    }
}

