
package com.clipcraft.database;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Manages JDBC connections to the local SQLite database (data/ClipCraftDB.db).
 * Enables foreign key constraints, WAL journal mode for concurrent access, and a busy timeout.
 */
public class DatabaseConnection {

    // Database will be created inside the project folder
    private static final Path DATABASE_PATH =
            Path.of("data", "ClipCraftDB.db").toAbsolutePath();

    // SQLite connection URL
    private static final String URL =
            "jdbc:sqlite:" + DATABASE_PATH;

    // Private constructor prevents unnecessary objects
    private DatabaseConnection() {
    }

    // Establish database connection
    public static Connection getConnection() throws SQLException {

        try {
            // Create data folder if it does not exist
            Files.createDirectories(DATABASE_PATH.getParent());

        } catch (IOException e) {
            throw new SQLException(
                    "Unable to create database folder.", e
            );
        }

        Connection connection = DriverManager.getConnection(URL);

        try (Statement statement = connection.createStatement()) {

            // Enable foreign key checking
            statement.execute("PRAGMA foreign_keys = ON");

            // Enable WAL mode for safe concurrent reads/writes from background threads
            statement.execute("PRAGMA journal_mode = WAL");

            // Set database busy timeout
            statement.execute("PRAGMA busy_timeout = 5000");

        } catch (SQLException e) {
            connection.close();
            throw e;
        }

        return connection;
    }

    // Get database location
    public static String getDatabasePath() {
        return DATABASE_PATH.toString();
    }
}
