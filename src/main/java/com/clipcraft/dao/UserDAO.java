
package com.clipcraft.dao;

import com.clipcraft.database.DatabaseConnection;
import com.clipcraft.model.User;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Optional;

/**
 * Data Access Object for the SQLite Users table (registration, lookup by email/username,
 * uniqueness checks, and password hash updates using PreparedStatement).
 */
public class UserDAO {

    // Register a new user
    public int createUser(String username, String email,
                          String passwordHash, String passwordSalt)
            throws SQLException {

        String sql = """
            INSERT INTO Users
            (username, email, password_hash, password_salt)
            VALUES (?, ?, ?, ?)
            """;

        try (Connection connection =
                     DatabaseConnection.getConnection();

             PreparedStatement statement =
                     connection.prepareStatement(
                             sql, Statement.RETURN_GENERATED_KEYS)) {

            statement.setString(1, username);
            statement.setString(2, email);
            statement.setString(3, passwordHash);
            statement.setString(4, passwordSalt);

            int affectedRows = statement.executeUpdate();

            if (affectedRows == 0) {
                throw new SQLException("User registration failed.");
            }

            try (ResultSet keys = statement.getGeneratedKeys()) {

                if (keys.next()) {
                    return keys.getInt(1);
                }
            }

            // SQLite fallback
            try (Statement idStatement = connection.createStatement();
                 ResultSet result = idStatement.executeQuery(
                         "SELECT last_insert_rowid()")) {

                if (result.next()) {
                    return result.getInt(1);
                }
            }
        }

        throw new SQLException("Could not retrieve user ID.");
    }

    // Find user by email
    public Optional<User> findByEmail(String email)
            throws SQLException {

        String sql = """
            SELECT * FROM Users
            WHERE lower(email) = lower(?)
            """;

        try (Connection connection =
                     DatabaseConnection.getConnection();

             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, email);

            try (ResultSet result = statement.executeQuery()) {

                if (result.next()) {
                    return Optional.of(mapUser(result));
                }
            }
        }

        return Optional.empty();
    }

    // Find user by either email or username
    public Optional<User> findByEmailOrUsername(String identifier)
            throws SQLException {

        String sql = """
            SELECT * FROM Users
            WHERE lower(email) = lower(?) OR lower(username) = lower(?)
            LIMIT 1
            """;

        try (Connection connection =
                     DatabaseConnection.getConnection();

             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, identifier);
            statement.setString(2, identifier);

            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.of(mapUser(result));
                }
            }
        }

        return Optional.empty();
    }

    // Update user password hash and salt
    public boolean updatePassword(int userId, String passwordHash, String passwordSalt)
            throws SQLException {

        String sql = """
            UPDATE Users
            SET password_hash = ?, password_salt = ?
            WHERE user_id = ?
            """;

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, passwordHash);
            statement.setString(2, passwordSalt);
            statement.setInt(3, userId);

            return statement.executeUpdate() > 0;
        }
    }

    // Find user by ID
    public Optional<User> findById(int userId)
            throws SQLException {

        String sql = """
            SELECT * FROM Users
            WHERE user_id = ?
            """;

        try (Connection connection =
                     DatabaseConnection.getConnection();

             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setInt(1, userId);

            try (ResultSet result = statement.executeQuery()) {

                if (result.next()) {
                    return Optional.of(mapUser(result));
                }
            }
        }

        return Optional.empty();
    }

    // Check whether email exists (case-insensitive)
    public boolean emailExists(String email)
            throws SQLException {

        String sql = """
            SELECT 1 FROM Users
            WHERE lower(email) = lower(?)
            LIMIT 1
            """;

        try (Connection connection =
                     DatabaseConnection.getConnection();

             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, email);

            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    // Check whether username exists (case-insensitive)
    public boolean usernameExists(String username)
            throws SQLException {

        String sql = """
            SELECT 1 FROM Users
            WHERE lower(username) = lower(?)
            LIMIT 1
            """;

        try (Connection connection =
                     DatabaseConnection.getConnection();

             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, username);

            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    // Convert database row into User object
    private User mapUser(ResultSet result)
            throws SQLException {

        return new User(
                result.getInt("user_id"),
                result.getString("username"),
                result.getString("email"),
                result.getString("password_hash"),
                result.getString("password_salt"),
                result.getString("created_at")
        );
    }
}

