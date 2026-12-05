
package com.monitor.notif;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.io.PrintWriter;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

@WebServlet(
    urlPatterns = {
        "/notifications/stream",
        "/notifications/history"
    },
    asyncSupported = true
)
public class NotifServlet extends HttpServlet {

    private final NotificationRepository repository =
            new NotificationRepository();

    private static final long HEARTBEAT_INTERVAL = 20;

    @Override
    protected void doGet(
            HttpServletRequest request,
            HttpServletResponse response)
            throws ServletException, IOException {

        String path = request.getServletPath();

        if (path.endsWith("/stream")) {
            handleStream(request, response);
        } else if (path.endsWith("/history")) {
            handleHistory(request, response);
        } else {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
        }
    }

    // Flux SSE : notifications en temps réel
    private void handleStream(
            HttpServletRequest request,
            HttpServletResponse response)
            throws IOException {

        response.setContentType("text/event-stream");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("Connection", "keep-alive");

        AsyncContext async = request.startAsync();
        async.setTimeout(0);

        NotifBroadcaster broadcaster =
                (NotifBroadcaster) getServletContext()
                        .getAttribute("notifier");

        if (broadcaster == null) {
            async.complete();
            return;
        }

        broadcaster.addClient(async);

        // Nettoyage lorsque le client se déconnecte
        async.addListener(new AsyncListener() {

            @Override
            public void onComplete(AsyncEvent event) {
                broadcaster.removeClient(async);
            }

            @Override
            public void onTimeout(AsyncEvent event) {
                broadcaster.removeClient(async);
            }

            @Override
            public void onError(AsyncEvent event) {
                broadcaster.removeClient(async);
            }

            @Override
            public void onStartAsync(AsyncEvent event) {
                event.getAsyncContext().addListener(this);
            }
        });

        // Heartbeat toutes les 20 secondes
        Object schedulerObject =
                getServletContext().getAttribute("scheduler");

        if (schedulerObject instanceof ScheduledExecutorService scheduler) {

            ScheduledFuture<?> heartbeat = scheduler.scheduleAtFixedRate(
                () -> sendHeartbeat(async, broadcaster),
                HEARTBEAT_INTERVAL,
                HEARTBEAT_INTERVAL,
                TimeUnit.SECONDS
            );

            async.addListener(new AsyncListener() {

                private void stopHeartbeat() {
                    heartbeat.cancel(false);
                }

                @Override
                public void onComplete(AsyncEvent event) {
                    stopHeartbeat();
                }

                @Override
                public void onTimeout(AsyncEvent event) {
                    stopHeartbeat();
                }

                @Override
                public void onError(AsyncEvent event) {
                    stopHeartbeat();
                }

                @Override
                public void onStartAsync(AsyncEvent event) {
                    event.getAsyncContext().addListener(this);
                }
            });
        }
    }

    // Envoi périodique d'un heartbeat SSE
    private void sendHeartbeat(
            AsyncContext async,
            NotifBroadcaster broadcaster) {

        try {
            synchronized (async) {
                PrintWriter writer = async.getResponse().getWriter();
                writer.print(": ping\n\n");
                writer.flush();

                if (writer.checkError()) {
                    throw new IOException("Connexion SSE interrompue");
                }
            }
        } catch (Exception e) {
            broadcaster.removeClient(async);

            try {
                async.complete();
            } catch (Exception ignored) {
                // Connexion déjà terminée.
            }
        }
    }

    // Historique des notifications
    private void handleHistory(
            HttpServletRequest request,
            HttpServletResponse response)
            throws IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        int limit = 50;

        try {
            String parameter = request.getParameter("limit");

            if (parameter != null) {
                limit = Integer.parseInt(parameter);
            }

            List<Notification> notifications =
                    repository.findLatest(limit);

            PrintWriter out = response.getWriter();
            out.print("[");

            for (int i = 0; i < notifications.size(); i++) {
                Notification n = notifications.get(i);

                if (i > 0) {
                    out.print(",");
                }

                out.print("{");
                out.print("\"id\":\"" + escapeJson(n.getId()) + "\",");
                out.print("\"level\":\"" + escapeJson(n.getLevel()) + "\",");
                out.print("\"source\":\"" + escapeJson(n.getSource()) + "\",");
                out.print("\"message\":\"" + escapeJson(n.getMessage()) + "\",");
                out.print("\"timestamp\":" + n.getTimestamp());
                out.print("}");
            }

            out.print("]");
            out.flush();

        } catch (NumberFormatException e) {
            response.sendError(
                HttpServletResponse.SC_BAD_REQUEST,
                "Le paramètre limit doit être un nombre."
            );
        } catch (SQLException e) {
            response.sendError(
                HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                "Erreur lors de la récupération des notifications."
            );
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
