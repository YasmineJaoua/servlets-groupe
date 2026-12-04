package com.monitor.logs;

import java.nio.file.Path;
import java.util.logging.Logger;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;

/**
 * Branche le module 4 sur le cycle de vie de l'application : démarre le suivi au lancement
 * de Tomcat et l'arrête à la fermeture. Listener à part, donc aucun fichier du module 1 à modifier.
 */
@WebListener
public class LogLifecycle implements ServletContextListener {

    private static final Logger LOG = Logger.getLogger(LogLifecycle.class.getName());
    private static final int BUFFER_SIZE = 100;

    private LogService service;

    @Override
    public void contextInitialized(ServletContextEvent sce) {
        ServletContext ctx = sce.getServletContext();

        LogBuffer buffer = new LogBuffer(BUFFER_SIZE);
        service = new LogService(
                Path.of(resolveLogPath()),
                buffer,
                line -> { /* TODO : LogBroadcaster::send (étape suivante) */ },
                line -> LOG.warning("ERROR détectée dans les logs : " + line.message())
                /* TODO : remplacer par NotifBroadcaster.broadcast(Notification.error(...)) du module 3 */
        );

        ctx.setAttribute("logBuffer", buffer);
        ctx.setAttribute("logService", service);
        service.start();
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {
        if (service != null) service.stop();
    }

    // Ordre : -Dlog.file=..., variable d'environnement LOG_FILE, sinon catalina.out.
    private String resolveLogPath() {
        String p = System.getProperty("log.file");
        if (p == null || p.isBlank()) p = System.getenv("LOG_FILE");
        if (p == null || p.isBlank()) {
            p = System.getProperty("catalina.base", ".") + "/logs/catalina.out";
        }
        return p;
    }
}
