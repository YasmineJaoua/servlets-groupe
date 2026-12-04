package com.monitor.core;

/**
 * Interface partagée entre les modules.
 * Le membre 3 publie l'implémentation dans le ServletContext sous CONTEXT_KEY.
 * On la récupère au moment de l'envoi (jamais au démarrage) ; si elle est
 * null, on ne fait rien.
 */
public interface Notifier {

    /** Clé dans le ServletContext. */
    String CONTEXT_KEY = "notifier";

    /**
     * Publie une notification.
     *
     * @param level   niveau : "INFO", "WARN", "CRITICAL", …
     * @param source  nom du module qui envoie (ex. "task")
     * @param message texte libre
     */
    void publish(String level, String source, String message);
}
