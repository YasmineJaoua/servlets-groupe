package com.monitor.remote;

import com.monitor.metrics.Metrics;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ServerInfoTest {
    @Test
    void serverBecomesDownOnlyAfterThreeConsecutiveFailures() {
        ServerInfo server = new ServerInfo("test", "http://localhost:8081");
        assertFalse(server.registerFailure());
        assertFalse(server.registerFailure());
        assertEquals(ServerInfo.DOWN, server.getStatus());
        assertFalse(server.registerFailure());
        assertEquals(ServerInfo.DOWN, server.getStatus());
    }

    @Test
    void successfulMeasurementSetsUpAndResetsFailures() {
        ServerInfo server = new ServerInfo("test", "http://localhost:8081");
        server.registerFailure();
        server.updateMeasurement(new Metrics(1000L, 45.0, 500L, 1000L, 0L, 0L), 12.5);
        assertEquals(ServerInfo.UP, server.getStatus());
        assertEquals(0, server.getConsecutiveFailures());
        assertEquals(45.0, server.getCpuUsage());
        assertEquals(50.0, server.getMemoryUsage());
        assertEquals(12.5, server.getLatency());
    }

    @Test
    void onlyUpToDownTransitionTriggersNotificationSignal() {
        ServerInfo server = new ServerInfo("test", "http://localhost:8081");
        server.updateMeasurement(new Metrics(1000L, 20.0, 200L, 1000L, 0L, 0L), 8.0);
        assertFalse(server.registerFailure());
        assertFalse(server.registerFailure());
        assertTrue(server.registerFailure());
        assertFalse(server.registerFailure());
    }

    @Test
    void recoveryAfterDownReturnsToUp() {
        ServerInfo server = new ServerInfo("test", "http://localhost:8081");
        server.updateMeasurement(new Metrics(1000L, 20.0, 200L, 1000L, 0L, 0L), 8.0);
        server.registerFailure();
        server.registerFailure();
        server.registerFailure();
        server.updateMeasurement(new Metrics(2000L, 30.0, 300L, 1000L, 0L, 0L), 9.0);
        assertEquals(ServerInfo.UP, server.getStatus());
        assertEquals(0, server.getConsecutiveFailures());
    }
}
