package com.monitor.logs;

import java.util.Locale;

/**
 * Une ligne de log. Les champs sont en camelCase : Gson les sérialise tels quels
 * ({"timestamp":..., "level":"ERROR", "message":"..."}).
 */
public record LogLine(long timestamp, String level, String message) {

    /**
     * Filtre côté serveur.
     * @param levelFilter niveau exact (DEBUG, INFO, WARN, ERROR) ; null ou vide = tous
     * @param query       texte recherché (insensible à la casse) ; null ou vide = tout
     */
    public boolean matches(String levelFilter, String query) {
        boolean levelOk = levelFilter == null || levelFilter.isBlank()
                || level.equalsIgnoreCase(levelFilter.trim());
        boolean textOk = query == null || query.isBlank()
                || message.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT));
        return levelOk && textOk;
    }
}
