package com.monitor.remote;

import com.monitor.metrics.Metrics;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

/** État courant d'un serveur distant et sa dernière mesure. */
public class ServerInfo {
    public static final String UP = "UP";
    public static final String DOWN = "DOWN";
    private static final int FAILURE_THRESHOLD = 3;

    private final String name;
    private final String url;
    private final AtomicInteger consecutiveFailures = new AtomicInteger();
    private volatile String status = DOWN;
    private volatile Metrics metrics;
    private volatile double latency = -1;
    private volatile long lastMeasurement;
    private volatile boolean hasBeenUp;

    public ServerInfo(String name, String url) {
        this.name = name;
        this.url = url;
    }

    public String getName() { return name; }
    public String getUrl() { return url; }
    public String getStatus() { return status; }
    public Metrics getMetrics() { return metrics; }
    public double getLatency() { return latency; }
    public long getLastMeasurement() { return lastMeasurement; }
    public double getCpuUsage() { return metrics == null ? 0 : metrics.cpuPercent(); }
    public double getMemoryUsage() {
        return metrics == null || metrics.memTotal() <= 0 ? 0
                : 100.0 * metrics.memUsed() / metrics.memTotal();
    }

    /** Enregistre une mesure et réinitialise le compteur d'échecs. */
    public synchronized void updateMeasurement(Metrics value, double latencyMs) {
        this.metrics = value;
        this.latency = latencyMs;
        this.lastMeasurement = value.timestamp();
        this.consecutiveFailures.set(0);
        this.status = UP;
        this.hasBeenUp = true;
    }

    /**
     * Enregistre un échec. Retourne true uniquement lors de la transition
     * UP -> DOWN après trois échecs consécutifs.
     */
    public synchronized boolean registerFailure() {
        int failures = consecutiveFailures.incrementAndGet();
        if (failures >= FAILURE_THRESHOLD && UP.equals(status)) {
            status = DOWN;
            return hasBeenUp;
        }
        return false;
    }

    public int getConsecutiveFailures() { return consecutiveFailures.get(); }
}
