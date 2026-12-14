
package com.clipcraft.database;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;

/**
 * Initializes all 8 relational SQLite tables (Users, Projects, MediaFiles, Tracks,
 * TimelineClips, EditOperations, ExportHistory, AppSettings), creates indexes, and runs
 * non-destructive column migrations inside a single transaction on startup.
 */
public class DatabaseInitializer {

    public static void initialize() throws SQLException {

        String[] tables = {

                // 1. USERS TABLE
                """
            CREATE TABLE IF NOT EXISTS Users (
                user_id INTEGER PRIMARY KEY AUTOINCREMENT,
                username TEXT NOT NULL,
                email TEXT NOT NULL UNIQUE,
                password_hash TEXT NOT NULL,
                password_salt TEXT NOT NULL,
                created_at TEXT DEFAULT CURRENT_TIMESTAMP
            )
            """,

                // 2. PROJECTS TABLE
                """
            CREATE TABLE IF NOT EXISTS Projects (
                project_id INTEGER PRIMARY KEY AUTOINCREMENT,
                user_id INTEGER NOT NULL,
                project_name TEXT NOT NULL,
                project_path TEXT NOT NULL,
                created_at TEXT DEFAULT CURRENT_TIMESTAMP,
                updated_at TEXT DEFAULT CURRENT_TIMESTAMP,

                FOREIGN KEY (user_id)
                REFERENCES Users(user_id)
                ON DELETE CASCADE,

                UNIQUE(user_id, project_name)
            )
            """,

                // 3. MEDIA FILES TABLE
                """
            CREATE TABLE IF NOT EXISTS MediaFiles (
                media_id INTEGER PRIMARY KEY AUTOINCREMENT,
                project_id INTEGER NOT NULL,
                original_filename TEXT NOT NULL,
                stored_filename TEXT NOT NULL,
                file_path TEXT NOT NULL,
                media_type TEXT NOT NULL
                    CHECK(media_type IN ('VIDEO','IMAGE','AUDIO')),
                file_size INTEGER DEFAULT 0,
                duration REAL DEFAULT 0,
                width INTEGER,
                height INTEGER,
                imported_at TEXT DEFAULT CURRENT_TIMESTAMP,

                FOREIGN KEY (project_id)
                REFERENCES Projects(project_id)
                ON DELETE CASCADE,

                UNIQUE(project_id, file_path)
            )
            """,

                // 4. TRACKS TABLE
                """
            CREATE TABLE IF NOT EXISTS Tracks (
                track_id INTEGER PRIMARY KEY AUTOINCREMENT,
                project_id INTEGER NOT NULL,
                track_name TEXT NOT NULL,
                track_type TEXT NOT NULL
                    CHECK(track_type IN ('VIDEO','AUDIO','OVERLAY')),
                track_order INTEGER NOT NULL DEFAULT 0,
                is_visible INTEGER NOT NULL DEFAULT 1,
                is_muted INTEGER NOT NULL DEFAULT 0,
                created_at TEXT DEFAULT CURRENT_TIMESTAMP,

                FOREIGN KEY (project_id)
                REFERENCES Projects(project_id)
                ON DELETE CASCADE
            )
            """,

                // 5. TIMELINE CLIPS TABLE
                """
            CREATE TABLE IF NOT EXISTS TimelineClips (
                clip_id INTEGER PRIMARY KEY AUTOINCREMENT,
                track_id INTEGER NOT NULL,
                media_id INTEGER,
                clip_type TEXT NOT NULL
                    CHECK(clip_type IN
                    ('VIDEO','AUDIO','IMAGE','TEXT')),
                clip_name TEXT NOT NULL,
                start_time REAL NOT NULL DEFAULT 0
                    CHECK(start_time >= 0),
                source_in REAL NOT NULL DEFAULT 0
                    CHECK(source_in >= 0),
                source_out REAL,
                duration REAL NOT NULL DEFAULT 0
                    CHECK(duration >= 0),
                position_index INTEGER NOT NULL DEFAULT 0,
                text_content TEXT,
                font_size INTEGER NOT NULL DEFAULT 40,
                font_family TEXT NOT NULL DEFAULT 'Arial Bold',
                text_color TEXT NOT NULL DEFAULT '#FFFFFF',
                text_position TEXT NOT NULL DEFAULT 'BOTTOM',
                text_x REAL NOT NULL DEFAULT 0.5,
                text_y REAL NOT NULL DEFAULT 0.88,
                text_bg_enabled INTEGER NOT NULL DEFAULT 0,
                text_bg_color TEXT NOT NULL DEFAULT '#000000',
                volume REAL NOT NULL DEFAULT 1.0,
                fade_in REAL NOT NULL DEFAULT 0.0,
                fade_out REAL NOT NULL DEFAULT 0.0,
                target_track_id INTEGER,
                transition_type TEXT NOT NULL DEFAULT 'NONE',
                transition_duration REAL NOT NULL DEFAULT 0.0,
                filter_preset TEXT NOT NULL DEFAULT 'NONE',
                brightness REAL NOT NULL DEFAULT 0.0,
                contrast REAL NOT NULL DEFAULT 1.0,
                saturation REAL NOT NULL DEFAULT 1.0,
                blur REAL NOT NULL DEFAULT 0.0,

                CHECK(source_out IS NULL OR source_out >= source_in),

                FOREIGN KEY (track_id)
                REFERENCES Tracks(track_id)
                ON DELETE CASCADE,

                FOREIGN KEY (media_id)
                REFERENCES MediaFiles(media_id)
                ON DELETE SET NULL,

                FOREIGN KEY (target_track_id)
                REFERENCES Tracks(track_id)
                ON DELETE SET NULL
            )
            """,

                // 6. EDIT OPERATIONS TABLE
                """
            CREATE TABLE IF NOT EXISTS EditOperations (
                operation_id INTEGER PRIMARY KEY AUTOINCREMENT,
                project_id INTEGER NOT NULL,
                clip_id INTEGER,
                operation_type TEXT NOT NULL,
                parameters_json TEXT,
                created_at TEXT DEFAULT CURRENT_TIMESTAMP,

                FOREIGN KEY (project_id)
                REFERENCES Projects(project_id)
                ON DELETE CASCADE,

                FOREIGN KEY (clip_id)
                REFERENCES TimelineClips(clip_id)
                ON DELETE SET NULL
            )
            """,

                // 7. EXPORT HISTORY TABLE
                """
            CREATE TABLE IF NOT EXISTS ExportHistory (
                export_id INTEGER PRIMARY KEY AUTOINCREMENT,
                project_id INTEGER NOT NULL,
                output_filename TEXT NOT NULL,
                output_path TEXT NOT NULL,
                resolution TEXT,
                frame_rate INTEGER,
                format TEXT DEFAULT 'MP4',
                export_status TEXT DEFAULT 'PENDING',
                created_at TEXT DEFAULT CURRENT_TIMESTAMP,

                FOREIGN KEY (project_id)
                REFERENCES Projects(project_id)
                ON DELETE CASCADE
            )
            """,

                // 8. APP SETTINGS TABLE
                """
            CREATE TABLE IF NOT EXISTS AppSettings (
                setting_id INTEGER PRIMARY KEY AUTOINCREMENT,
                user_id INTEGER,
                setting_key TEXT NOT NULL,
                setting_value TEXT,

                FOREIGN KEY (user_id)
                REFERENCES Users(user_id)
                ON DELETE CASCADE,

                UNIQUE(user_id, setting_key)
            )
            """
        };

        // Open database connection
        try (Connection connection =
                     DatabaseConnection.getConnection()) {

            connection.setAutoCommit(false);

            try (Statement statement =
                         connection.createStatement()) {

                // Create all tables
                for (String sql : tables) {
                    statement.execute(sql);
                }

                // Non-destructive migration for existing databases
                ensureTrackColumns(statement);
                ensureTimelineClipColumns(statement);

                // Create indexes for frequently searched records
                statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_projects_user
                    ON Projects(user_id)
                    """);

                statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_media_project
                    ON MediaFiles(project_id)
                    """);

                statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_tracks_project
                    ON Tracks(project_id)
                    """);

                statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_clips_track
                    ON TimelineClips(track_id)
                    """);

                statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_operations_project
                    ON EditOperations(project_id)
                    """);

                statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_exports_project
                    ON ExportHistory(project_id)
                    """);
            }

            connection.commit();

            System.out.println(
                    "ClipCraft database initialized successfully!"
            );

            System.out.println(
                    "Database location: " +
                            DatabaseConnection.getDatabasePath()
            );

        } catch (SQLException e) {
            throw e;
        }
    }

    private static void ensureTrackColumns(Statement statement) throws SQLException {
        Set<String> existing = new HashSet<>();
        try (ResultSet rs = statement.executeQuery("PRAGMA table_info(Tracks)")) {
            while (rs.next()) {
                existing.add(rs.getString("name").toLowerCase());
            }
        }

        String[][] requiredColumns = {
                {"is_visible", "INTEGER NOT NULL DEFAULT 1"},
                {"is_muted", "INTEGER NOT NULL DEFAULT 0"}
        };

        for (String[] col : requiredColumns) {
            if (!existing.contains(col[0])) {
                statement.execute("ALTER TABLE Tracks ADD COLUMN " + col[0] + " " + col[1]);
            }
        }
    }

    private static void ensureTimelineClipColumns(Statement statement) throws SQLException {
        Set<String> existing = new HashSet<>();
        try (ResultSet rs = statement.executeQuery("PRAGMA table_info(TimelineClips)")) {
            while (rs.next()) {
                existing.add(rs.getString("name").toLowerCase());
            }
        }

        String[][] requiredColumns = {
                {"font_size", "INTEGER NOT NULL DEFAULT 40"},
                {"font_family", "TEXT NOT NULL DEFAULT 'Arial Bold'"},
                {"text_color", "TEXT NOT NULL DEFAULT '#FFFFFF'"},
                {"text_position", "TEXT NOT NULL DEFAULT 'BOTTOM'"},
                {"text_x", "REAL NOT NULL DEFAULT 0.5"},
                {"text_y", "REAL NOT NULL DEFAULT 0.88"},
                {"text_bg_enabled", "INTEGER NOT NULL DEFAULT 0"},
                {"text_bg_color", "TEXT NOT NULL DEFAULT '#000000'"},
                {"volume", "REAL NOT NULL DEFAULT 1.0"},
                {"fade_in", "REAL NOT NULL DEFAULT 0.0"},
                {"fade_out", "REAL NOT NULL DEFAULT 0.0"},
                {"target_track_id", "INTEGER"},
                {"transition_type", "TEXT NOT NULL DEFAULT 'NONE'"},
                {"transition_duration", "REAL NOT NULL DEFAULT 0.0"},
                {"filter_preset", "TEXT NOT NULL DEFAULT 'NONE'"},
                {"brightness", "REAL NOT NULL DEFAULT 0.0"},
                {"contrast", "REAL NOT NULL DEFAULT 1.0"},
                {"saturation", "REAL NOT NULL DEFAULT 1.0"},
                {"blur", "REAL NOT NULL DEFAULT 0.0"}
        };

        for (String[] col : requiredColumns) {
            if (!existing.contains(col[0])) {
                statement.execute("ALTER TABLE TimelineClips ADD COLUMN " + col[0] + " " + col[1]);
            }
        }
    }
}
