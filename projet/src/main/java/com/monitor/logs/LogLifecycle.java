
package com.monitor.logs;

import java.nio.file.Path;
import java.util.function.Consumer;

import com.monitor.core.Notifier;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;

@WebListener
public class LogLifecycle implements ServletContextListener {

    private static final int BUFFER_SIZE = 100;

    private LogService service;

    @Override
    public void contextInitialized(ServletContextEvent sce) {

        ServletContext ctx = sce.getServletContext();
        LogBuffer buffer = new LogBuffer(BUFFER_SIZE);

        Consumer<LogLine> liveSink = line -> {
            // TODO : connecter le futur LogBroadcaster SSE.
        };

        Consumer<LogLine> errorSink = line -> {
            Object notifierObject =
                    ctx.getAttribute(Notifier.CONTEXT_KEY);

            if (notifierObject instanceof Notifier notifier) {
                notifier.publish(
                        "CRITICAL",
                        "logs",
                        line.message()
                );
            } else {
                ctx.log("Notifier indisponible : " + line.message());
            }
        };

        Path customLogFile = resolveCustomLogFile();

        if (customLogFile != null) {

            service = new LogService(
                    customLogFile,
                    buffer,
                    liveSink,
                    errorSink
            );

        } else {

            String catalinaBase =
                    System.getProperty("catalina.base");

            if (catalinaBase == null || catalinaBase.isBlank()) {
                catalinaBase =
                        System.getProperty("catalina.home", ".");
            }

            Path logDirectory =
                    Path.of(catalinaBase, "logs");

            service = LogService.forDailyTomcatLogs(
                    logDirectory,
                    buffer,
                    liveSink,
                    errorSink
            );
        }

        ctx.setAttribute("logBuffer", buffer);
        ctx.setAttribute("logService", service);

        service.start();
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {

        if (service != null) {
            service.stop();
        }
    }

    private Path resolveCustomLogFile() {

        String path = System.getProperty("log.file");

        if (path == null || path.isBlank()) {
            path = System.getenv("LOG_FILE");
        }

        if (path == null || path.isBlank()) {
            return null;
        }

        return Path.of(path);
    }
}
