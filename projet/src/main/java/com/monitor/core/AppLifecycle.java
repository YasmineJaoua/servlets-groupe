package com.monitor.core;

import com.monitor.metrics.MetricsCache;
import com.monitor.metrics.MetricsCollector;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Point de départ de l'application (module 1).
 *
 * Au démarrage de Tomcat, cette classe crée UNE SEULE fois :
 *  - le ScheduledExecutorService partagé par tous les modules ;
 *  - le cache des métriques ;
 *  - la tâche périodique qui collecte les métriques.
 *
 * Les autres modules récupèrent ces objets dans le ServletContext :
 *
 *   ScheduledExecutorService scheduler = (ScheduledExecutorService)
 *       getServletContext().getAttribute(AppLifecycle.SCHEDULER);
 *   MetricsCache cache = (MetricsCache)
 *       getServletContext().getAttribute(AppLifecycle.METRICS_CACHE);
 */
@WebListener
public class AppLifecycle implements ServletContextListener {

    /** Clé du ScheduledExecutorService dans le ServletContext. */
    public static final String SCHEDULER = "scheduler";

    /** Clé du cache de métriques dans le ServletContext. */
    public static final String METRICS_CACHE = "metricsCache";

    /** Période de collecte des métriques, en secondes. */
    public static final int COLLECT_PERIOD_SECONDS = 2;

    /** Nombre de threads du pool partagé. */
    private static final int POOL_SIZE = 4;

    @Override
    public void contextInitialized(ServletContextEvent sce) {
        ServletContext ctx = sce.getServletContext();

        AtomicInteger counter = new AtomicInteger();
        ThreadFactory factory = runnable -> {
            Thread t = new Thread(runnable, "monitor-" + counter.incrementAndGet());
            t.setDaemon(true); // ne bloque jamais l'arrêt de Tomcat
            return t;
        };

        ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(POOL_SIZE, factory);
        MetricsCache cache = new MetricsCache();
        MetricsCollector collector = new MetricsCollector();

        ctx.setAttribute(SCHEDULER, scheduler);
        ctx.setAttribute(METRICS_CACHE, cache);

        // Si la tâche lève une exception non capturée, la planification
        // s'arrête définitivement : on attrape donc tout.
        scheduler.scheduleAtFixedRate(() -> {
            try {
                cache.update(collector.collect());
            } catch (Throwable t) {
                ctx.log("Échec de la collecte des métriques", t);
            }
        }, 0, COLLECT_PERIOD_SECONDS, TimeUnit.SECONDS);

        ctx.log("Monitoring démarré : collecte toutes les " + COLLECT_PERIOD_SECONDS + " s");
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {
        ServletContext ctx = sce.getServletContext();
        ScheduledExecutorService scheduler =
                (ScheduledExecutorService) ctx.getAttribute(SCHEDULER);
        if (scheduler != null) {
            scheduler.shutdownNow();
            try {
                scheduler.awaitTermination(3, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        ctx.removeAttribute(SCHEDULER);
        ctx.removeAttribute(METRICS_CACHE);
        ctx.log("Monitoring arrêté");
    }
}
