package com.monitor.metrics;

import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;
import oshi.hardware.GlobalMemory;

import java.io.File;

/**
 * Lit les métriques du système avec la bibliothèque OSHI.
 * Une seule instance est utilisée, par la tâche planifiée de AppLifecycle.
 */
public class MetricsCollector {

    private final CentralProcessor cpu;
    private final GlobalMemory memory;
    private final File diskRoot = new File("/");
    private long[] previousTicks;

    public MetricsCollector() {
        SystemInfo si = new SystemInfo();
        this.cpu = si.getHardware().getProcessor();
        this.memory = si.getHardware().getMemory();
        this.previousTicks = cpu.getSystemCpuLoadTicks();
    }

    public synchronized Metrics collect() {
        // Charge CPU calculée entre deux lectures successives.
        double load = cpu.getSystemCpuLoadBetweenTicks(previousTicks) * 100.0;
        previousTicks = cpu.getSystemCpuLoadTicks();
        if (Double.isNaN(load) || load < 0) {
            load = 0;
        }
        load = Math.min(100.0, Math.round(load * 10.0) / 10.0);

        long memTotal = memory.getTotal();
        long memUsed = memTotal - memory.getAvailable();

        long diskTotal = diskRoot.getTotalSpace();
        long diskUsed = diskTotal - diskRoot.getFreeSpace();

        return new Metrics(System.currentTimeMillis(), load,
                memUsed, memTotal, diskUsed, diskTotal);
    }
}
