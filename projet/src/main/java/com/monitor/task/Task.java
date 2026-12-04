package com.monitor.task;

/**
 * ============================================================
 *  MODÈLE : Task (une tâche)
 * ============================================================
 *
 * Cette classe représente UNE tâche dans le système.
 * Elle contient toutes les informations sur cette tâche :
 *   - son identifiant unique
 *   - son nom
 *   - son état actuel (PENDING, RUNNING, etc.)
 *   - sa progression (0 à 100 %)
 *   - les dates de début et de fin
 *   - un éventuel message d'erreur
 *
 * Pourquoi les champs sont "public" ?
 *   → La bibliothèque Gson (qui convertit en JSON) peut lire
 *     les champs publics directement, sans getter.
 *     Cela simplifie beaucoup le code.
 *
 * Pourquoi "volatile" sur status et progress ?
 *   → Ces champs sont modifiés par le scheduler (un thread en arrière-plan)
 *     et lus par la servlet (un autre thread).
 *     "volatile" garantit que chaque thread voit la dernière valeur écrite,
 *     sans décalage dû au cache processeur.
 */
public class Task {

    // ============================================================
    //  CONSTANTES : les 5 états possibles d'une tâche
    // ============================================================

    /** La tâche est créée mais pas encore démarrée. */
    public static final String PENDING = "PENDING";

    /** La tâche est en cours d'exécution (progression en cours). */
    public static final String RUNNING = "RUNNING";

    /** La tâche s'est terminée avec succès (progress = 100). */
    public static final String SUCCESS = "SUCCESS";

    /** La tâche a échoué à cause d'une erreur. */
    public static final String FAILED = "FAILED";

    /** La tâche a été annulée manuellement par l'utilisateur. */
    public static final String CANCELLED = "CANCELLED";

    // ============================================================
    //  CHAMPS : les données de la tâche
    // ============================================================

    /** Identifiant unique de la tâche (UUID généré automatiquement). */
    public final String id;

    /** Nom donné par l'utilisateur (ex. "backup", "deploy"). */
    public final String name;

    /**
     * État actuel de la tâche.
     * "volatile" car modifié par le scheduler et lu par la servlet.
     */
    public volatile String status;

    /**
     * Progression de 0 à 100 %.
     * "volatile" pour la même raison que status.
     */
    public volatile int progress;

    /** Date/heure de création de la tâche (en millisecondes depuis 1970). */
    public final long startedAt;

    /**
     * Date/heure de fin de la tâche.
     * Vaut 0 tant que la tâche n'est pas terminée.
     */
    public volatile long endedAt;

    /**
     * Message d'erreur en cas d'échec.
     * Vaut null si tout s'est bien passé.
     */
    public volatile String errorMessage;

    // ============================================================
    //  CONSTRUCTEUR
    // ============================================================

    /**
     * Crée une nouvelle tâche avec un état PENDING et une progression à 0.
     *
     * @param id   identifiant unique (UUID)
     * @param name nom de la tâche
     */
    public Task(String id, String name) {
        this.id           = id;
        this.name         = name;
        this.status       = PENDING;    // état initial : en attente
        this.progress     = 0;          // progression : 0 %
        this.startedAt    = System.currentTimeMillis();  // heure actuelle
        this.endedAt      = 0;          // 0 = pas encore terminée
        this.errorMessage = null;       // null = pas d'erreur
    }

    // ============================================================
    //  MÉTHODE UTILITAIRE
    // ============================================================

    /**
     * Indique si la tâche est dans un état "terminal" (définitif).
     * Un état terminal signifie que la tâche ne peut plus changer d'état.
     *
     * @return true si SUCCESS, FAILED ou CANCELLED ; false sinon
     */
    public boolean isTerminal() {
        return SUCCESS.equals(status)
            || FAILED.equals(status)
            || CANCELLED.equals(status);
    }
}
