package com.monitor.remote;

import com.google.gson.Gson;
import com.monitor.core.Notifier;
import com.monitor.db.MetricsRepository;
import com.monitor.metrics.Metrics;
import jakarta.servlet.ServletContext;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Collecteur multi-serveurs. Il réutilise le scheduler partagé par AppLifecycle
 * et n'en crée/arrête jamais un autre.
 */
public class RemoteCollector {
    private static final int PERIOD_SECONDS = 5;
    private static final long MEMORY_TOTAL_BYTES = 1_000_000_000L;

    private final ServletContext context;
    private final ScheduledExecutorService scheduler;
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2)).build();
    private final Gson gson = new Gson();
    private final MetricsRepository repository = new MetricsRepository();
    private final List<ServerInfo> servers = new CopyOnWriteArrayList<>();
    private final ConcurrentHashMap<String, AtomicBoolean> inFlight = new ConcurrentHashMap<>();
    private volatile ScheduledFuture<?> scheduledTask;

    public RemoteCollector(ServletContext context, ScheduledExecutorService scheduler) {
        this.context = context;
        this.scheduler = scheduler;
    }

    public void loadServers() throws IOException {
        Properties properties = new Properties();
        try (InputStream input = getClass().getClassLoader()
                .getResourceAsStream("servers.properties")) {
            if (input == null) throw new IOException("Fichier servers.properties introuvable");
            properties.load(input);
        }

        for (int i = 1; ; i++) {
            String name = properties.getProperty("server." + i + ".name");
            String url = properties.getProperty("server." + i + ".url");
            if (name == null && url == null) break;
            if (name == null || name.isBlank() || url == null || url.isBlank()) {
                throw new IOException("Configuration incomplète pour server." + i);
            }
            addServer(name.trim(), url.trim());
        }
        if (servers.isEmpty()) throw new IOException("Aucun serveur configuré");
    }

    public void addServer(String name, String url) {
        ServerInfo server = new ServerInfo(name, url);
        servers.add(server);
        inFlight.put(url, new AtomicBoolean(false));
    }

    public synchronized void start() {
        if (scheduledTask == null || scheduledTask.isCancelled()) {
            scheduledTask = scheduler.scheduleWithFixedDelay(
                    this::collectAllSafely, 0, PERIOD_SECONDS, TimeUnit.SECONDS);
        }
    }

    private void collectAllSafely() {
        for (ServerInfo server : servers) {
            try {
                collect(server);
            } catch (RuntimeException e) {
                context.log("Erreur de lancement de collecte pour " + server.getName(), e);
                onFailure(server);
            }
        }
    }

    private void collect(ServerInfo server) {
        AtomicBoolean busy = inFlight.get(server.getUrl());
        if (busy == null || !busy.compareAndSet(false, true)) return;

        final long started = System.nanoTime();
        try {
            String pingUrl = server.getUrl().replaceAll("/+$", "") + "/ping";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(pingUrl))
                    .timeout(Duration.ofSeconds(3))
                    .GET().build();

            client.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .whenComplete((response, error) -> {
                        try {
                            if (error != null || response == null || response.statusCode() != 200) {
                                onFailure(server);
                                return;
                            }
                            RemotePayload payload = gson.fromJson(response.body(), RemotePayload.class);
                            if (payload == null || !validPercent(payload.cpuUsage)
                                    || !validPercent(payload.memoryUsage)) {
                                onFailure(server);
                                return;
                            }

                            long now = System.currentTimeMillis();
                            long memUsed = Math.round(MEMORY_TOTAL_BYTES * payload.memoryUsage / 100.0);
                            Metrics metrics = new Metrics(now, payload.cpuUsage, memUsed,
                                    MEMORY_TOTAL_BYTES, 0L, 0L);
                            double latency = (System.nanoTime() - started) / 1_000_000.0;

                            server.updateMeasurement(metrics, latency);
                            try {
                                repository.insertBatch(server.getName(), List.of(metrics));
                            } catch (Exception dbError) {
                                context.log("Impossible d'enregistrer les métriques de "
                                        + server.getName(), dbError);
                            }
                        } catch (RuntimeException processingError) {
                            context.log("Réponse distante invalide pour " + server.getName(),
                                    processingError);
                            onFailure(server);
                        } finally {
                            busy.set(false);
                        }
                    });
        } catch (Exception e) {
            busy.set(false);
            onFailure(server);
        }
    }

    private static boolean validPercent(double value) {
        return Double.isFinite(value) && value >= 0 && value <= 100;
    }

    private void onFailure(ServerInfo server) {
        boolean transitionedToDown = server.registerFailure();
        if (transitionedToDown) {
            String message = "Serveur distant indisponible : " + server.getName()
                    + " (" + server.getUrl() + ")";
            Object value = context.getAttribute(Notifier.CONTEXT_KEY);
            if (value instanceof Notifier notifier) {
                try {
                    notifier.publish("CRITICAL", "remote", message);
                } catch (RuntimeException e) {
                    context.log("Échec de publication de la notification distante", e);
                }
            }
            context.log(message);
        }
    }

    public List<ServerInfo> getServers() {
        return new ArrayList<>(servers);
    }

    /** Annule uniquement la tâche du module, sans arrêter le scheduler commun. */
    public synchronized void stop() {
        if (scheduledTask != null) scheduledTask.cancel(false);
        scheduledTask = null;
    }

    private static final class RemotePayload {
        double cpuUsage;
        double memoryUsage;
    }
}
