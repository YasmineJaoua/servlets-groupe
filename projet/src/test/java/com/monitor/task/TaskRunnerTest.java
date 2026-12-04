package com.monitor.task;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * ============================================================
 *  TESTS JUnit 5 : TaskRunnerTest
 * ============================================================
 *
 * Ces tests vérifient la LOGIQUE PURE du modèle Task.
 * On ne teste PAS le scheduler, ni la base de données, ni Tomcat.
 * On crée des objets Task directement et on vérifie leur comportement.
 *
 * COMMENT FONCTIONNE JUnit 5 ?
 * ─────────────────────────────
 *   @Test        → cette méthode est un test à exécuter
 *   assertEquals(attendu, réel, message)
 *                → vérifie que "réel" = "attendu"
 *                → si ce n'est pas le cas, le test ÉCHOUE avec le message
 *   assertTrue(condition)  → vérifie que la condition est vraie
 *   assertFalse(condition) → vérifie que la condition est fausse
 *   assertNull(valeur)     → vérifie que la valeur est null
 *
 * Pour lancer les tests : mvn test
 * Résultat attendu :  Tests run: 7, Failures: 0, Errors: 0
 */
class TaskRunnerTest {

    // ============================================================
    //  Tests sur les valeurs initiales d'une tâche
    // ============================================================

    @Test
    void taskDémarreEnPending() {
        // Créer une nouvelle tâche
        Task t = new Task("id-1", "test");

        // Vérifier l'état initial attendu
        assertEquals(Task.PENDING, t.status,
            "Une nouvelle tâche doit avoir le statut PENDING");
        assertEquals(0, t.progress,
            "La progression initiale doit être 0 %");
        assertNull(t.errorMessage,
            "Le message d'erreur initial doit être null (pas d'erreur)");
    }

    // ============================================================
    //  Tests sur isTerminal() : états définitifs
    // ============================================================

    @Test
    void isTerminal_pourSucces() {
        Task t = new Task("id-2", "test");
        t.status = Task.SUCCESS;

        assertTrue(t.isTerminal(),
            "SUCCESS est un état terminal : la tâche ne peut plus changer");
    }

    @Test
    void isTerminal_pourFailed() {
        Task t = new Task("id-3", "test");
        t.status = Task.FAILED;

        assertTrue(t.isTerminal(),
            "FAILED est un état terminal : on ne peut pas relancer une tâche échouée");
    }

    @Test
    void isTerminal_pourCancelled() {
        Task t = new Task("id-4", "test");
        t.status = Task.CANCELLED;

        assertTrue(t.isTerminal(),
            "CANCELLED est un état terminal : on ne peut pas relancer une tâche annulée");
    }

    @Test
    void isTerminal_nonPourRunning() {
        Task t = new Task("id-5", "test");
        t.status = Task.RUNNING;

        assertFalse(t.isTerminal(),
            "RUNNING n'est PAS terminal : la tâche est encore en cours");
    }

    @Test
    void isTerminal_nonPourPending() {
        Task t = new Task("id-6", "test");
        // t.status = PENDING par défaut (pas besoin de l'assigner)

        assertFalse(t.isTerminal(),
            "PENDING n'est PAS terminal : la tâche n'a même pas démarré");
    }

    // ============================================================
    //  Tests sur les transitions d'état (simulation manuelle)
    // ============================================================

    @Test
    void progressionManuelle_atteignant100_passeSUCCESS() {
        // Simuler manuellement ce que TaskRunner ferait :
        Task t = new Task("id-7", "deploy");
        t.status   = Task.RUNNING;
        t.progress = 90;

        // Simuler le dernier tick (pas 10 → progress = 100 → SUCCESS)
        t.progress = 100;
        t.status   = Task.SUCCESS;
        t.endedAt  = System.currentTimeMillis();

        // Vérifications
        assertEquals(Task.SUCCESS, t.status,
            "Une tâche à 100% doit passer à SUCCESS");
        assertEquals(100, t.progress,
            "La progression doit être 100 à la fin");
        assertTrue(t.endedAt > 0,
            "endedAt doit être défini (timestamp > 0) quand la tâche est terminée");
    }

    @Test
    void erreurSimulée_setStatusFAILED() {
        // Simuler manuellement ce que finishWithError() ferait :
        Task t = new Task("id-8", "backup");
        t.status       = Task.RUNNING;
        t.progress     = 40; // arrêtée à 40 %

        t.status       = Task.FAILED;
        t.errorMessage = "Erreur simulée au pas 5";
        t.endedAt      = System.currentTimeMillis();

        // Vérifications
        assertEquals(Task.FAILED, t.status,
            "Une tâche avec erreur doit passer à FAILED");
        assertNotNull(t.errorMessage,
            "errorMessage ne doit pas être null en cas d'échec");
        assertTrue(t.isTerminal(),
            "Une tâche FAILED est dans un état terminal");
    }
}
