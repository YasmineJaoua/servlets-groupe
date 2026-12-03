package com.monitor.metrics;

import com.google.gson.Gson;
import com.monitor.core.AppLifecycle;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.ServletContext;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Flux SSE (Server-Sent Events) des métriques : GET /metrics
 *
 * À la connexion, le client reçoit d'abord un événement "history" (les
 * dernières mesures), puis un événement par nouvelle mesure.
 *
 * La servlet est asynchrone : elle ne bloque pas de thread Tomcat pendant
 * que le client reste connecté.
 */
@WebServlet(urlPatterns = "/metrics", asyncSupported = true)
public class MetricsServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    /** On regarde le cache chaque seconde et on n'envoie que les nouveautés. */
    private static final int CHECK_PERIOD_SECONDS = 1;

    private final Gson gson = new Gson();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        ServletContext ctx = getServletContext();
        MetricsCache cache = (MetricsCache) ctx.getAttribute(AppLifecycle.METRICS_CACHE);
        ScheduledExecutorService scheduler =
                (ScheduledExecutorService) ctx.getAttribute(AppLifecycle.SCHEDULER);

        if (cache == null || scheduler == null) {
            resp.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                    "Le service de métriques n'est pas démarré");
            return;
        }

        resp.setContentType("text/event-stream");
        resp.setCharacterEncoding("UTF-8");
        resp.setHeader("Cache-Control", "no-cache");
        resp.setHeader("X-Accel-Buffering", "no");

        PrintWriter out = resp.getWriter();
        out.write("retry: 3000\n\n"); // reconnexion automatique après 3 s
        out.flush();

        // Historique récent, pour remplir le graphique dès l'arrivée.
        AtomicLong lastSent = new AtomicLong(0);
        var history = cache.history();
        if (!history.isEmpty()) {
            send(out, "history", gson.toJson(history));
            lastSent.set(history.get(history.size() - 1).timestamp());
        }

        AsyncContext async = req.startAsync();
        async.setTimeout(0); // connexion sans limite de durée

        // On prépare l'écouteur AVANT de planifier l'envoi, pour ne rater
        // aucune fin de connexion.
        AtomicReference<ScheduledFuture<?>> job = new AtomicReference<>();
        async.addListener(new AsyncListener() {
            @Override public void onComplete(AsyncEvent e) { cancel(job); }
            @Override public void onTimeout(AsyncEvent e)  { cancel(job); }
            @Override public void onError(AsyncEvent e)    { cancel(job); }
            @Override public void onStartAsync(AsyncEvent e) { }
        });

        job.set(scheduler.scheduleAtFixedRate(() -> {
            try {
                Metrics m = cache.last();
                if (m == null || m.timestamp() == lastSent.get()) {
                    return; // rien de nouveau
                }
                send(out, null, gson.toJson(m));
                lastSent.set(m.timestamp());
                if (out.checkError()) {      // le client s'est déconnecté
                    close(async);
                }
            } catch (Exception e) {
                close(async);
            }
        }, 0, CHECK_PERIOD_SECONDS, TimeUnit.SECONDS));
    }

    /** Écrit un événement SSE ; "event" peut être null (événement par défaut). */
    private static void send(PrintWriter out, String event, String json) {
        if (event != null) {
            out.write("event: " + event + "\n");
        }
        out.write("data: " + json + "\n\n");
        out.flush();
    }

    private static void cancel(AtomicReference<ScheduledFuture<?>> job) {
        ScheduledFuture<?> f = job.get();
        if (f != null) {
            f.cancel(false);
        }
    }

    private static void close(AsyncContext async) {
        try {
            async.complete();
        } catch (IllegalStateException ignored) {
            // déjà terminé
        }
    }
}
