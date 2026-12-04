package com.monitor.task;

import com.monitor.core.Notifier;

import jakarta.servlet.ServletContext;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * ============================================================
 *  RUNNER : TaskRunner (simulation d'une tâche)
 * ============================================================
 *
 * Cette classe simule l'exécution d'une tâche de 0 à 100 %,
 * en avançant de 10 % toutes les 500 millisecondes.
 *
 * PRINCIPE FONDAMENTAL : pas de Thread.sleep() !
 * ─────────────────────────────────────────────
 * On aurait pu écrire :
 *
 *   for (int i = 10; i <= 100; i += 10) {
 *       task.progress = i;
 *       Thread.sleep(500);   ← INTERDIT : bloque un thread Tomcat
 *   }
 *
 * À la place, on utilise le scheduler partagé (ScheduledExecutorService)
 * qui planifie chaque "pas" indépendamment :
 *
 *   start() → schedule(tick, 500ms)
 *   tick()  → avance de 10% → schedule(tick, 500ms) ← se replanifie
 *   tick()  → avance de 10% → schedule(tick, 500ms)
 *   ...
 *   tick()  → progress = 100 → SUCCESS (fin, pas de replanification)
 *
 * Chaque "tick" dure quelques microsecondes.
 * Le thread est libéré entre les ticks → Tomcat peut servir d'autres requêtes.
 *
 * ANNULATION :
 *   cancel() annule le prochain tick planifié via ScheduledFuture.cancel().
 *   Si le tick est déjà en cours quand cancel() est appelé, isTerminal()
 *   au début de tick() arrête proprement.
 */
public class TaskRunner {

    // ============================================================
    //  CONSTANTES
    // ============================================================

    /** Progression ajoutée à chaque pas (10 %). */
    private static final int STEP_PERCENT = 10;

    /** Délai entre deux pas (500 millisecondes). */
    private static final long STEP_MS = 500;

    // ============================================================
    //  ATTRIBUTS
    // ============================================================

    /** La tâche que ce runner gère. */
    private final Task task;

    /**
     * Si true, la tâche provoquera une erreur au pas 5 (= 50 %).
     * Utile pour tester le comportement en cas d'erreur.
     */
    private final boolean failOnStep5;

    /** Le scheduler partagé récupéré depuis le ServletContext. */
    private final ScheduledExecutorService scheduler;

    /** Le contexte de l'application (pour les logs et le Notifier). */
    private final ServletContext ctx;

    /** Pour sauvegarder les changements en base de données. */
    private final TaskRepository repo;

    /**
     * Référence sur le prochain tick planifié.
     * "AtomicReference" car modifié depuis plusieurs threads.
     * Permet d'annuler le prochain tick avec nextTick.get().cancel().
     */
    private final AtomicReference<ScheduledFuture<?>> nextTick = new AtomicReference<>();

    /**
     * Compteur du pas actuel (commence à 0, monte jusqu'à 10).
     * "AtomicInteger" pour être thread-safe (incrément sûr depuis le scheduler).
     */
    private final AtomicInteger step = new AtomicInteger(0);

    // ============================================================
    //  CONSTRUCTEUR
    // ============================================================

    /**
     * @param task        la tâche à exécuter
     * @param failOnStep5 true pour simuler une erreur au pas 5
     * @param scheduler   le scheduler partagé (depuis AppLifecycle)
     * @param ctx         le contexte servlet (pour logs et Notifier)
     * @param repo        pour sauvegarder en base de données
     */
    public TaskRunner(Task task,
                      boolean failOnStep5,
                      ScheduledExecutorService scheduler,
                      ServletContext ctx,
                      TaskRepository repo) {
        this.task        = task;
        this.failOnStep5 = failOnStep5;
        this.scheduler   = scheduler;
        this.ctx         = ctx;
        this.repo        = repo;
    }

    // ============================================================
    //  API PUBLIQUE
    // ============================================================

    /**
     * Lance la tâche :
     *   1. Passe le statut à RUNNING
     *   2. Sauvegarde en base de données
     *   3. Planifie le premier tick dans 500 ms
     */
    public void start() {
        task.status = Task.RUNNING;
        saveQuiet();          // enregistrer l'état RUNNING en DB
        scheduleNextTick();   // planifier le premier pas
    }

    /**
     * Annule la tâche depuis l'extérieur (appel depuis DELETE /task/cancel).
     *
     * Annule le prochain tick planifié, puis passe le statut à CANCELLED.
     * Si la tâche est déjà terminée (SUCCESS/FAILED), ne fait rien.
     */
    public void cancel() {
        // Annuler le prochain tick qui attend dans le scheduler
        ScheduledFuture<?> f = nextTick.get();
        if (f != null) {
            f.cancel(false); // false = ne pas interrompre si déjà en cours
        }

        // Marquer comme annulée seulement si pas déjà dans un état terminal
        if (!task.isTerminal()) {
            task.status  = Task.CANCELLED;
            task.endedAt = System.currentTimeMillis();
            saveQuiet();
        }
    }

    // ============================================================
    //  MÉTHODES PRIVÉES
    // ============================================================

    /**
     * Planifie le prochain tick dans STEP_MS millisecondes.
     * this::tick est une référence de méthode = équivalent à () -> tick()
     */
    private void scheduleNextTick() {
        ScheduledFuture<?> f = scheduler.schedule(this::tick, STEP_MS, TimeUnit.MILLISECONDS);
        nextTick.set(f); // mémoriser pour pouvoir annuler
    }

    /**
     * UN PAS de progression.
     * Cette méthode est appelée par le scheduler toutes les 500 ms.
     *
     * Elle :
     *   1. Vérifie si la tâche est encore active
     *   2. Simule une erreur si demandé (au pas 5)
     *   3. Avance la progression de 10 %
     *   4. Termine si 100 % atteint, ou replanifie un tick sinon
     */
    private void tick() {

        // Sécurité : si cancel() a été appelé entre-temps, on arrête tout
        if (task.isTerminal()) {
            return;
        }

        // Incrémenter le compteur de pas (1, 2, 3, ... 10)
        int currentStep = step.incrementAndGet();

        // --- Simulation d'erreur au pas 5 (si failOnStep5 = true) ---
        if (failOnStep5 && currentStep == 5) {
            finishWithError("Erreur simulée au pas " + currentStep);
            return; // arrêter ici, pas de prochain tick
        }

        // --- Avancer la progression ---
        // Math.min garantit qu'on ne dépasse pas 100
        task.progress = Math.min(currentStep * STEP_PERCENT, 100);

        if (task.progress >= 100) {
            // ✅ Tâche terminée avec succès
            task.status  = Task.SUCCESS;
            task.endedAt = System.currentTimeMillis();
            saveQuiet();
            // Pas de scheduleNextTick() → c'est la fin

        } else {
            // 🔄 Pas encore terminée : sauvegarder et planifier le pas suivant
            saveQuiet();
            scheduleNextTick();
        }
    }

    /**
     * Termine la tâche avec un statut FAILED et un message d'erreur.
     * Envoie aussi une notification au membre 3 (si disponible).
     *
     * @param message description de l'erreur
     */
    private void finishWithError(String message) {
        task.status       = Task.FAILED;
        task.errorMessage = message;
        task.endedAt      = System.currentTimeMillis();
        saveQuiet();

        // Notification vers le module 3 (Alertes/Toasts)
        // On récupère le Notifier AU MOMENT de l'envoi (jamais au démarrage)
        // car le membre 3 peut ne pas encore avoir démarré.
        Notifier notifier = (Notifier) ctx.getAttribute(Notifier.CONTEXT_KEY);
        if (notifier != null) {
            // null-check : si le membre 3 n'a pas déployé son module, on ne plante pas
            notifier.publish("CRITICAL", "task",
                    "Tâche " + task.name + " en échec : " + message);
        }
    }

    /**
     * Sauvegarde la tâche en base de données sans propager l'exception.
     *
     * Pourquoi "Quiet" (silencieux) ?
     * → Cette méthode est appelée depuis le scheduler (un thread interne).
     *   Si elle lançait une exception non catchée, le scheduler arrêterait
     *   de planifier des ticks → la tâche resterait bloquée pour toujours.
     *   On log l'erreur mais on continue.
     */
    private void saveQuiet() {
        try {
            repo.update(task);
        } catch (Exception e) {
            // Pas de System.out.println → utiliser le logger du ServletContext
            ctx.log("TaskRunner : impossible d'enregistrer la tâche " + task.id, e);
        }
    }
}
