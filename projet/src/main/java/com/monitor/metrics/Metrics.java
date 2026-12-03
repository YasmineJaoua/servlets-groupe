package com.monitor.metrics;

/**
 * Une mesure du système à un instant donné.
 *
 * @param timestamp  date de la mesure, en millisecondes depuis 1970
 * @param cpuPercent charge du processeur, de 0 à 100
 * @param memUsed    mémoire utilisée, en octets
 * @param memTotal   mémoire totale, en octets
 * @param diskUsed   espace disque utilisé, en octets
 * @param diskTotal  espace disque total, en octets
 */
public record Metrics(long timestamp,
                      double cpuPercent,
                      long memUsed,
                      long memTotal,
                      long diskUsed,
                      long diskTotal) {
}
