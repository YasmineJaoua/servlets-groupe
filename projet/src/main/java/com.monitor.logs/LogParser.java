package com.monitor.logs;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Transforme une ligne brute en LogLine (niveau + date + message). */
public final class LogParser {

    // Logback : DEBUG INFO WARN ERROR. Tomcat (java.util.logging) : WARNING et SEVERE.
    private static final Pattern LEVEL =
            Pattern.compile("\\b(DEBUG|INFO|WARN|WARNING|ERROR|SEVERE)\\b");

    // catalina.out : 04-Dec-2026 10:15:30.123 INFO [main] ...
    private static final Pattern TOMCAT_DATE =
            Pattern.compile("^(\\d{2}-[A-Za-z]{3}-\\d{4} \\d{2}:\\d{2}:\\d{2}\\.\\d{3})");
    private static final DateTimeFormatter TOMCAT_FMT =
            DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm:ss.SSS", Locale.ENGLISH);

    // Logback : 2026-12-04 10:15:30,123 [main] INFO ...
    private static final Pattern ISO_DATE =
            Pattern.compile("^(\\d{4}-\\d{2}-\\d{2}[ T]\\d{2}:\\d{2}:\\d{2}[.,]\\d{3})");
    private static final DateTimeFormatter ISO_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    private LogParser() {}

    public static LogLine parse(String raw) {
        return parse(raw, System.currentTimeMillis());
    }

    /** nowMillis est injecté pour pouvoir tester sans dépendre de l'horloge. */
    public static LogLine parse(String raw, long nowMillis) {
        String line = raw == null ? "" : raw;
        return new LogLine(extractTimestamp(line, nowMillis), extractLevel(line), line);
    }

    static String extractLevel(String line) {
        Matcher m = LEVEL.matcher(line);
        if (!m.find()) return "INFO";          // par défaut (ex. lignes de stack trace)
        return switch (m.group(1)) {
            case "WARNING" -> "WARN";
            case "SEVERE" -> "ERROR";
            default -> m.group(1);
        };
    }

    static long extractTimestamp(String line, long fallback) {
        try {
            Matcher m = TOMCAT_DATE.matcher(line);
            if (m.find()) return toMillis(LocalDateTime.parse(m.group(1), TOMCAT_FMT));
            m = ISO_DATE.matcher(line);
            if (m.find()) {
                String s = m.group(1).replace('T', ' ').replace(',', '.');
                return toMillis(LocalDateTime.parse(s, ISO_FMT));
            }
        } catch (DateTimeParseException ignored) {
            // date illisible : on retombe sur l'heure de réception
        }
        return fallback;
    }

    private static long toMillis(LocalDateTime t) {
        return t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
}
