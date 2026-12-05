package com.monitor.logs;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class LogParserTest {

    @Test
    void shouldRecognizeFrenchTomcatLevels() {
        assertEquals("INFO", LogParser.extractLevel("INFOS [main] Starting"));
        assertEquals("WARN", LogParser.extractLevel("AVERTISSEMENT [main] Warning"));
        assertEquals("ERROR", LogParser.extractLevel("GRAVE [main] Failure"));
    }

    @Test
    void shouldRecognizeEnglishLevels() {
        assertEquals("INFO", LogParser.extractLevel("INFO [main] Starting"));
        assertEquals("WARN", LogParser.extractLevel("WARNING [main] Warning"));
        assertEquals("WARN", LogParser.extractLevel("WARN [main] Warning"));
        assertEquals("ERROR", LogParser.extractLevel("SEVERE [main] Failure"));
        assertEquals("ERROR", LogParser.extractLevel("ERROR [main] Failure"));
    }
}
