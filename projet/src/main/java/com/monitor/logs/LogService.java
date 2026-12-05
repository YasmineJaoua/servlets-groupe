
package com.monitor.logs;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

import org.apache.commons.io.input.Tailer;

/**
 * Démarre et arrête le suivi des fichiers de logs.
 * Prend en charge les fichiers personnalisés et les logs journaliers Tomcat.
 */
public final class LogService {

    private static final Logger LOG =
            Logger.getLogger(LogService.class.getName());

    private static final long POLL_DELAY_MS = 200;

    private static final DateTimeFormatter DAILY_LOG_DATE =
            DateTimeFormatter.ISO_LOCAL_DATE;

    private final Path file;
    private final Path logDirectory;
    private final boolean dailyTomcat;

    private final LogBuffer buffer;
    private final LogListener listener;

    private Path activeFile;
    private Tailer tailer;
    private ScheduledExecutorService rotationWatcher;

    /**
     * Constructeur pour surveiller un fichier précis.
     */
    public LogService(Path file, LogBuffer buffer,
                      Consumer<LogLine> liveSink,
                      Consumer<LogLine> errorSink) {

        this(file, null, false, buffer, liveSink, errorSink);
    }

    private LogService(Path file, Path logDirectory,
                       boolean dailyTomcat,
                       LogBuffer buffer,
                       Consumer<LogLine> liveSink,
                       Consumer<LogLine> errorSink) {

        this.dailyTomcat = dailyTomcat;
        this.file = dailyTomcat ? null : Objects.requireNonNull(file);
        this.logDirectory = dailyTomcat
                ? Objects.requireNonNull(logDirectory)
                : null;

        this.buffer = Objects.requireNonNull(buffer);
        this.listener = new LogListener(
                buffer,
                liveSink,
                errorSink
        );
    }

    /**
     * Crée un service pour les fichiers journaliers Tomcat.
     */
    public static LogService forDailyTomcatLogs(
            Path logDirectory,
            LogBuffer buffer,
            Consumer<LogLine> liveSink,
            Consumer<LogLine> errorSink) {

        return new LogService(
                null,
                logDirectory,
                true,
                buffer,
                liveSink,
                errorSink
        );
    }

    public LogBuffer buffer() {
        return buffer;
    }

    /**
     * Démarre le suivi du fichier.
     */
    public synchronized void start() {

        if (tailer != null || rotationWatcher != null) {
            return;
        }

        activeFile = dailyTomcat
                ? resolveDailyLogFile()
                : file;

        prefillBuffer(activeFile);
        startTailer(activeFile);

        if (dailyTomcat) {
            rotationWatcher =
                    Executors.newSingleThreadScheduledExecutor(r -> {
                        Thread thread = new Thread(
                                r,
                                "tomcat-log-rotation-watcher"
                        );
                        thread.setDaemon(true);
                        return thread;
                    });

            rotationWatcher.scheduleWithFixedDelay(
                    this::checkDailyRotation,
                    1,
                    1,
                    TimeUnit.SECONDS
            );
        }
    }

    /**
     * Arrête le suivi et le contrôle de rotation.
     */
    public synchronized void stop() {

        if (rotationWatcher != null) {
            rotationWatcher.shutdownNow();
            rotationWatcher = null;
        }

        if (tailer != null) {
            tailer.close();
            tailer = null;
        }

        activeFile = null;

        LOG.info("Suivi des fichiers de log arrêté.");
    }

    /**
     * Construit le chemin du fichier Tomcat correspondant à la date courante.
     */
    private Path resolveDailyLogFile() {

        String date = LocalDate.now().format(DAILY_LOG_DATE);

        return logDirectory.resolve(
                "catalina." + date + ".log"
        );
    }

    /**
     * Vérifie si Tomcat est passé au fichier journalier suivant.
     */
    private synchronized void checkDailyRotation() {

        try {
            Path newFile = resolveDailyLogFile();

            if (newFile.equals(activeFile) && tailer != null) {
                return;
            }

            // Attendre que Tomcat crée le nouveau fichier.
            if (!Files.isRegularFile(newFile)) {
                return;
            }

            LOG.info(
                    "Changement de fichier journalier détecté : "
                            + newFile
            );

            if (!newFile.equals(activeFile)) {

                if (tailer != null) {
                    tailer.close();
                    tailer = null;
                }

                activeFile = newFile;
                prefillBuffer(activeFile);
            }

            if (tailer == null) {
                startTailer(activeFile);
            }

        } catch (RuntimeException e) {
            LOG.log(
                    Level.WARNING,
                    "Erreur pendant la vérification de rotation des logs",
                    e
            );
        }
    }

    /**
     * Démarre le Tailer à la fin du fichier.
     */
    private void startTailer(Path targetFile) {

        tailer = Tailer.builder()
                .setFile(targetFile.toFile())
                .setTailerListener(listener)
                .setDelayDuration(Duration.ofMillis(POLL_DELAY_MS))
                .setTailFromEnd(true)
                .setStartThread(true)
                .get();

        LOG.info(
                "Suivi du fichier de log démarré : " + targetFile
        );
    }

    /**
     * Charge les lignes existantes dans le tampon.
     */
    private void prefillBuffer(Path targetFile) {

        if (!Files.isRegularFile(targetFile)) {
            return;
        }

        try (Stream<String> lines =
                     Files.lines(targetFile, StandardCharsets.UTF_8)) {

            lines.forEach(line ->
                    buffer.add(LogParser.parse(line))
            );

        } catch (IOException | UncheckedIOException e) {

            LOG.log(
                    Level.WARNING,
                    "Impossible de pré-remplir le tampon",
                    e
            );
        }
    }
}
