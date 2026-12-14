
package com.clipcraft.dao;

import com.clipcraft.database.DatabaseConnection;
import com.clipcraft.model.MediaFile;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Data Access Object for the SQLite MediaFiles table, including timeline clip usage counts
 * and transactional deletion of a media asset together with its dependent timeline clips.
 */
public class MediaFileDAO {

    // INSERT MEDIA
    public int addMedia(MediaFile media)
            throws SQLException {

        String sql = """
            INSERT INTO MediaFiles
            (project_id, original_filename, stored_filename,
             file_path, media_type, file_size, duration,
             width, height)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, media.getProjectId());
            ps.setString(2, media.getOriginalFilename());
            ps.setString(3, media.getStoredFilename());
            ps.setString(4, media.getFilePath());
            ps.setString(5, media.getMediaType());
            ps.setLong(6, media.getFileSize());
            ps.setDouble(7, media.getDuration());

            if (media.getWidth() == null) {
                ps.setNull(8, Types.INTEGER);
            } else {
                ps.setInt(8, media.getWidth());
            }

            if (media.getHeight() == null) {
                ps.setNull(9, Types.INTEGER);
            } else {
                ps.setInt(9, media.getHeight());
            }

            ps.executeUpdate();

            try (Statement st = con.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT last_insert_rowid()")) {

                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        }

        throw new SQLException("Could not save media.");
    }

    // GET MEDIA BY PROJECT
    public List<MediaFile> getMediaByProject(int projectId)
            throws SQLException {

        List<MediaFile> mediaList = new ArrayList<>();

        String sql = """
            SELECT * FROM MediaFiles
            WHERE project_id = ?
            ORDER BY imported_at DESC
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, projectId);

            try (ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {

                    MediaFile media = new MediaFile();

                    media.setMediaId(rs.getInt("media_id"));
                    media.setProjectId(rs.getInt("project_id"));

                    media.setOriginalFilename(
                            rs.getString("original_filename")
                    );

                    media.setStoredFilename(
                            rs.getString("stored_filename")
                    );

                    media.setFilePath(
                            rs.getString("file_path")
                    );

                    media.setMediaType(
                            rs.getString("media_type")
                    );

                    media.setFileSize(
                            rs.getLong("file_size")
                    );

                    media.setDuration(
                            rs.getDouble("duration")
                    );

                    int width = rs.getInt("width");

                    media.setWidth(
                            rs.wasNull() ? null : width
                    );

                    int height = rs.getInt("height");

                    media.setHeight(
                            rs.wasNull() ? null : height
                    );

                    mediaList.add(media);
                }
            }
        }

        return mediaList;
    }

    // COUNT TIMELINE CLIPS REFERENCING THIS MEDIA
    public int countTimelineClipsByMedia(int mediaId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM TimelineClips WHERE media_id = ?";
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, mediaId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    // DELETE MEDIA RECORD AND ANY TIMELINE CLIPS USING IT ATOMICALLY
    public boolean deleteMediaAndClips(int mediaId) throws SQLException {
        String deleteClipsSql = "DELETE FROM TimelineClips WHERE media_id = ?";
        String deleteMediaSql = "DELETE FROM MediaFiles WHERE media_id = ?";

        try (Connection con = DatabaseConnection.getConnection()) {
            con.setAutoCommit(false);
            try {
                try (PreparedStatement ps = con.prepareStatement(deleteClipsSql)) {
                    ps.setInt(1, mediaId);
                    ps.executeUpdate();
                }

                int deleted;
                try (PreparedStatement ps = con.prepareStatement(deleteMediaSql)) {
                    ps.setInt(1, mediaId);
                    deleted = ps.executeUpdate();
                }

                con.commit();
                return deleted > 0;
            } catch (SQLException e) {
                con.rollback();
                throw e;
            }
        }
    }

    // DELETE MEDIA RECORD
    public boolean deleteMedia(int mediaId)
            throws SQLException {

        String sql = """
            DELETE FROM MediaFiles
            WHERE media_id = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, mediaId);

            return ps.executeUpdate() > 0;
        }
    }

    // UPDATE FILE PATH
    public boolean updateFilePath(
            int mediaId, String newPath)
            throws SQLException {

        String sql = """
            UPDATE MediaFiles
            SET file_path = ?
            WHERE media_id = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setString(1, newPath);
            ps.setInt(2, mediaId);

            return ps.executeUpdate() > 0;
        }
    }
}
