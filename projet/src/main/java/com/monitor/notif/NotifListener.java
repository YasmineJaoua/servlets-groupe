
package com.monitor.notif;

import com.monitor.core.AppLifecycle;
import com.monitor.core.Notifier;
import com.monitor.metrics.MetricsCache;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextAttributeEvent;
import jakarta.servlet.ServletContextAttributeListener;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;

import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@WebListener
public class NotifListener implements ServletContextListener,
        ServletContextAttributeListener {

    private NotifBroadcaster broadcaster;
    private boolean checkerStarted = false;

    @Override
    public void contextInitialized(ServletContextEvent event) {
        ServletContext context = event.getServletContext();

        broadcaster = new NotifBroadcaster();

        context.setAttribute(Notifier.CONTEXT_KEY, broadcaster);

        tryStartChecker(context);
    }

    @Override
    public void attributeAdded(ServletContextAttributeEvent event) {
        String name = event.getName();

        if (AppLifecycle.SCHEDULER.equals(name)
                || AppLifecycle.METRICS_CACHE.equals(name)) {
            tryStartChecker(event.getServletContext());
        }
    }

    private synchronized void tryStartChecker(ServletContext context) {

        if (checkerStarted || broadcaster == null) {
            return;
        }

        Object schedulerObject =
                context.getAttribute(AppLifecycle.SCHEDULER);

        Object cacheObject =
                context.getAttribute(AppLifecycle.METRICS_CACHE);

        if (!(schedulerObject instanceof ScheduledExecutorService)
                || !(cacheObject instanceof MetricsCache)) {
            return;
        }

        ScheduledExecutorService scheduler =
                (ScheduledExecutorService) schedulerObject;

        MetricsCache metricsCache = (MetricsCache) cacheObject;

        AlertChecker checker =
                new AlertChecker(metricsCache, broadcaster);

        scheduler.scheduleAtFixedRate(
                checker::check,
                10,
                10,
                TimeUnit.SECONDS
        );

        checkerStarted = true;
        context.log("Notifications : AlertChecker démarré.");
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        // Le scheduler appartient à AppLifecycle.
        // Ne pas l'arrêter ici.
        event.getServletContext().log("Notifications : module arrêté.");
    }
}
