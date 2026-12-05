package com.monitor.notif;

import com.monitor.core.Notifier;
import com.monitor.db.MetricsRepository;

import jakarta.servlet.AsyncContext;

import java.io.IOException;
import java.io.PrintWriter;
import java.sql.SQLException;
import java.util.concurrent.CopyOnWriteArrayList;

public class NotifBroadcaster implements Notifier {

    private final CopyOnWriteArrayList<AsyncContext> clients =
            new CopyOnWriteArrayList<>();

    private final MetricsRepository repository = new MetricsRepository();

    public void addClient(AsyncContext client) {
        if (client != null) {
            clients.addIfAbsent(client);
        }
    }

    public void removeClient(AsyncContext client) {
        clients.remove(client);
    }

    @Override
    public void publish(String level, String source, String message) {

        if (level == null ||
                !(level.equals("INFO") ||
                  level.equals("WARN") ||
                  level.equals("CRITICAL"))) {
            throw new IllegalArgumentException("Niveau de notification invalide");
        }

        long timestamp = System.currentTimeMillis();

        // Enregistrement en base de données
        try {
            repository.insertNotification(level, source, message, timestamp);
        } catch (SQLException e) {
            System.err.println("Erreur lors de l'enregistrement de la notification : "
                    + e.getMessage());
        }

        // Préparation du message SSE au format JSON
        String json = "{"
                + "\"level\":\"" + escapeJson(level) + "\","
                + "\"source\":\"" + escapeJson(source) + "\","
                + "\"message\":\"" + escapeJson(message) + "\","
                + "\"timestamp\":" + timestamp
                + "}";

        // Diffusion aux clients connectés
        for (AsyncContext client : clients) {
            try {
                synchronized (client) {
                    PrintWriter writer = client.getResponse().getWriter();

                    writer.print("event: notification\n");
                    writer.print("data: " + json + "\n\n");
                    writer.flush();

                    if (writer.checkError()) {
                        throw new IOException("Échec de l'envoi SSE");
                    }
                }
            } catch (Exception e) {
                removeClient(client);
                try {
                    client.complete();
                } catch (Exception ignored) {
                    // Le client est peut-être déjà déconnecté.
                }
            }
        }
    }

    private String escapeJson(String value) {
        if (value == null) {
            return "";
        }

        return value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}