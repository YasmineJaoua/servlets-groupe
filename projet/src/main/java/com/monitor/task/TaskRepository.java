package com.monitor.task;

import com.monitor.db.Db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;

/**
 * Acces a la table "tasks".
 * PreparedStatement protege contre les injections SQL ;
 * try-with-resources ferme automatiquement les connexions.
 */
public class TaskRepository {

    /** Enregistre une nouvelle tache. */
    public void insert(Task t) throws SQLException {
        String sql = """
            INSERT INTO tasks (id, name, status, progress, started_at, ended_at, error_message)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """;

        try (Connection c = Db.get().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, t.id);
            ps.setString(2, t.name);
            ps.setString(3, t.status);
            ps.setInt(4, t.progress);
            ps.setTimestamp(5, toTimestamp(t.startedAt));
            ps.setTimestamp(6, toTimestamp(t.endedAt));
            ps.setString(7, t.errorMessage);
            ps.executeUpdate();
        }
    }

    /** Met a jour l'etat d'une tache existante. */
    public void update(Task t) throws SQLException {
        String sql = """
            UPDATE tasks
               SET status        = ?,
                   progress      = ?,
                   ended_at      = ?,
                   error_message = ?
             WHERE id = ?
            """;

        try (Connection c = Db.get().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, t.status);
            ps.setInt(2, t.progress);
            ps.setTimestamp(3, toTimestamp(t.endedAt));
            ps.setString(4, t.errorMessage);
            ps.setString(5, t.id);
            ps.executeUpdate();
        }
    }

    /** 0 signifie "pas encore defini" : on stocke NULL. */
    private static Timestamp toTimestamp(long millis) {
        return millis > 0 ? new Timestamp(millis) : null;
    }
}