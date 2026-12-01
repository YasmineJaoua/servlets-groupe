package com.monitor.metrics;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Cache des métriques, stocké dans le ServletContext.
 *
 * Il garde la dernière mesure et les 60 dernières (environ 2 minutes).
 * Un seul thread écrit (la tâche de collecte) ; beaucoup de threads lisent
 * (les servlets). Les servlets lisent ce cache : elles ne recalculent jamais
 * les métriques elles-mêmes.
 */
public class MetricsCache {

    private static final int MAX_HISTORY = 60;

    private final AtomicReference<Metrics> last = new AtomicReference<>();
    private final ConcurrentLinkedDeque<Metrics> history = new ConcurrentLinkedDeque<>();

    /** Appelé uniquement par la tâche de collecte. */
    public void update(Metrics metrics) {
        last.set(metrics);
        history.addLast(metrics);
        while (history.size() > MAX_HISTORY) {
            history.pollFirst();
        }
    }

    /** Dernière mesure, ou null si aucune collecte n'a encore eu lieu. */
    public Metrics last() {
        return last.get();
    }

    /** Copie des dernières mesures, de la plus ancienne à la plus récente. */
    public List<Metrics> history() {
        return new ArrayList<>(history);
    }
}
