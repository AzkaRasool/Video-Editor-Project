
package com.clipcraft.dao;

import com.clipcraft.database.DatabaseConnection;
import com.clipcraft.model.TimelineClip;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Data Access Object for the SQLite TimelineClips table: CRUD for video/audio/image/text clips,
 * styling, audio fades, transitions, color filters, and transactional Undo/Redo state transitions.
 */
public class TimelineClipDAO {

    public int addClip(TimelineClip clip) throws SQLException {

        String sql = """
            INSERT INTO TimelineClips
            (track_id, media_id, clip_type, clip_name,
             start_time, source_in, source_out,
             duration, position_index, text_content,
             font_size, font_family, text_color, text_position, text_x, text_y,
             text_bg_enabled, text_bg_color,
             volume, fade_in, fade_out, target_track_id,
             transition_type, transition_duration,
             filter_preset, brightness, contrast, saturation, blur)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, clip.getTrackId());

            if (clip.getMediaId() == null) {
                ps.setNull(2, Types.INTEGER);
            } else {
                ps.setInt(2, clip.getMediaId());
            }

            ps.setString(3, clip.getClipType());
            ps.setString(4, clip.getClipName());
            ps.setDouble(5, clip.getStartTime());
            ps.setDouble(6, clip.getSourceIn());

            if (clip.getSourceOut() == null) {
                ps.setNull(7, Types.REAL);
            } else {
                ps.setDouble(7, clip.getSourceOut());
            }

            ps.setDouble(8, clip.getDuration());
            ps.setInt(9, clip.getPositionIndex());
            ps.setString(10, clip.getTextContent());
            ps.setInt(11, clip.getFontSize());
            ps.setString(12, clip.getFontFamily());
            ps.setString(13, clip.getTextColor());
            ps.setString(14, clip.getTextPosition());
            ps.setDouble(15, clip.getTextX());
            ps.setDouble(16, clip.getTextY());
            ps.setInt(17, clip.isTextBgEnabled() ? 1 : 0);
            ps.setString(18, clip.getTextBgColor());
            ps.setDouble(19, clip.getVolume());
            ps.setDouble(20, clip.getFadeIn());
            ps.setDouble(21, clip.getFadeOut());
            if (clip.getTargetTrackId() == null) {
                ps.setNull(22, Types.INTEGER);
            } else {
                ps.setInt(22, clip.getTargetTrackId());
            }
            ps.setString(23, clip.getTransitionType());
            ps.setDouble(24, clip.getTransitionDuration());
            ps.setString(25, clip.getFilterPreset());
            ps.setDouble(26, clip.getBrightness());
            ps.setDouble(27, clip.getContrast());
            ps.setDouble(28, clip.getSaturation());
            ps.setDouble(29, clip.getBlur());

            ps.executeUpdate();

            try (Statement st = con.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT last_insert_rowid()")) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        }

        throw new SQLException("Could not add timeline clip.");
    }

    public List<TimelineClip> getClipsByTrack(int trackId)
            throws SQLException {

        List<TimelineClip> clips = new ArrayList<>();

        String sql = """
            SELECT * FROM TimelineClips
            WHERE track_id = ?
            ORDER BY start_time ASC, position_index ASC
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, trackId);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    clips.add(mapClip(rs));
                }
            }
        }

        return clips;
    }

    public boolean updateClipPosition(int clipId,
                                      double startTime,
                                      int positionIndex)
            throws SQLException {

        String sql = """
            UPDATE TimelineClips
            SET start_time = ?, position_index = ?
            WHERE clip_id = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setDouble(1, startTime);
            ps.setInt(2, positionIndex);
            ps.setInt(3, clipId);

            return ps.executeUpdate() > 0;
        }
    }

    public boolean updateClipTrim(int clipId,
                                  double sourceIn,
                                  double sourceOut,
                                  double duration)
            throws SQLException {

        if (sourceIn < 0 || sourceOut <= sourceIn || duration <= 0) {
            throw new IllegalArgumentException("Invalid trim values.");
        }

        String sql = """
            UPDATE TimelineClips
            SET source_in = ?, source_out = ?, duration = ?
            WHERE clip_id = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setDouble(1, sourceIn);
            ps.setDouble(2, sourceOut);
            ps.setDouble(3, duration);
            ps.setInt(4, clipId);

            return ps.executeUpdate() > 0;
        }
    }

    public boolean moveClipToTrack(int clipId, int newTrackId)
            throws SQLException {

        String sql = """
            UPDATE TimelineClips
            SET track_id = ?
            WHERE clip_id = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, newTrackId);
            ps.setInt(2, clipId);

            return ps.executeUpdate() > 0;
        }
    }

    public boolean deleteClip(int clipId) throws SQLException {

        String sql = "DELETE FROM TimelineClips WHERE clip_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, clipId);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean updateClipTextAndDuration(int clipId,
                                             String textContent,
                                             double duration)
            throws SQLException {
        return updateClipTextStyle(
                clipId,
                textContent,
                duration,
                TimelineClip.DEFAULT_FONT_SIZE,
                TimelineClip.DEFAULT_TEXT_COLOR,
                TimelineClip.DEFAULT_TEXT_POSITION,
                null
        );
    }

    public boolean updateClipTextStyle(int clipId,
                                       String textContent,
                                       double duration,
                                       int fontSize,
                                       String textColor,
                                       String textPosition,
                                       Integer targetTrackId)
            throws SQLException {
        double[] coords = TimelineClip.presetCoords(textPosition);
        return updateClipTextStyle(
                clipId, textContent, duration, fontSize, textColor,
                textPosition, coords[0], coords[1], targetTrackId
        );
    }

    public boolean updateClipTextStyle(int clipId,
                                       String textContent,
                                       double duration,
                                       int fontSize,
                                       String textColor,
                                       String textPosition,
                                       double textX,
                                       double textY,
                                       Integer targetTrackId)
            throws SQLException {
        return updateClipTextStyle(
                clipId, textContent, duration, fontSize, TimelineClip.DEFAULT_FONT_FAMILY,
                textColor, textPosition, textX, textY,
                TimelineClip.DEFAULT_TEXT_BG_ENABLED, TimelineClip.DEFAULT_TEXT_BG_COLOR,
                targetTrackId
        );
    }

    public boolean updateClipTextStyle(int clipId,
                                       String textContent,
                                       double duration,
                                       int fontSize,
                                       String fontFamily,
                                       String textColor,
                                       String textPosition,
                                       double textX,
                                       double textY,
                                       boolean textBgEnabled,
                                       String textBgColor,
                                       Integer targetTrackId)
            throws SQLException {

        if (duration <= 0) {
            throw new IllegalArgumentException("Duration must be positive.");
        }

        String preview = textContent.length() > 24
                ? textContent.substring(0, 24) + "..."
                : textContent;

        String sql = """
            UPDATE TimelineClips
            SET clip_name = ?, text_content = ?, duration = ?, source_out = ?,
                font_size = ?, font_family = ?, text_color = ?, text_position = ?,
                text_x = ?, text_y = ?, text_bg_enabled = ?, text_bg_color = ?,
                target_track_id = ?
            WHERE clip_id = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setString(1, "Text: " + preview);
            ps.setString(2, textContent);
            ps.setDouble(3, duration);
            ps.setDouble(4, duration);
            ps.setInt(5, fontSize);
            ps.setString(6, fontFamily);
            ps.setString(7, textColor);
            ps.setString(8, textPosition);
            ps.setDouble(9, textX);
            ps.setDouble(10, textY);
            ps.setInt(11, textBgEnabled ? 1 : 0);
            ps.setString(12, textBgColor);
            if (targetTrackId == null) {
                ps.setNull(13, Types.INTEGER);
            } else {
                ps.setInt(13, targetTrackId);
            }
            ps.setInt(14, clipId);

            return ps.executeUpdate() > 0;
        }
    }

    public boolean updateClipTextPosition(int clipId, String textPosition, double textX, double textY)
            throws SQLException {
        String sql = """
            UPDATE TimelineClips
            SET text_position = ?, text_x = ?, text_y = ?
            WHERE clip_id = ?
            """;
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, textPosition);
            ps.setDouble(2, textX);
            ps.setDouble(3, textY);
            ps.setInt(4, clipId);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean updateClipTextTransform(int clipId, String textPosition, double textX, double textY, int fontSize)
            throws SQLException {
        String sql = """
            UPDATE TimelineClips
            SET text_position = ?, text_x = ?, text_y = ?, font_size = ?
            WHERE clip_id = ?
            """;
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, textPosition);
            ps.setDouble(2, textX);
            ps.setDouble(3, textY);
            ps.setInt(4, fontSize);
            ps.setInt(5, clipId);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean updateClipAudioSettings(int clipId,
                                           double volume,
                                           double fadeIn,
                                           double fadeOut)
            throws SQLException {

        String sql = """
            UPDATE TimelineClips
            SET volume = ?, fade_in = ?, fade_out = ?
            WHERE clip_id = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setDouble(1, volume);
            ps.setDouble(2, fadeIn);
            ps.setDouble(3, fadeOut);
            ps.setInt(4, clipId);

            return ps.executeUpdate() > 0;
        }
    }

    public boolean updateClipTransition(int clipId,
                                        String transitionType,
                                        double transitionDuration)
            throws SQLException {

        String sql = """
            UPDATE TimelineClips
            SET transition_type = ?, transition_duration = ?
            WHERE clip_id = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setString(1, transitionType);
            ps.setDouble(2, transitionDuration);
            ps.setInt(3, clipId);

            return ps.executeUpdate() > 0;
        }
    }

    public boolean updateClipFilter(int clipId,
                                    String filterPreset,
                                    double brightness,
                                    double contrast,
                                    double saturation,
                                    double blur)
            throws SQLException {

        String sql = """
            UPDATE TimelineClips
            SET filter_preset = ?, brightness = ?, contrast = ?, saturation = ?, blur = ?
            WHERE clip_id = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setString(1, filterPreset);
            ps.setDouble(2, brightness);
            ps.setDouble(3, contrast);
            ps.setDouble(4, saturation);
            ps.setDouble(5, blur);
            ps.setInt(6, clipId);

            return ps.executeUpdate() > 0;
        }
    }

    public TimelineClip getClipById(int clipId) throws SQLException {

        String sql = "SELECT * FROM TimelineClips WHERE clip_id = ?";

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, clipId);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapClip(rs);
                }
            }
        }

        return null;
    }

    public record StateTransitionResult(int remappedTrackCount, int skippedMissingMediaCount) {
    }

    public void applyClipStateTransition(List<TimelineClip> fromClips,
                                         List<TimelineClip> toClips)
            throws SQLException {
        applyClipStateTransition(null, fromClips, toClips);
    }

    public StateTransitionResult applyClipStateTransition(Integer projectId,
                                                          List<TimelineClip> fromClips,
                                                          List<TimelineClip> toClips)
            throws SQLException {

        java.util.Set<Integer> targetIds = new java.util.HashSet<>();
        for (TimelineClip clip : toClips) {
            targetIds.add(clip.getClipId());
        }

        String deleteSql = "DELETE FROM TimelineClips WHERE clip_id = ?";
        String existsSql = "SELECT 1 FROM TimelineClips WHERE clip_id = ?";
        String mediaExistsSql = "SELECT 1 FROM MediaFiles WHERE media_id = ?";
        String trackExistsSql = "SELECT 1 FROM Tracks WHERE track_id = ?";
        String fallbackTrackSql = """
            SELECT track_id FROM Tracks
            WHERE project_id = ? AND upper(track_type) = ?
            ORDER BY track_order ASC
            LIMIT 1
            """;
        String updateSql = """
            UPDATE TimelineClips
            SET track_id = ?, media_id = ?, clip_type = ?, clip_name = ?,
                start_time = ?, source_in = ?, source_out = ?,
                duration = ?, position_index = ?, text_content = ?,
                font_size = ?, font_family = ?, text_color = ?, text_position = ?, text_x = ?, text_y = ?,
                text_bg_enabled = ?, text_bg_color = ?,
                volume = ?, fade_in = ?, fade_out = ?, target_track_id = ?,
                transition_type = ?, transition_duration = ?,
                filter_preset = ?, brightness = ?, contrast = ?, saturation = ?, blur = ?
            WHERE clip_id = ?
            """;
        String insertWithIdSql = """
            INSERT INTO TimelineClips
            (clip_id, track_id, media_id, clip_type, clip_name,
             start_time, source_in, source_out,
             duration, position_index, text_content,
             font_size, font_family, text_color, text_position, text_x, text_y,
             text_bg_enabled, text_bg_color,
             volume, fade_in, fade_out, target_track_id,
             transition_type, transition_duration,
             filter_preset, brightness, contrast, saturation, blur)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

        int remappedTrackCount = 0;
        int skippedMissingMediaCount = 0;

        try (Connection con = DatabaseConnection.getConnection()) {
            con.setAutoCommit(false);

            try {
                // 1. Delete clips that are not in the target state
                try (PreparedStatement deletePs = con.prepareStatement(deleteSql)) {
                    for (TimelineClip clip : fromClips) {
                        if (!targetIds.contains(clip.getClipId())) {
                            deletePs.setInt(1, clip.getClipId());
                            deletePs.executeUpdate();
                        }
                    }
                }

                // 2. Update existing clips or re-insert deleted clips with their original IDs
                try (PreparedStatement deletePs = con.prepareStatement(deleteSql);
                     PreparedStatement existsPs = con.prepareStatement(existsSql);
                     PreparedStatement mediaExistsPs = con.prepareStatement(mediaExistsSql);
                     PreparedStatement trackExistsPs = con.prepareStatement(trackExistsSql);
                     PreparedStatement fallbackTrackPs = con.prepareStatement(fallbackTrackSql);
                     PreparedStatement updatePs = con.prepareStatement(updateSql);
                     PreparedStatement insertPs = con.prepareStatement(insertWithIdSql)) {

                    for (TimelineClip clip : toClips) {
                        Integer resolvedMediaId = clip.getMediaId();
                        boolean isTextClip = "TEXT".equalsIgnoreCase(clip.getClipType());
                        if (resolvedMediaId != null) {
                            mediaExistsPs.setInt(1, resolvedMediaId);
                            try (ResultSet mrs = mediaExistsPs.executeQuery()) {
                                if (!mrs.next()) {
                                    resolvedMediaId = null;
                                }
                            }
                        }

                        // Avoid resurrecting broken zombie clips whose underlying media file was permanently deleted
                        if (!isTextClip && clip.getMediaId() != null && resolvedMediaId == null) {
                            deletePs.setInt(1, clip.getClipId());
                            deletePs.executeUpdate();
                            skippedMissingMediaCount++;
                            continue;
                        }

                        // Ensure the target track_id still exists; fall back to a compatible track in the project
                        int resolvedTrackId = clip.getTrackId();
                        boolean trackExists;
                        trackExistsPs.setInt(1, resolvedTrackId);
                        try (ResultSet trs = trackExistsPs.executeQuery()) {
                            trackExists = trs.next();
                        }
                        if (!trackExists) {
                            Integer fallbackId = null;
                            if (projectId != null) {
                                String requiredType = requiredTrackTypeForClip(clip.getClipType());
                                fallbackTrackPs.setInt(1, projectId);
                                fallbackTrackPs.setString(2, requiredType);
                                try (ResultSet frs = fallbackTrackPs.executeQuery()) {
                                    if (frs.next()) {
                                        fallbackId = frs.getInt("track_id");
                                    }
                                }
                            }
                            if (fallbackId == null) {
                                throw new SQLException(
                                        "Cannot restore clip '" + clip.getClipName()
                                                + "' because its track no longer exists."
                                );
                            }
                            resolvedTrackId = fallbackId;
                            remappedTrackCount++;
                        }

                        Integer resolvedTargetTrackId = clip.getTargetTrackId();
                        if (resolvedTargetTrackId != null) {
                            trackExistsPs.setInt(1, resolvedTargetTrackId);
                            try (ResultSet trs = trackExistsPs.executeQuery()) {
                                if (!trs.next()) {
                                    resolvedTargetTrackId = null;
                                }
                            }
                        }

                        boolean exists;
                        existsPs.setInt(1, clip.getClipId());
                        try (ResultSet rs = existsPs.executeQuery()) {
                            exists = rs.next();
                        }

                        if (exists) {
                            updatePs.setInt(1, resolvedTrackId);
                            if (resolvedMediaId == null) {
                                updatePs.setNull(2, Types.INTEGER);
                            } else {
                                updatePs.setInt(2, resolvedMediaId);
                            }
                            updatePs.setString(3, clip.getClipType());
                            updatePs.setString(4, clip.getClipName());
                            updatePs.setDouble(5, clip.getStartTime());
                            updatePs.setDouble(6, clip.getSourceIn());
                            if (clip.getSourceOut() == null) {
                                updatePs.setNull(7, Types.REAL);
                            } else {
                                updatePs.setDouble(7, clip.getSourceOut());
                            }
                            updatePs.setDouble(8, clip.getDuration());
                            updatePs.setInt(9, clip.getPositionIndex());
                            updatePs.setString(10, clip.getTextContent());
                            updatePs.setInt(11, clip.getFontSize());
                            updatePs.setString(12, clip.getFontFamily());
                            updatePs.setString(13, clip.getTextColor());
                            updatePs.setString(14, clip.getTextPosition());
                            updatePs.setDouble(15, clip.getTextX());
                            updatePs.setDouble(16, clip.getTextY());
                            updatePs.setInt(17, clip.isTextBgEnabled() ? 1 : 0);
                            updatePs.setString(18, clip.getTextBgColor());
                            updatePs.setDouble(19, clip.getVolume());
                            updatePs.setDouble(20, clip.getFadeIn());
                            updatePs.setDouble(21, clip.getFadeOut());
                            if (resolvedTargetTrackId == null) {
                                updatePs.setNull(22, Types.INTEGER);
                            } else {
                                updatePs.setInt(22, resolvedTargetTrackId);
                            }
                            updatePs.setString(23, clip.getTransitionType());
                            updatePs.setDouble(24, clip.getTransitionDuration());
                            updatePs.setString(25, clip.getFilterPreset());
                            updatePs.setDouble(26, clip.getBrightness());
                            updatePs.setDouble(27, clip.getContrast());
                            updatePs.setDouble(28, clip.getSaturation());
                            updatePs.setDouble(29, clip.getBlur());
                            updatePs.setInt(30, clip.getClipId());
                            updatePs.executeUpdate();
                        } else {
                            insertPs.setInt(1, clip.getClipId());
                            insertPs.setInt(2, resolvedTrackId);
                            if (resolvedMediaId == null) {
                                insertPs.setNull(3, Types.INTEGER);
                            } else {
                                insertPs.setInt(3, resolvedMediaId);
                            }
                            insertPs.setString(4, clip.getClipType());
                            insertPs.setString(5, clip.getClipName());
                            insertPs.setDouble(6, clip.getStartTime());
                            insertPs.setDouble(7, clip.getSourceIn());
                            if (clip.getSourceOut() == null) {
                                insertPs.setNull(8, Types.REAL);
                            } else {
                                insertPs.setDouble(8, clip.getSourceOut());
                            }
                            insertPs.setDouble(9, clip.getDuration());
                            insertPs.setInt(10, clip.getPositionIndex());
                            insertPs.setString(11, clip.getTextContent());
                            insertPs.setInt(12, clip.getFontSize());
                            insertPs.setString(13, clip.getFontFamily());
                            insertPs.setString(14, clip.getTextColor());
                            insertPs.setString(15, clip.getTextPosition());
                            insertPs.setDouble(16, clip.getTextX());
                            insertPs.setDouble(17, clip.getTextY());
                            insertPs.setInt(18, clip.isTextBgEnabled() ? 1 : 0);
                            insertPs.setString(19, clip.getTextBgColor());
                            insertPs.setDouble(20, clip.getVolume());
                            insertPs.setDouble(21, clip.getFadeIn());
                            insertPs.setDouble(22, clip.getFadeOut());
                            if (resolvedTargetTrackId == null) {
                                insertPs.setNull(23, Types.INTEGER);
                            } else {
                                insertPs.setInt(23, resolvedTargetTrackId);
                            }
                            insertPs.setString(24, clip.getTransitionType());
                            insertPs.setDouble(25, clip.getTransitionDuration());
                            insertPs.setString(26, clip.getFilterPreset());
                            insertPs.setDouble(27, clip.getBrightness());
                            insertPs.setDouble(28, clip.getContrast());
                            insertPs.setDouble(29, clip.getSaturation());
                            insertPs.setDouble(30, clip.getBlur());
                            insertPs.executeUpdate();
                        }
                    }
                }

                con.commit();
                return new StateTransitionResult(remappedTrackCount, skippedMissingMediaCount);
            } catch (SQLException e) {
                con.rollback();
                throw e;
            }
        }
    }

    private String requiredTrackTypeForClip(String clipType) {
        if (clipType == null) {
            return "VIDEO";
        }
        return switch (clipType.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "AUDIO" -> "AUDIO";
            case "TEXT" -> "OVERLAY";
            default -> "VIDEO";
        };
    }

    private TimelineClip mapClip(ResultSet rs) throws SQLException {

        int mediaId = rs.getInt("media_id");
        Integer actualMediaId = rs.wasNull() ? null : mediaId;

        double sourceOut = rs.getDouble("source_out");
        Double actualSourceOut = rs.wasNull() ? null : sourceOut;

        int fontSize = rs.getInt("font_size");
        if (rs.wasNull() || fontSize <= 0) fontSize = TimelineClip.DEFAULT_FONT_SIZE;

        String fontFamily = rs.getString("font_family");
        String textColor = rs.getString("text_color");
        String textPosition = rs.getString("text_position");
        double[] defaultCoords = TimelineClip.presetCoords(textPosition);

        double textX = rs.getDouble("text_x");
        if (rs.wasNull()) textX = defaultCoords[0];

        double textY = rs.getDouble("text_y");
        if (rs.wasNull()) textY = defaultCoords[1];

        boolean textBgEnabled = rs.getInt("text_bg_enabled") != 0;
        String textBgColor = rs.getString("text_bg_color");

        double volume = rs.getDouble("volume");
        if (rs.wasNull()) volume = TimelineClip.DEFAULT_VOLUME;

        double fadeIn = rs.getDouble("fade_in");
        if (rs.wasNull()) fadeIn = 0.0;

        double fadeOut = rs.getDouble("fade_out");
        if (rs.wasNull()) fadeOut = 0.0;

        int rawTargetTrack = rs.getInt("target_track_id");
        Integer targetTrackId = rs.wasNull() ? null : rawTargetTrack;

        String transitionType = rs.getString("transition_type");
        double transitionDuration = rs.getDouble("transition_duration");
        if (rs.wasNull()) transitionDuration = 0.0;

        String filterPreset = rs.getString("filter_preset");
        double brightness = rs.getDouble("brightness");
        if (rs.wasNull()) brightness = TimelineClip.DEFAULT_BRIGHTNESS;
        double contrast = rs.getDouble("contrast");
        if (rs.wasNull()) contrast = TimelineClip.DEFAULT_CONTRAST;
        double saturation = rs.getDouble("saturation");
        if (rs.wasNull()) saturation = TimelineClip.DEFAULT_SATURATION;
        double blur = rs.getDouble("blur");
        if (rs.wasNull()) blur = TimelineClip.DEFAULT_BLUR;

        return new TimelineClip(
                rs.getInt("clip_id"),
                rs.getInt("track_id"),
                actualMediaId,
                rs.getString("clip_type"),
                rs.getString("clip_name"),
                rs.getDouble("start_time"),
                rs.getDouble("source_in"),
                actualSourceOut,
                rs.getDouble("duration"),
                rs.getInt("position_index"),
                rs.getString("text_content"),
                fontSize,
                fontFamily,
                textColor,
                textPosition,
                textX,
                textY,
                textBgEnabled,
                textBgColor,
                volume,
                fadeIn,
                fadeOut,
                targetTrackId,
                transitionType,
                transitionDuration,
                filterPreset,
                brightness,
                contrast,
                saturation,
                blur
        );
    }
}
