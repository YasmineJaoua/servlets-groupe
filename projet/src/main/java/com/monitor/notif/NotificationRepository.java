
package com.monitor.notif;

import com.monitor.db.Db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class NotificationRepository {

    public List<Notification> findLatest(int limit) throws SQLException {

        String sql = """
            SELECT id, level, source, message, created_at
            FROM notifications
            ORDER BY created_at DESC, id DESC
            LIMIT ?
            """;

        List<Notification> notifications = new ArrayList<>();

        try (Connection connection = Db.get().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, Math.max(1, Math.min(limit, 200)));

            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    notifications.add(new Notification(
                        String.valueOf(rs.getLong("id")),
                        rs.getString("level"),
                        rs.getString("source"),
                        rs.getString("message"),
                        rs.getTimestamp("created_at").getTime()
                    ));
                }
            }
        }

        return notifications;
    }
}
