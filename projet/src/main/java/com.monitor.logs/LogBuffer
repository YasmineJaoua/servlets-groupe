package com.monitor.logs;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Tampon circulaire thread-safe : garde les N dernières lignes.
 * Écrit par le thread du Tailer, lu par les threads des clients SSE.
 */
public final class LogBuffer {

    private final int capacity;
    private final ArrayDeque<LogLine> lines;

    public LogBuffer(int capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be > 0");
        this.capacity = capacity;
        this.lines = new ArrayDeque<>(capacity);
    }

    public synchronized void add(LogLine line) {
        if (lines.size() == capacity) lines.pollFirst();   // on jette la plus ancienne
        lines.addLast(line);
    }

    /** Copie figée, de la plus ancienne à la plus récente. */
    public synchronized List<LogLine> snapshot() {
        return new ArrayList<>(lines);
    }
}
