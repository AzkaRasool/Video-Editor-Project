
package com.clipcraft.dao;

import com.clipcraft.database.DatabaseConnection;

import java.sql.*;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Data Access Object for the SQLite AppSettings key-value table, supporting both
 * per-user preferences (ON CONFLICT upsert) and global pre-login settings (user_id IS NULL).
 */
public class AppSettingsDAO {

    // Insert a setting or update it if it already exists
    public void saveSetting(int userId, String key, String value)
            throws SQLException {

        String sql = """
            INSERT INTO AppSettings
            (user_id, setting_key, setting_value)
            VALUES (?, ?, ?)
            ON CONFLICT(user_id, setting_key)
            DO UPDATE SET setting_value = excluded.setting_value
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, userId);
            ps.setString(2, key);
            ps.setString(3, value);

            ps.executeUpdate();
        }
    }

    // Retrieve one setting
    public Optional<String> getSetting(int userId, String key)
            throws SQLException {

        String sql = """
            SELECT setting_value FROM AppSettings
            WHERE user_id = ? AND setting_key = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, userId);
            ps.setString(2, key);

            try (ResultSet rs = ps.executeQuery()) {

                if (rs.next()) {
                    return Optional.ofNullable(
                            rs.getString("setting_value")
                    );
                }
            }
        }

        return Optional.empty();
    }

    // Retrieve all settings for a user
    public Map<String, String> getAllSettings(int userId)
            throws SQLException {

        Map<String, String> settings = new HashMap<>();

        String sql = """
            SELECT setting_key, setting_value
            FROM AppSettings
            WHERE user_id = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, userId);

            try (ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {
                    settings.put(
                            rs.getString("setting_key"),
                            rs.getString("setting_value")
                    );
                }
            }
        }

        return settings;
    }

    // Delete one setting
    public boolean deleteSetting(int userId, String key)
            throws SQLException {

        String sql = """
            DELETE FROM AppSettings
            WHERE user_id = ? AND setting_key = ?
            """;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, userId);
            ps.setString(2, key);

            return ps.executeUpdate() > 0;
        }
    }

    // App-wide (pre-login) setting stored with user_id IS NULL
    public void saveGlobalSetting(String key, String value) throws SQLException {
        String deleteSql = "DELETE FROM AppSettings WHERE user_id IS NULL AND setting_key = ?";
        String insertSql = "INSERT INTO AppSettings (user_id, setting_key, setting_value) VALUES (NULL, ?, ?)";

        try (Connection con = DatabaseConnection.getConnection()) {
            con.setAutoCommit(false);
            try {
                try (PreparedStatement del = con.prepareStatement(deleteSql)) {
                    del.setString(1, key);
                    del.executeUpdate();
                }
                try (PreparedStatement ins = con.prepareStatement(insertSql)) {
                    ins.setString(1, key);
                    ins.setString(2, value);
                    ins.executeUpdate();
                }
                con.commit();
            } catch (SQLException e) {
                con.rollback();
                throw e;
            }
        }
    }

    public Optional<String> getGlobalSetting(String key) throws SQLException {
        String sql = "SELECT setting_value FROM AppSettings WHERE user_id IS NULL AND setting_key = ? LIMIT 1";
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.ofNullable(rs.getString("setting_value"));
                }
            }
        }
        return Optional.empty();
    }

    public void deleteGlobalSetting(String key) throws SQLException {
        String sql = "DELETE FROM AppSettings WHERE user_id IS NULL AND setting_key = ?";
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, key);
            ps.executeUpdate();
        }
    }
}

