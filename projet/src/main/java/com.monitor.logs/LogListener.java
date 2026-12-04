package com.monitor.logs;

import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.apache.commons.io.input.TailerListenerAdapter;

/**
 * Appelé par le Tailer (dans SON thread) à chaque nouvelle ligne du fichier.
 * Il ne connaît ni les servlets ni le module 3 : on lui donne deux "sorties" (Consumer)
 * que l'on branchera plus tard sur le LogBroadcaster et sur le NotifBroadcaster.
 */
public class LogListener extends TailerListenerAdapter {

    private static final Logger LOG = Logger.getLogger(LogListener.class.getName());

    private final LogBuffer buffer;
    private final Consumer<LogLine> liveSink;   // vers les clients SSE (LogBroadcaster)
    private final Consumer<LogLine> errorSink;  // vers le module 3 (notifications)
    private boolean notFoundLogged = false;

    public LogListener(LogBuffer buffer, Consumer<LogLine> liveSink, Consumer<LogLine> errorSink) {
        this.buffer = buffer;
        this.liveSink = liveSink;
        this.errorSink = errorSink;
    }

    @Override
    public void handle(String line) {
        LogLine logLine = LogParser.parse(line);
        buffer.add(logLine);
        safely(liveSink, logLine);
        if ("ERROR".equals(logLine.level())) {
            safely(errorSink, logLine);
        }
    }

    // Une sortie qui plante ne doit jamais tuer le thread du Tailer.
    private void safely(Consumer<LogLine> sink, LogLine line) {
        try {
            sink.accept(line);
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Erreur dans une sortie du LogListener", e);
        }
    }

    @Override
    public void fileNotFound() {
        // Appelée à chaque cycle tant que le fichier manque : on ne log qu'une fois.
        if (!notFoundLogged) {
            LOG.warning("Fichier de log introuvable, nouvelle tentative en cours...");
            notFoundLogged = true;
        }
    }

    @Override
    public void fileRotated() {
        LOG.info("Rotation du fichier de log détectée, le suivi continue.");
        notFoundLogged = false;
    }

    @Override
    public void handle(Exception ex) {
        LOG.log(Level.WARNING, "Erreur du Tailer", ex);
    }
}
