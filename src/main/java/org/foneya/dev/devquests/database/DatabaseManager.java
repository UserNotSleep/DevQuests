package org.foneya.dev.devquests.database;

import org.bukkit.plugin.Plugin;
import org.foneya.dev.devquests.Quest;

import java.io.File;
import java.sql.*;
import java.util.UUID;
import java.util.logging.Level;

public class DatabaseManager {
    private final Plugin plugin;
    private Connection connection;

    public DatabaseManager(Plugin plugin) {
        this.plugin = plugin;
        initializeDatabase();
    }

    private void initializeDatabase() {
        try {
            String dbFile = plugin.getConfig().getString("database.file", "quests.db");
            String dbPath = new File(plugin.getDataFolder(), dbFile).getAbsolutePath();
            connection = DriverManager.getConnection("jdbc:sqlite:" + dbPath);
            connection.setAutoCommit(false);
            createTables();
            connection.commit();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to setup database", e);
            if (connection != null) {
                try {
                    connection.rollback();
                } catch (SQLException ex) {
                    plugin.getLogger().log(Level.SEVERE, "Failed to rollback transaction", ex);
                }
            }
        }
    }

    private void createTables() throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.addBatch(
                "CREATE TABLE IF NOT EXISTS quest_progress (" +
                    "player_uuid TEXT NOT NULL, " +
                    "quest_id TEXT NOT NULL, " +
                    "progress INTEGER DEFAULT 0, " +
                    "status TEXT NOT NULL, " +
                    "updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, " +
                    "PRIMARY KEY (player_uuid, quest_id))");

            statement.addBatch(
                "CREATE TABLE IF NOT EXISTS player_progression (" +
                    "player_uuid TEXT NOT NULL, " +
                    "quest_line_id TEXT NOT NULL, " +
                    "progression INTEGER DEFAULT 0, " +
                    "updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, " +
                    "PRIMARY KEY (player_uuid, quest_line_id))");

            statement.addBatch(
                "CREATE INDEX IF NOT EXISTS idx_quest_progress_status ON quest_progress(status)");

            statement.executeBatch();
        }
    }

    public void updateQuestStatus(UUID playerId, String questId, String status) {
        try {
            String sql = "INSERT INTO quest_progress (player_uuid, quest_id, progress, status, updated_at) " +
                        "VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP) " +
                        "ON CONFLICT(player_uuid, quest_id) DO UPDATE SET " +
                        "status = excluded.status, " +
                        "progress = ?, " +
                        "updated_at = CURRENT_TIMESTAMP";

            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                int progress = status.equals("ACTIVE") ? 0 : getQuestProgress(playerId, questId);
                statement.setString(1, playerId.toString());
                statement.setString(2, questId);
                statement.setInt(3, progress);
                statement.setString(4, status);
                statement.setInt(5, progress);
                statement.executeUpdate();
                connection.commit();
            }
        } catch (SQLException e) {
            try {
                connection.rollback();
            } catch (SQLException ex) {
                plugin.getLogger().log(Level.SEVERE, "Failed to rollback transaction", ex);
            }
            plugin.getLogger().log(Level.SEVERE, "Failed to update quest status", e);
        }
    }

    public void incrementQuestProgress(UUID playerId, String questId) {
        try {
            String sql = "INSERT INTO quest_progress (player_uuid, quest_id, progress, status, updated_at) " +
                        "VALUES (?, ?, 1, 'ACTIVE', CURRENT_TIMESTAMP) " +
                        "ON CONFLICT(player_uuid, quest_id) DO UPDATE SET " +
                        "progress = quest_progress.progress + 1, " +
                        "updated_at = CURRENT_TIMESTAMP";

            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, playerId.toString());
                statement.setString(2, questId);
                statement.executeUpdate();
                connection.commit();
            }
        } catch (SQLException e) {
            try {
                connection.rollback();
            } catch (SQLException ex) {
                plugin.getLogger().log(Level.SEVERE, "Failed to rollback transaction", ex);
            }
            plugin.getLogger().log(Level.SEVERE, "Failed to increment quest progress", e);
        }
    }

    public void updateQuestProgressAbsolute(UUID playerId, String questId, int progress) {
        try {
            String sql = "INSERT INTO quest_progress (player_uuid, quest_id, progress, status, updated_at) " +
                        "VALUES (?, ?, ?, 'ACTIVE', CURRENT_TIMESTAMP) " +
                        "ON CONFLICT(player_uuid, quest_id) DO UPDATE SET " +
                        "progress = ?, " +
                        "updated_at = CURRENT_TIMESTAMP";

            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, playerId.toString());
                statement.setString(2, questId);
                statement.setInt(3, progress);
                statement.setInt(4, progress);
                statement.executeUpdate();
                connection.commit();
            }
        } catch (SQLException e) {
            try {
                connection.rollback();
            } catch (SQLException ex) {
                plugin.getLogger().log(Level.SEVERE, "Failed to rollback transaction", ex);
            }
            plugin.getLogger().log(Level.SEVERE, "Failed to update quest progress", e);
        }
    }

    public int getQuestProgress(UUID playerId, String questId) {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT COALESCE(progress, 0) as progress FROM quest_progress WHERE player_uuid = ? AND quest_id = ?")) {
            statement.setString(1, playerId.toString());
            statement.setString(2, questId);

            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getInt("progress") : 0;
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to get quest progress", e);
            return 0;
        }
    }

    public String getQuestStatus(UUID playerId, String questId) {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT status FROM quest_progress WHERE player_uuid = ? AND quest_id = ?")) {
            statement.setString(1, playerId.toString());
            statement.setString(2, questId);

            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getString("status") : null;
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to get quest status", e);
            return null;
        }
    }

    public int getPlayerProgression(UUID playerId, String questLineId) {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT COALESCE(progression, 0) as progression FROM player_progression WHERE player_uuid = ? AND quest_line_id = ?")) {
            statement.setString(1, playerId.toString());
            statement.setString(2, questLineId);

            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getInt("progression") : 0;
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to get player progression", e);
            return 0;
        }
    }

    public void updatePlayerProgression(UUID playerId, String questLineId, int progression) {
        try {
            String sql = "INSERT INTO player_progression (player_uuid, quest_line_id, progression, updated_at) " +
                        "VALUES (?, ?, ?, CURRENT_TIMESTAMP) " +
                        "ON CONFLICT(player_uuid, quest_line_id) DO UPDATE SET " +
                        "progression = MAX(player_progression.progression, excluded.progression), " +
                        "updated_at = CURRENT_TIMESTAMP";

            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, playerId.toString());
                statement.setString(2, questLineId);
                statement.setInt(3, progression);
                statement.executeUpdate();
                connection.commit();
            }
        } catch (SQLException e) {
            try {
                connection.rollback();
            } catch (SQLException ex) {
                plugin.getLogger().log(Level.SEVERE, "Failed to rollback transaction", ex);
            }
            plugin.getLogger().log(Level.SEVERE, "Failed to update player progression", e);
        }
    }

    public void close() {
        if (connection != null) {
            try {
                connection.commit();
                connection.close();
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to close database connection", e);
            }
        }
    }
}