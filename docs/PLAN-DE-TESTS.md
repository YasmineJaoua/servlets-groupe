# Plan de tests — Module 6 : multi-serveurs et heatmap

Les tests unitaires automatisés couvrent les transitions d'état. Les essais ci-dessous
sont à exécuter sur l'application déployée dans Tomcat 10.1. Compléter la colonne
« Résultat obtenu » pendant la recette avec les autres membres de l'équipe.

| Module / référence | Cas de test | Résultat attendu | Résultat obtenu |
|---|---|---|---|
| Dashboard — §9.4 | Ouvrir `index.html` | Les jauges et le flux SSE du serveur local fonctionnent | À renseigner |
| Tâches — §9.4 | Lancer une tâche puis provoquer une erreur | L'état et l'erreur apparaissent dans le module concerné | À renseigner |
| Monitoring — §9.4 | Simuler un CPU à 95 % | La jauge CPU atteint environ 95 % et passe en niveau critique | À renseigner |
| Logs — §9.4 | Générer une ligne ERROR | La ligne ERROR est visible dans les logs | À renseigner |
| Replay — §9.4 | Rejouer une séquence à vitesse x10 | La chronologie est rejouée à la vitesse demandée | À renseigner |
| Multi-serveurs — §10.2 | Démarrer trois simulateurs sur 8081, 8082 et 8083 | Trois tuiles apparaissent dans la heatmap | À renseigner |
| Multi-serveurs — §10.2 | Arrêter un simulateur ou appeler `/crash` | Après trois collectes en échec, sa tuile passe DOWN (gris) | À renseigner |
| Multi-serveurs — §10.2 | Appeler `/recover` sur le simulateur | Le serveur repasse UP dès la première collecte réussie | À renseigner |
| Multi-serveurs — §10.2 | Cliquer sur une tuile | CPU, mémoire, URL, statut, latence et date sont affichés | À renseigner |
| Multi-serveurs — §10.2 | Ouvrir `/remote/servers` | Une réponse JSON agrégée est retournée | À renseigner |
| Multi-serveurs — §10.2 | Rendre un serveur DOWN après l'avoir vu UP | Une notification CRITICAL est publiée si un Notifier est installé | À renseigner |
| Charge — §10.2 | Ouvrir l'application avec 200 navigateurs | Vérifier stabilité, temps de réponse et absence d'erreurs serveur | À renseigner |

## Préparation des simulateurs

Depuis la racine du projet Maven (`projet/`), compiler :

```bash
mvn clean package
```

Lancer trois simulateurs dans trois terminaux, avec le classpath de l'application
(compilation Maven requise) :

```bash
java -cp target/classes com.monitor.remote.RemoteSimulator 8081
java -cp target/classes com.monitor.remote.RemoteSimulator 8082
java -cp target/classes com.monitor.remote.RemoteSimulator 8083
```

Déployer `target/monitoring.war` dans Tomcat 10.1, puis ouvrir :

- `http://localhost:8080/monitoring/heatmap.html`
- `http://localhost:8080/monitoring/remote/servers`

Pour simuler une panne sans arrêter le processus, appeler `http://localhost:8081/crash`.
Pour rétablir le serveur, appeler `http://localhost:8081/recover`.

## Tests automatisés

```bash
mvn test
```

Les tests `ServerInfoTest` vérifient le seuil de trois échecs, la remise à zéro du
compteur après succès, la transition UP → DOWN et la récupération DOWN → UP.
