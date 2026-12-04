package com.monitor.logs;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

import org.apache.commons.io.input.Tailer;

/** Démarre et arrête proprement le suivi du fichier de log. */
public final class LogService {

    private static final Logger LOG = Logger.getLogger(LogService.class.getName());
    private static final long POLL_DELAY_MS = 200;   // le fichier est testé 5 fois par seconde

    private final Path file;
    private final LogBuffer buffer;
    private final LogListener listener;
    private Tailer tailer;

    public LogService(Path file, LogBuffer buffer,
                      Consumer<LogLine> liveSink, Consumer<LogLine> errorSink) {
        this.file = file;
        this.buffer = buffer;
        this.listener = new LogListener(buffer, liveSink, errorSink);
    }

    public LogBuffer buffer() {
        return buffer;
    }

    public synchronized void start() {
        if (tailer != null) return;               // déjà démarré
        prefillBuffer();
        // true = on ne suit que les NOUVELLES lignes (l'ancien contenu est déjà dans le tampon).
        // Tailer.create lance un thread démon : il ne bloque pas l'arrêt de Tomcat.
        tailer = Tailer.create(file.toFile(), listener, POLL_DELAY_MS, true);
        LOG.info("Suivi du fichier de log démarré : " + file);
    }

    @SuppressWarnings("deprecation")
    public synchronized void stop() {
        if (tailer == null) return;
        tailer.stop();
        tailer = null;
        LOG.info("Suivi du fichier de log arrêté.");
    }

    // Remplit le tampon avec les dernières lignes déjà présentes (le tampon garde les N dernières).
    private void prefillBuffer() {
        if (!Files.isRegularFile(file)) return;
        try (Stream<String> lines = Files.lines(file, StandardCharsets.UTF_8)) {
            lines.forEach(l -> buffer.add(LogParser.parse(l)));
        } catch (IOException | UncheckedIOException e) {
            LOG.log(Level.WARNING, "Impossible de pré-remplir le tampon", e);
        }
    }
}
