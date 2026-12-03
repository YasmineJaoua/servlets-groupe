package com.monitor.db;

import com.monitor.metrics.Metrics;
import com.monitor.metrics.MetricsCache;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Au demarrage : cree les tables, puis
 *  - toutes les 2 s : lit la derniere mesure du cache (cree par le module 1),
 *  - toutes les 10 s : l'ecrit en base par lots,
 *  - chaque jour : purge les donnees trop anciennes (RETENTION_DAYS, 30 par defaut).
 * Utilise son propre executeur (un seul thread) : pas de dependance a l'ordre des listeners.
 */
@WebListener
public class HistoryLifecycle implements ServletContextListener {
    private static final Logger LOG = Logger.getLogger(HistoryLifecycle.class.getName());
    private static final int MAX_PENDING = 5000;
    private static final int PURGE_BATCH = 5000;

    private final MetricsRepository repo = new MetricsRepository();
    private final List<Metrics> pending = new ArrayList<>(); // acces : thread "history" uniquement
    private ScheduledExecutorService exec;
    private long lastTs = 0;

    @Override
    public void contextInitialized(ServletContextEvent sce) {
        ServletContext ctx = sce.getServletContext();
        try {
            Db.initSchema();
        } catch (Exception e) {
            LOG.log(Level.SEVERE, "Initialisation de la base impossible", e);
            return;
        }
        exec = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "history");
            t.setDaemon(true);
            return t;
        });
        exec.scheduleAtFixedRate(safe(() -> sample(ctx)), 2, 2, TimeUnit.SECONDS);
        exec.scheduleAtFixedRate(safe(this::flush), 10, 10, TimeUnit.SECONDS);
        exec.scheduleAtFixedRate(safe(this::purge), 1, 1440, TimeUnit.MINUTES);
        LOG.info("Historique actif (insertion par lots + purge quotidienne)");
    }

    private void sample(ServletContext ctx) {
        Object o = ctx.getAttribute("metricsCache");
        if (!(o instanceof MetricsCache cache)) return;
        Metrics m = cache.last();
        if (m == null || m.timestamp() <= lastTs) return;
        lastTs = m.timestamp();
        pending.add(m);
    }

    private void flush() {
        if (pending.isEmpty()) return;
        List<Metrics> batch = new ArrayList<>(pending);
        pending.clear();
        try {
            repo.insertBatch("local", batch);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Insertion echouee, nouvel essai au prochain cycle", e);
            if (batch.size() < MAX_PENDING) pending.addAll(0, batch);
        }
    }

    private void purge() {
        try {
            int days = Integer.parseInt(Db.cfg("RETENTION_DAYS", "30"));
            int n = repo.purge(days, PURGE_BATCH);
            LOG.info("Purge : " + n + " ligne(s) supprimee(s) (retention " + days + " jours)");
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Purge echouee", e);
        }
    }

    /** Une exception ne doit jamais annuler la planification. */
    private static Runnable safe(Runnable r) {
        return () -> {
            try {
                r.run();
            } catch (Throwable t) {
                LOG.log(Level.WARNING, "Tache historique en erreur", t);
            }
        };
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {
        if (exec != null) {
            try {
                exec.submit(this::flush).get(5, TimeUnit.SECONDS);
            } catch (Exception ignored) {
                // arret : on ne bloque pas
            }
            exec.shutdownNow();
        }
        Db.close();
    }
}
