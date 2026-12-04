package com.monitor.task;

import com.google.gson.Gson;
import com.monitor.core.AppLifecycle;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.ServletContext;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.io.PrintWriter;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * ============================================================
 *  SERVLET : TaskServlet (gestionnaire des tâches)
 * ============================================================
 *
 * Cette servlet est le "point d'entrée HTTP" du module 2.
 * Elle expose 4 endpoints (URLs) :
 *
 *   URL               Méthode  Description
 *   /task/start       POST     Crée et lance une tâche
 *   /task/stream      GET      Flux SSE : progression en temps réel
 *   /task/list        GET      JSON : liste de toutes les tâches
 *   /task/cancel      DELETE   Annule une tâche en cours
 *
 * QU'EST-CE QUE SSE (Server-Sent Events) ?
 * ─────────────────────────────────────────
 * SSE est un protocole HTTP qui permet au SERVEUR d'envoyer des données
 * au NAVIGATEUR à tout moment, sans que le navigateur redemande.
 *
 * Format d'un message SSE :
 *   data: {"id":"abc","status":"RUNNING","progress":40}\n\n
 *         ↑ le texte "data: " est obligatoire
 *                                                      ↑ deux sauts de ligne = fin du message
 *
 * Du côté navigateur (JavaScript) :
 *   const source = new EventSource('/task/stream?id=abc');
 *   source.onmessage = (e) => { const data = JSON.parse(e.data); ... }
 *
 * POURQUOI asyncSupported = true ?
 * ─────────────────────────────────
 * Par défaut, une servlet Tomcat bloque un thread pendant toute la durée
 * de la requête. Pour le SSE, la requête dure plusieurs secondes.
 * Sans async, tous les threads seraient occupés → Tomcat planterait.
 * Avec asyncSupported = true, Tomcat libère le thread immédiatement,
 * et la réponse reste ouverte grâce au mécanisme asynchrone.
 *
 * STOCKAGE EN MÉMOIRE :
 * ─────────────────────
 * On utilise ConcurrentHashMap (et non HashMap) car plusieurs requêtes
 * peuvent lire/écrire simultanément depuis des threads différents.
 * ConcurrentHashMap est thread-safe.
 */
