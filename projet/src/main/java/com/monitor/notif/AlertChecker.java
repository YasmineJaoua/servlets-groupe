
package com.monitor.notif;

import com.monitor.metrics.Metrics;
import com.monitor.metrics.MetricsCache;

import java.util.HashMap;
import java.util.Map;

public class AlertChecker {

    private static final double CPU_THRESHOLD =
            readThreshold("ALERT_CPU_THRESHOLD", 90.0);

    private static final double RAM_THRESHOLD = 90.0;
    private static final double DISK_THRESHOLD = 90.0;

    private static final int REQUIRED_MEASUREMENTS = 3;

    private static final long ALERT_COOLDOWN =
            5 * 60 * 1000L;

    private final MetricsCache metricsCache;
    private final NotifBroadcaster broadcaster;

    private int consecutiveHighCpu = 0;
    private long lastProcessedTimestamp = -1;

    // Dernière émission de chaque type d'alerte
    private final Map<String, Long> lastAlertTimes = new HashMap<>();

    public AlertChecker(
            MetricsCache metricsCache,
            NotifBroadcaster broadcaster) {

        this.metricsCache = metricsCache;
        this.broadcaster = broadcaster;
    }

    public synchronized void check() {

        Metrics metrics = metricsCache.last();

        if (metrics == null) {
            return;
        }

        // Ne pas traiter deux fois la même mesure
        if (metrics.timestamp() == lastProcessedTimestamp) {
            return;
        }

        lastProcessedTimestamp = metrics.timestamp();

        checkCpu(metrics);
        checkMemory(metrics);
        checkDisk(metrics);
    }

    // Surveillance CPU : 3 mesures consécutives
    private void checkCpu(Metrics metrics) {

        double cpu = metrics.cpuPercent();

        if (cpu > CPU_THRESHOLD) {

            consecutiveHighCpu++;

            if (consecutiveHighCpu >= REQUIRED_MEASUREMENTS) {

                sendAlert(
                    "CPU",
                    String.format(
                        "Utilisation CPU élevée : %.2f%%.",
                        cpu
                    )
                );
            }

        } else {
            consecutiveHighCpu = 0;
        }
    }

    // Surveillance RAM
    private void checkMemory(Metrics metrics) {

        if (metrics.memTotal() <= 0) {
            return;
        }

        double ramPercent =
                (double) metrics.memUsed()
                / metrics.memTotal() * 100.0;

        if (ramPercent > RAM_THRESHOLD) {

            sendAlert(
                "RAM",
                String.format(
                    "Utilisation mémoire élevée : %.2f%%.",
                    ramPercent
                )
            );
        }
    }

    // Surveillance disque
    private void checkDisk(Metrics metrics) {

        if (metrics.diskTotal() <= 0) {
            return;
        }

        double diskPercent =
                (double) metrics.diskUsed()
                / metrics.diskTotal() * 100.0;

        if (diskPercent > DISK_THRESHOLD) {

            sendAlert(
                "DISK",
                String.format(
                    "Utilisation disque élevée : %.2f%%.",
                    diskPercent
                )
            );
        }
    }

    // Envoi avec protection anti-spam
    private void sendAlert(String source, String message) {

        long now = System.currentTimeMillis();

        Long lastAlert = lastAlertTimes.get(source);

        if (lastAlert != null &&
                now - lastAlert < ALERT_COOLDOWN) {
            return;
        }

        broadcaster.publish(
            "CRITICAL",
            source,
            message
        );

        lastAlertTimes.put(source, now);
    }

    // Seuil CPU configurable pour les tests
    private static double readThreshold(
            String property,
            double defaultValue) {

        String value = System.getProperty(property);

        if (value == null || value.isBlank()) {
            value = System.getenv(property);
        }

        if (value != null) {
            try {
                return Double.parseDouble(value);
            } catch (NumberFormatException e) {
                System.err.println(
                    "Seuil invalide pour " + property
                    + ", utilisation de " + defaultValue
                );
            }
        }

        return defaultValue;
    }
}
