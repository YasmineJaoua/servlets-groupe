package com.monitor.remote;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.monitor.core.AppLifecycle;
import com.monitor.metrics.Metrics;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.concurrent.ScheduledExecutorService;

@WebServlet("/remote/servers")
public class RemoteCollectorServlet extends HttpServlet {
    private static final long serialVersionUID = 1L;
    private final Gson gson = new Gson();
    private RemoteCollector collector;

    @Override
    public void init() throws ServletException {
        Object shared = getServletContext().getAttribute(AppLifecycle.SCHEDULER);
        if (!(shared instanceof ScheduledExecutorService scheduler)) {
            throw new ServletException("Scheduler partagé AppLifecycle indisponible");
        }

        collector = new RemoteCollector(getServletContext(), scheduler);
        try {
            collector.loadServers();
            collector.start();
        } catch (IOException e) {
            throw new ServletException("Impossible d'initialiser les serveurs distants", e);
        }
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json");

        JsonArray result = new JsonArray();
        for (ServerInfo server : collector.getServers()) {
            JsonObject item = new JsonObject();
            item.addProperty("name", server.getName());
            item.addProperty("url", server.getUrl());
            item.addProperty("status", server.getStatus());
            item.addProperty("cpuUsage", server.getCpuUsage());
            item.addProperty("memoryUsage", server.getMemoryUsage());
            item.addProperty("latency", server.getLatency());
            if (server.getLastMeasurement() == 0) {
                item.addProperty("lastMeasurement", "");
            } else {
                item.addProperty("lastMeasurement", server.getLastMeasurement());
            }
    
            Metrics m = server.getMetrics();
            if (m != null) {
                item.addProperty("timestamp", m.timestamp());
                item.addProperty("cpuPercent", m.cpuPercent());
                item.addProperty("memUsed", m.memUsed());
                item.addProperty("memTotal", m.memTotal());
                item.addProperty("diskUsed", m.diskUsed());
                item.addProperty("diskTotal", m.diskTotal());
            }
            result.add(item);
        }
        response.getWriter().write(gson.toJson(result));
    }

    @Override
    public void destroy() {
        if (collector != null) collector.stop();
    }
}
