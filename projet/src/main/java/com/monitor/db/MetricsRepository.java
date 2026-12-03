package com.monitor.db;

import com.monitor.metrics.Metrics;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

public class MetricsRepository {

    public void insert(String serverId, Metrics m) throws SQLException {
        insertBatch(serverId, List.of(m));
    }

    public void insertBatch(String serverId, List<Metrics> list) throws SQLException {
        if (list.isEmpty()) return;
        String sql = "INSERT INTO metrics(server_id,ts,cpu_percent,mem_used,mem_total,disk_used,disk_total)"
                + " VALUES (?,?,?,?,?,?,?)";
        try (Connection c = Db.get().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            c.setAutoCommit(false);
            try {
                for (Metrics m : list) {
                    ps.setString(1, serverId);
                    ps.setTimestamp(2, new Timestamp(m.timestamp()));
                    ps.setDouble(3, m.cpuPercent());
                    ps.setLong(4, m.memUsed());
                    ps.setLong(5, m.memTotal());
                    ps.setLong(6, m.diskUsed());
                    ps.setLong(7, m.diskTotal());
                    ps.addBatch();
                }
                ps.executeBatch();
                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        }
    }

    public List<Metrics> findBetween(String serverId, long fromMs, long toMs) throws SQLException {
        String sql = "SELECT ts,cpu_percent,mem_used,mem_total,disk_used,disk_total FROM metrics"
                + " WHERE server_id=? AND ts>=? AND ts<=? ORDER BY ts";
        List<Metrics> out = new ArrayList<>();
        try (Connection c = Db.get().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, serverId);
            ps.setTimestamp(2, new Timestamp(fromMs));
            ps.setTimestamp(3, new Timestamp(toMs));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new Metrics(rs.getTimestamp(1).getTime(), rs.getDouble(2),
                            rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getLong(6)));
                }
            }
        }
        return out;
    }

    /** Taches et notifications de la periode, pour la frise du rejeu. */
    public List<TimelineEvent> findTimeline(long fromMs, long toMs) throws SQLException {
        List<TimelineEvent> out = new ArrayList<>();
        try (Connection c = Db.get().getConnection()) {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT started_at,name,status,error_message FROM tasks"
                            + " WHERE started_at>=? AND started_at<=?")) {
                ps.setTimestamp(1, new Timestamp(fromMs));
                ps.setTimestamp(2, new Timestamp(toMs));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String status = rs.getString(3);
                        String err = rs.getString(4);
                        String label = rs.getString(2) + " : " + status
                                + (err != null && !err.isBlank() ? " (" + err + ")" : "");
                        String level = "FAILED".equals(status) ? "CRITICAL" : "INFO";
                        out.add(new TimelineEvent(rs.getTimestamp(1).getTime(), "task", level, label));
                    }
                }
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT created_at,level,message FROM notifications"
                            + " WHERE created_at>=? AND created_at<=?")) {
                ps.setTimestamp(1, new Timestamp(fromMs));
                ps.setTimestamp(2, new Timestamp(toMs));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        out.add(new TimelineEvent(rs.getTimestamp(1).getTime(), "notif",
                                rs.getString(2), rs.getString(3)));
                    }
                }
            }
        }
        return out;
    }

    public void insertNotification(String level, String source, String message, long tsMs)
            throws SQLException {
        String sql = "INSERT INTO notifications(level,source,message,created_at) VALUES (?,?,?,?)";
        try (Connection c = Db.get().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, level);
            ps.setString(2, source);
            ps.setString(3, message);
            ps.setTimestamp(4, new Timestamp(tsMs));
            ps.executeUpdate();
        }
    }

    public void insertTask(String id, String name, String status, int progress,
                           long startedMs, long endedMs, String error) throws SQLException {
        String sql = "INSERT INTO tasks(id,name,status,progress,started_at,ended_at,error_message)"
                + " VALUES (?,?,?,?,?,?,?)";
        try (Connection c = Db.get().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, name);
            ps.setString(3, status);
            ps.setInt(4, progress);
            ps.setTimestamp(5, new Timestamp(startedMs));
            ps.setTimestamp(6, new Timestamp(endedMs));
            ps.setString(7, error);
            ps.executeUpdate();
        }
    }

    /** Supprime au plus 'batch' lignes plus vieilles que cutoffMs. Retourne le nombre supprime. */
    public int deleteOlderThan(String table, long cutoffMs, int batch) throws SQLException {
        String column;
        switch (table) {
            case "metrics": column = "ts"; break;
            case "tasks": column = "started_at"; break;
            case "notifications": column = "created_at"; break;
            default: throw new IllegalArgumentException("table inconnue : " + table);
        }
        String sql = "DELETE FROM " + table + " WHERE " + column + " < ? LIMIT ?";
        try (Connection c = Db.get().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setTimestamp(1, new Timestamp(cutoffMs));
            ps.setInt(2, batch);
            return ps.executeUpdate();
        }
    }

    /** Purge par lots de toutes les tables. Retourne le total supprime. */
    public int purge(int retentionDays, int batch) throws SQLException {
        long cutoff = System.currentTimeMillis() - retentionDays * 86_400_000L;
        int total = 0;
        for (String table : new String[]{"metrics", "tasks", "notifications"}) {
            int n;
            do {
                n = deleteOlderThan(table, cutoff, batch);
                total += n;
            } while (n > 0);
        }
        return total;
    }
}