@WebServlet(
    urlPatterns  = {"/task/start", "/task/stream", "/task/list", "/task/cancel"},
    asyncSupported = true  // obligatoire pour le SSE
)
public class TaskServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    /** Nombre maximum de tâches autorisées en même temps. Au-delà → erreur 429. */
    private static final int MAX_RUNNING = 3;

    /**
     * Stockage de toutes les tâches en mémoire.
     * Clé = id de la tâche (UUID), Valeur = objet Task.
     * ConcurrentHashMap = Map thread-safe.
     */
    private final Map<String, Task> tasks = new ConcurrentHashMap<>();

    /**
     * Stockage des runners actifs.
     * Clé = id de la tâche, Valeur = TaskRunner (pour pouvoir annuler).
     */
    private final Map<String, TaskRunner> runners = new ConcurrentHashMap<>();

    /** Gson : convertit un objet Java en JSON automatiquement. */
    private final Gson gson = new Gson();

    /** Pour sauvegarder les tâches en base de données. */
    private final TaskRepository repo = new TaskRepository();

    // ============================================================
    //  POST /task/start : créer et lancer une tâche
    // ============================================================

    /**
     * Appelé quand le navigateur envoie :
     *   POST /monitoring/task/start
     *   Corps : name=backup&fail=false
     *
     * Étapes :
     *   1. Lire et valider le paramètre "name"
     *   2. Vérifier qu'il reste de la place (max 3 tâches)
     *   3. Créer la tâche et son runner
     *   4. Répondre 202 Accepted avec l'id de la tâche
     */
    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws IOException {

        // Vérifier qu'on est bien sur /task/start
        if (!req.getServletPath().equals("/task/start")) {
            sendError(resp, 404, "Endpoint introuvable");
            return;
        }

        // --- Lire le paramètre "name" ---
        String name = req.getParameter("name");
        if (name == null || name.isBlank()) {
            // 400 Bad Request = requête invalide (paramètre manquant)
            sendError(resp, 400, "Paramètre 'name' obligatoire");
            return;
        }
        name = name.trim(); // supprimer les espaces en début/fin

        // --- Paramètre optionnel : fail=true pour simuler une erreur ---
        boolean fail = "true".equalsIgnoreCase(req.getParameter("fail"));

        // --- Vérifier la limite de tâches simultanées ---
        // On compte combien de tâches ont le statut RUNNING
        long running = tasks.values().stream()
                            .filter(t -> Task.RUNNING.equals(t.status))
                            .count();
        if (running >= MAX_RUNNING) {
            // 429 Too Many Requests = trop de tâches en cours
            sendError(resp, 429, "Maximum " + MAX_RUNNING + " tâches simultanées");
            return;
        }

        // --- Récupérer le scheduler partagé (créé par AppLifecycle au démarrage) ---
        ScheduledExecutorService scheduler = getScheduler();
        if (scheduler == null) {
            sendError(resp, 503, "Scheduler non disponible");
            return;
        }

        // --- Créer la tâche ---
        // UUID.randomUUID() génère un identifiant unique garanti (ex: "3f8a1c2d-...")
        String id   = UUID.randomUUID().toString();
        Task   task = new Task(id, name);
        tasks.put(id, task); // stocker en mémoire

        // --- Persister en base de données ---
        try {
            repo.insert(task); // INSERT INTO tasks (...)
        } catch (SQLException e) {
            // On ne plante pas si la DB est indisponible : la tâche reste en mémoire
            getServletContext().log("TaskServlet : erreur d'insertion en DB", e);
        }

        // --- Créer et démarrer le runner ---
        TaskRunner runner = new TaskRunner(task, fail, scheduler, getServletContext(), repo);
        runners.put(id, runner);
        runner.start(); // task.status → RUNNING, et les ticks commencent

        // --- Répondre 202 Accepted ---
        // 202 = "j'ai bien reçu ta demande, le traitement est en cours"
        // (différent de 200 OK qui signifie "c'est fini")
        resp.setStatus(202);
        resp.setContentType("application/json");
        resp.setCharacterEncoding("UTF-8");
        resp.getWriter().write("{\"id\":\"" + id + "\"}");
    }

    // ============================================================
    //  GET /task/list et GET /task/stream : lire les tâches
    // ============================================================

    /**
     * Dispatche vers handleList() ou handleStream() selon l'URL.
     */
    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws IOException {

        String path = req.getServletPath();

        if ("/task/list".equals(path)) {
            handleList(resp);           // → liste JSON de toutes les tâches
        } else if ("/task/stream".equals(path)) {
            handleStream(req, resp);    // → flux SSE temps réel
        } else {
            sendError(resp, 404, "Endpoint introuvable");
        }
    }

    // ---- GET /task/list ----

    /**
     * Retourne toutes les tâches en mémoire sous forme de tableau JSON.
     *
     * Exemple de réponse :
     *   [
     *     {"id":"abc","name":"backup","status":"SUCCESS","progress":100,...},
     *     {"id":"def","name":"deploy","status":"RUNNING","progress":40,...}
     *   ]
     *
     * Gson se charge de convertir la Collection<Task> en JSON automatiquement.
     */
    private void handleList(HttpServletResponse resp) throws IOException {
        Collection<Task> allTasks = tasks.values();
        resp.setContentType("application/json");
        resp.setCharacterEncoding("UTF-8");
        resp.getWriter().write(gson.toJson(allTasks));
    }

    // ---- GET /task/stream?id=… (SSE) ----

    /**
     * Ouvre un flux SSE pour suivre la progression d'une tâche en temps réel.
     *
     * FONCTIONNEMENT :
     *   1. On envoie immédiatement l'état actuel de la tâche.
     *   2. Si la tâche est déjà terminée, on ferme la connexion.
     *   3. Sinon, on passe en mode asynchrone (req.startAsync()).
     *   4. Le scheduler vérifie toutes les 300 ms si l'état a changé.
     *   5. À chaque changement, on envoie un message SSE.
     *   6. Quand la tâche est terminée (ou le client déconnecté),
     *      on annule la vérification et on ferme la connexion.
     *
     * L'AsyncListener détecte les déconnexions (timeout, erreur réseau)
     * pour nettoyer proprement.
     */
    private void handleStream(HttpServletRequest req, HttpServletResponse resp)
            throws IOException {

        // --- Valider le paramètre id ---
        String id = req.getParameter("id");
        if (id == null || id.isBlank()) {
            sendError(resp, 400, "Paramètre 'id' obligatoire");
            return;
        }

        Task task = tasks.get(id);
        if (task == null) {
            sendError(resp, 404, "Tâche introuvable : " + id);
            return;
        }

        ScheduledExecutorService scheduler = getScheduler();
        if (scheduler == null) {
            sendError(resp, 503, "Scheduler non disponible");
            return;
        }

        // --- En-têtes HTTP pour le SSE ---
        resp.setContentType("text/event-stream");   // type obligatoire pour SSE
        resp.setCharacterEncoding("UTF-8");
        resp.setHeader("Cache-Control", "no-cache"); // pas de mise en cache
        resp.setHeader("X-Accel-Buffering", "no");   // désactiver le buffer Nginx

        PrintWriter out = resp.getWriter();

        // "retry: 3000" = si la connexion coupe, le navigateur réessaiera dans 3s
        out.write("retry: 3000\n\n");
        out.flush();

        // Envoyer l'état actuel immédiatement (pour afficher la barre dès l'ouverture)
        sendSse(out, task);

        // Si la tâche est déjà terminée (SUCCESS/FAILED/CANCELLED), c'est fini
        if (task.isTerminal()) {
            return; // la connexion se ferme normalement
        }

        // --- Passer en mode ASYNCHRONE ---
        // startAsync() dit à Tomcat : "ne ferme pas cette réponse, je vais continuer à écrire"
        AsyncContext async = req.startAsync();
        async.setTimeout(0); // 0 = pas de timeout serveur (connexion illimitée)

        // AtomicReference pour partager la référence du job entre les threads
        AtomicReference<ScheduledFuture<?>> job = new AtomicReference<>();

        // --- AsyncListener : nettoyage quand le client se déconnecte ---
        // Sans ça, le scheduler continuerait à tourner même après déconnexion
        async.addListener(new AsyncListener() {
            @Override
            public void onComplete(AsyncEvent e) {
                cancelJob(job);  // annuler la vérification périodique
            }
            @Override
            public void onTimeout(AsyncEvent e) {
                cancelJob(job);
                async.complete(); // fermer proprement
            }
            @Override
            public void onError(AsyncEvent e) {
                cancelJob(job);  // erreur réseau → annuler
            }
            @Override
            public void onStartAsync(AsyncEvent e) {
                // Rien à faire ici
            }
        });

        // Mémoriser l'état précédent pour détecter les changements
        final String[] dernierStatus     = { task.status };
        final int[]    dernierProgression = { task.progress };

        // --- Planifier la vérification toutes les 300 ms ---
        ScheduledFuture<?> f = scheduler.scheduleAtFixedRate(() -> {
            try {
                // A-t-il eu un changement depuis la dernière vérification ?
                boolean change = !task.status.equals(dernierStatus[0])
                              || task.progress != dernierProgression[0];

                if (change) {
                    // Mettre à jour ce qu'on a mémorisé
                    dernierStatus[0]      = task.status;
                    dernierProgression[0] = task.progress;
                    // Envoyer le nouvel état au navigateur
                    sendSse(out, task);
                }

                // Arrêter si la tâche est terminée ou si le client est parti
                boolean clientParti = out.checkError(); // true si la connexion est coupée
                if (task.isTerminal() || clientParti) {
                    cancelJob(job);
                    try {
                        async.complete(); // fermer la connexion SSE proprement
                    } catch (IllegalStateException ignored) {
                        // déjà fermée (race condition bénigne)
                    }
                }

            } catch (Exception e) {
                // En cas d'erreur inattendue, on ferme proprement
                cancelJob(job);
                try { async.complete(); } catch (IllegalStateException ignored) { }
            }
        }, 300, 300, TimeUnit.MILLISECONDS);

        job.set(f); // mémoriser pour pouvoir annuler depuis l'AsyncListener
    }

    // ============================================================
    //  DELETE /task/cancel?id=… : annuler une tâche
    // ============================================================

    /**
     * Annule une tâche en cours.
     * Délègue l'annulation au TaskRunner (qui arrête les ticks planifiés).
     *
     * Codes de retour :
     *   200 → annulation effectuée
     *   400 → paramètre id manquant
     *   404 → tâche introuvable
     *   409 Conflict → la tâche est déjà terminée (rien à annuler)
     */
    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp)
            throws IOException {

        String id = req.getParameter("id");
        if (id == null || id.isBlank()) {
            sendError(resp, 400, "Paramètre 'id' obligatoire");
            return;
        }

        Task task = tasks.get(id);
        if (task == null) {
            sendError(resp, 404, "Tâche introuvable : " + id);
            return;
        }

        if (task.isTerminal()) {
            // 409 Conflict = on essaie d'annuler quelque chose qui ne peut plus l'être
            sendError(resp, 409, "La tâche est déjà terminée (statut : " + task.status + ")");
            return;
        }

        // Demander au runner d'annuler (il arrêtera les ticks planifiés)
        TaskRunner runner = runners.get(id);
        if (runner != null) {
            runner.cancel();
        }

        resp.setContentType("application/json");
        resp.setCharacterEncoding("UTF-8");
        resp.getWriter().write("{\"cancelled\":\"" + id + "\"}");
    }

    // ============================================================
    //  MÉTHODES PRIVÉES UTILITAIRES
    // ============================================================

    /**
     * Envoie un message SSE au format :
     *   data: {"id":"...","status":"RUNNING","progress":40}\n\n
     *
     * On n'envoie que les 3 champs utiles en temps réel.
     * Les autres (name, startedAt, etc.) sont récupérés via /task/list.
     */
    private static void sendSse(PrintWriter out, Task task) {
        String json = String.format(
            "{\"id\":\"%s\",\"status\":\"%s\",\"progress\":%d}",
            task.id, task.status, task.progress
        );
        out.write("data: " + json + "\n\n"); // \n\n = fin du message SSE
        out.flush(); // envoyer immédiatement (sans attendre le buffer)
    }

    /**
     * Envoie une réponse d'erreur JSON avec le code HTTP approprié.
     *
     * Exemple : sendError(resp, 404, "Tâche introuvable")
     * → HTTP 404 avec le corps : {"error":"Tâche introuvable"}
     */
    private static void sendError(HttpServletResponse resp, int code, String message)
            throws IOException {
        resp.setStatus(code);
        resp.setContentType("application/json");
        resp.setCharacterEncoding("UTF-8");
        resp.getWriter().write("{\"error\":\"" + message + "\"}");
    }

    /**
     * Récupère le scheduler partagé depuis le ServletContext.
     * Il a été créé par AppLifecycle (membre 1) au démarrage de Tomcat.
     * Retourne null si AppLifecycle n'a pas encore démarré.
     */
    private ScheduledExecutorService getScheduler() {
        return (ScheduledExecutorService)
                getServletContext().getAttribute(AppLifecycle.SCHEDULER);
    }

    /**
     * Annule le job de vérification SSE (périodique toutes les 300 ms).
     * Appelé quand la tâche est terminée ou quand le client se déconnecte.
     */
    private static void cancelJob(AtomicReference<ScheduledFuture<?>> job) {
        ScheduledFuture<?> f = job.get();
        if (f != null) {
            f.cancel(false); // false = ne pas interrompre si déjà en cours
        }
    }
}
