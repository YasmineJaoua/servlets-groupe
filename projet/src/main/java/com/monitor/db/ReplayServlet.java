package com.monitor.db;

import com.google.gson.Gson;
import com.monitor.metrics.Metrics;
import jakarta.servlet.AsyncContext;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.io.PrintWriter;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * GET /replay?from=...&to=...&speed=5[&server=local]
 * from/to : millisecondes epoch ou date ISO-8601. Flux SSE : metric / task / notif, puis "event: end".
 * Pause = le navigateur ferme le flux ; reprise = nouvelle requete avec from = dernier ts + 1.
 */
@WebServlet(urlPatterns = "/replay", asyncSupported = true)
public class ReplayServlet extends HttpServlet {
    private static final long MAX_RANGE_MS = 7L * 24 * 3600 * 1000;
    private static final Gson GSON = new Gson();

    private final MetricsRepository repo = new MetricsRepository();
    private ScheduledExecutorService fallback;

    private record Ev(long ts, String type, Object data) {}

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        long from, to;
        double speed;
        try {
            from = parseTime(req.getParameter("from"));
            to = parseTime(req.getParameter("to"));
            String sp = req.getParameter("speed");
            speed = (sp == null || sp.isBlank()) ? 1 : Double.parseDouble(sp);
        } catch (RuntimeException e) {
            error(resp, 400, "parametre invalide (from, to, speed)");
            return;
        }
        if (from >= to || to - from > MAX_RANGE_MS || speed < 0.5 || speed > 100) {
            error(resp, 400, "periode invalide (max 7 jours) ou vitesse hors 0.5 a 100");
            return;
        }
        String server = req.getParameter("server");
        if (server == null || server.isBlank()) server = "local";
        if (server.length() > 64) {
            error(resp, 400, "server trop long");
            return;
        }

        List<Ev> events = new ArrayList<>();
        try {
            for (Metrics m : repo.findBetween(server, from, to)) events.add(new Ev(m.timestamp(), "metric", m));
            for (TimelineEvent t : repo.findTimeline(from, to)) events.add(new Ev(t.ts(), t.type(), t));
        } catch (SQLException e) {
            getServletContext().log("replay : erreur SQL", e);
            error(resp, 500, "erreur base de donnees");
            return;
        }
        events.sort(Comparator.comparingLong(Ev::ts));

        resp.setContentType("text/event-stream");
        resp.setCharacterEncoding("UTF-8");
        resp.setHeader("Cache-Control", "no-cache");

        AsyncContext async = req.startAsync();
        async.setTimeout(0);
        new Session(async, events, speed, scheduler()).start();
    }

    private synchronized ScheduledExecutorService scheduler() {
        Object shared = getServletContext().getAttribute("scheduler");
        if (shared instanceof ScheduledExecutorService s) return s;
        if (fallback == null) {
            fallback = Executors.newScheduledThreadPool(2, r -> {
                Thread t = new Thread(r, "replay");
                t.setDaemon(true);
                return t;
            });
        }
        return fallback;
    }

    @Override
    public synchronized void destroy() {
        if (fallback != null) fallback.shutdownNow();
    }

    private static long parseTime(String s) {
        if (s == null) throw new IllegalArgumentException("manquant");
        s = s.trim();
        return s.matches("\\d+") ? Long.parseLong(s) : Instant.parse(s).toEpochMilli();
    }

    private static void error(HttpServletResponse resp, int code, String msg) throws IOException {
        resp.setStatus(code);
        resp.setContentType("application/json");
        resp.setCharacterEncoding("UTF-8");
        resp.getWriter().write(GSON.toJson(Map.of("error", msg)));
    }

    /** Un rejeu en cours : chaque envoi programme le suivant (aucun thread bloque). */
    private static final class Session implements AsyncListener {
        private final AsyncContext async;
        private final List<Ev> events;
        private final double speed;
        private final ScheduledExecutorService sch;
        private final AtomicBoolean done = new AtomicBoolean();
        private volatile ScheduledFuture<?> next;
        private int i = 0;

        Session(AsyncContext async, List<Ev> events, double speed, ScheduledExecutorService sch) {
            this.async = async;
            this.events = events;
            this.speed = speed;
            this.sch = sch;
        }

        void start() {
            async.addListener(this);
            next = sch.schedule(this::step, 0, TimeUnit.MILLISECONDS);
        }

        private void step() {
            if (done.get()) return;
            try {
                if (i >= events.size()) {
                    write("event: end\ndata: {}\n\n");
                    finish();
                    return;
                }
                Ev e = events.get(i);
                write("data: " + GSON.toJson(Map.of("type", e.type(), "ts", e.ts(), "data", e.data())) + "\n\n");
                i++;
                long delay = i < events.size() ? ReplayTiming.delayMs(e.ts(), events.get(i).ts(), speed) : 0;
                next = sch.schedule(this::step, delay, TimeUnit.MILLISECONDS);
            } catch (Exception ex) {
                finish();
            }
        }

        private void write(String s) throws IOException {
            PrintWriter w = async.getResponse().getWriter();
            w.write(s);
            w.flush();
            if (w.checkError()) throw new IOException("client deconnecte");
        }

        private void finish() {
            if (done.compareAndSet(false, true)) {
                ScheduledFuture<?> f = next;
                if (f != null) f.cancel(false);
                try {
                    async.complete();
                } catch (Exception ignored) {
                    // deja termine
                }
            }
        }

        private void stop() {
            done.set(true);
            ScheduledFuture<?> f = next;
            if (f != null) f.cancel(false);
        }

        @Override public void onComplete(AsyncEvent e) { stop(); }
        @Override public void onTimeout(AsyncEvent e) { finish(); }
        @Override public void onError(AsyncEvent e) { finish(); }
        @Override public void onStartAsync(AsyncEvent e) { }
    }
}
