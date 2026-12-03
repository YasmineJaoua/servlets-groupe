package com.monitor.db;

import com.monitor.metrics.Metrics;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MetricsRepositoryTest {
    private static MetricsRepository repo;

    @BeforeAll
    static void init() throws Exception {
        System.setProperty("DB_URL",
                "jdbc:h2:mem:histtest;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        System.setProperty("DB_USER", "sa");
        System.setProperty("DB_PASS", "");
        Db.initSchema();
        repo = new MetricsRepository();
    }

    @AfterAll
    static void end() {
        Db.close();
    }

    private static Metrics m(long ts) {
        return new Metrics(ts, 42.5, 100, 200, 300, 400);
    }

    @Test
    void insertThenFindBetweenIsSortedByDate() throws Exception {
        long now = System.currentTimeMillis();
        repo.insertBatch("t1", List.of(m(now - 1000), m(now - 3000), m(now - 2000)));
        List<Metrics> got = repo.findBetween("t1", now - 5000, now);
        assertEquals(3, got.size());
        assertTrue(got.get(0).timestamp() < got.get(1).timestamp());
        assertTrue(got.get(1).timestamp() < got.get(2).timestamp());
        assertEquals(42.5, got.get(0).cpuPercent(), 0.001);
    }

    @Test
    void purgeRemovesOldRowsAndKeepsRecentOnes() throws Exception {
        long now = System.currentTimeMillis();
        long day = 86_400_000L;
        repo.insertBatch("t2", List.of(m(now - 40 * day), m(now - day)));
        int deleted = repo.deleteOlderThan("metrics", now - 30 * day, 5000);
        assertEquals(1, deleted);
        List<Metrics> left = repo.findBetween("t2", now - 60 * day, now);
        assertEquals(1, left.size());
        assertEquals(now - day, left.get(0).timestamp());
    }

    @Test
    void replayDelaysDependOnSpeed() {
        assertEquals(1000, ReplayTiming.delayMs(1000, 6000, 5));
        assertEquals(500, ReplayTiming.delayMs(0, 5000, 10));
        assertEquals(ReplayTiming.MAX_DELAY_MS, ReplayTiming.delayMs(0, 3_600_000, 1));
        assertEquals(0, ReplayTiming.delayMs(5000, 5000, 1));
    }
}
