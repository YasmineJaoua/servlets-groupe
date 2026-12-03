package com.monitor.db;

import com.monitor.metrics.Metrics;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Outil de test : GET /history/seed?minutes=60 insere des mesures fictives (une toutes les 2 s),
 * deux notifications et deux taches, pour pouvoir tester le rejeu sans attendre.
 * A retirer (ou proteger) avant la livraison finale.
 */
@WebServlet("/history/seed")
public class HistorySeeder extends HttpServlet {
    private final MetricsRepository repo = new MetricsRepository();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        int minutes = 60;
        try {
            minutes = Integer.parseInt(req.getParameter("minutes"));
        } catch (Exception ignored) {
            // valeur par defaut
        }
        minutes = Math.max(1, Math.min(minutes, 1440));

        long now = System.currentTimeMillis();
        long start = now - minutes * 60_000L;
        long memTotal = 16L << 30;
        long diskTotal = 512L << 30;
        Random r = new Random(42);
        List<Metrics> list = new ArrayList<>();
        long i = 0;
        for (long t = start; t <= now; t += 2000, i++) {
            double cpu = Math.max(1, Math.min(99, 40 + 30 * Math.sin(i / 60.0) + r.nextDouble() * 10));
            long memUsed = (long) (memTotal * (0.55 + 0.10 * Math.sin(i / 200.0)));
            list.add(new Metrics(t, cpu, memUsed, memTotal, (long) (diskTotal * 0.6), diskTotal));
        }
        try {
            repo.insertBatch("local", list);
            long third = (now - start) / 3;
            repo.insertNotification("WARN", "AlertChecker", "CPU eleve (demo)", start + third);
            repo.insertNotification("CRITICAL", "AlertChecker", "Memoire saturee (demo)", start + 2 * third);
            repo.insertTask(UUID.randomUUID().toString(), "backup", "SUCCESS", 100,
                    start + third / 2, start + third / 2 + 20_000, null);
            repo.insertTask(UUID.randomUUID().toString(), "analyse", "FAILED", 40,
                    start + 2 * third + 30_000, start + 2 * third + 45_000, "erreur simulee");
        } catch (SQLException e) {
            getServletContext().log("seed : erreur SQL", e);
            resp.setStatus(500);
            resp.setContentType("application/json");
            resp.getWriter().write("{\"error\":\"erreur base de donnees\"}");
            return;
        }
        resp.setContentType("application/json;charset=UTF-8");
        resp.getWriter().write("{\"inserted\":" + list.size() + "}");
    }
}
