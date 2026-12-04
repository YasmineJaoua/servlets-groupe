package com.monitor.remote;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;

/** Simulateur HTTP de serveur distant pour les essais du module 6. */
public class RemoteSimulator {
    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8081;
        AtomicBoolean unavailable = new AtomicBoolean(false);
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

        server.createContext("/ping", exchange -> {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                send(exchange, 405, "{\"error\":\"Method not allowed\"}");
                return;
            }
            if (unavailable.get()) {
                send(exchange, 503, "{\"error\":\"Simulated outage\"}");
                return;
            }
            double cpu = ThreadLocalRandom.current().nextDouble(10, 96);
            double memory = ThreadLocalRandom.current().nextDouble(20, 91);
            String body = String.format(Locale.US,
                    "{\"cpuUsage\":%.2f,\"memoryUsage\":%.2f}", cpu, memory);
            send(exchange, 200, body);
        });

        server.createContext("/crash", exchange -> {
            unavailable.set(true);
            send(exchange, 200, "{\"status\":\"DOWN\"}");
        });
        server.createContext("/recover", exchange -> {
            unavailable.set(false);
            send(exchange, 200, "{\"status\":\"UP\"}");
        });

        server.start();
        System.out.println("Simulateur démarré sur http://localhost:" + port
                + " (GET /ping, /crash, /recover)");
    }

    private static void send(com.sun.net.httpserver.HttpExchange exchange,
                             int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
