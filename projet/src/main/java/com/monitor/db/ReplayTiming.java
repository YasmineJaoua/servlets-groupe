package com.monitor.db;

/** Calcul du delai entre deux envois du rejeu. */
public final class ReplayTiming {
    /** Plafond : un trou de plusieurs heures dans l'historique ne bloque pas le rejeu. */
    public static final long MAX_DELAY_MS = 5000;

    private ReplayTiming() {}

    public static long delayMs(long prevTs, long nextTs, double speed) {
        long raw = Math.round((nextTs - prevTs) / speed);
        return Math.max(0, Math.min(raw, MAX_DELAY_MS));
    }
}
