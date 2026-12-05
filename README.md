# Application de monitoring système

Ce projet consiste à développer une application web qui permet de surveiller les ressources d'un ordinateur et de suivre leur évolution en temps réel.

L'application utilise Java Servlets pour gérer les échanges avec le serveur et une interface web pour afficher les différentes informations collectées.

## Fonctionnalités

- **Monitoring système :** collecte des informations sur le processeur, la mémoire et le disque.
- **Affichage en temps réel :** mise à jour des données grâce à Server-Sent Events (SSE).
- **Historique :** enregistrement des mesures pour pouvoir consulter les données précédentes.
- **Notifications et alertes :** détection des situations où certaines ressources dépassent les seuils définis.
- **Surveillance des logs :** lecture et suivi des fichiers journaux de l'application.
- **Monitoring multi-serveurs :** collecte et affichage des informations provenant de plusieurs serveurs.

## Technologies utilisées

| Technologie | Utilisation |
|---|---|
| Java 17 | Développement de l'application |
| Jakarta Servlets | Gestion des requêtes HTTP |
| Apache Tomcat 10.1 | Serveur d'application |
| Maven 3.9+ | Compilation et gestion des dépendances |
| OSHI | Collecte des informations système |
| Server-Sent Events (SSE) | Transmission des données en temps réel |
| HTML, CSS, JavaScript | Développement de l'interface web |
| JDBC | Communication avec la base de données |
| Gson | Conversion et traitement des données JSON |

## Organisation du projet

Le code source est organisé en plusieurs modules, chacun ayant un rôle précis :

| Module | Description |
|---|---|
| `core/` | Gestion des composants principaux de l'application |
| `metrics/` | Collecte et exposition des métriques système |
| `db/` | Gestion de la base de données et de l'historique |
| `notif/` | Gestion des notifications et des alertes |
| `logs/` | Lecture et suivi des fichiers logs |
| `remote/` | Collecte des informations des serveurs distants |
| `task/` | Gestion des tâches |

Les fichiers de l'interface web se trouvent dans `src/main/webapp/`, tandis que les classes Java sont dans `src/main/java/`.

## Installation et lancement

### Prérequis

- JDK 17
- Maven 3.9 ou supérieur
- Apache Tomcat 10.1

### Récupération du projet

Cloner le dépôt GitHub :

```bash
git clone <lien-du-depot>
```

Accéder au dossier Maven :

```bash
cd projet
```

### Compilation

Exécuter la commande suivante pour compiler le projet et générer le fichier WAR :

```bash
mvn clean package
```

Le fichier généré se trouve ici :

```text
target/monitoring.war
```

### Déploiement

Déployer `monitoring.war` sur Apache Tomcat 10.1, puis accéder à l'application depuis le navigateur :

```text
http://localhost:8080/monitoring/
```

L'adresse peut varier selon la configuration de Tomcat.

## Répartition des rôles

Le projet a été développé en groupe, avec une répartition du travail par modules.

| Membre | Rôle |
|---|---|
| **Habib Hamrouni** | Développement du module de surveillance des logs : lecture, suivi et traitement des fichiers journaux |
| **Mariem Hamdi** | Développement du monitoring système : collecte des métriques avec OSHI et affichage des données |
| **Ranim Hasni** | Développement du module multi-serveurs : collecte des informations à distance et visualisation des serveurs |
| **Syrine Ghorbel** | Développement du module de notifications et d'alertes |
| **Yasmine Jaoua** | Développement du module historique : enregistrement, consultation et rejeu des mesures |
| **Yassine Ghariani** | Contribution au module de gestion des flux de données en temps réel avec SSE |

## Travail avec Git

Le développement a été organisé avec Git et GitHub afin de faciliter le travail en parallèle.

- Chaque membre travaille sur une branche dédiée à sa partie.
- Les modifications sont enregistrées avec des commits réguliers.
- Les branches sont intégrées dans `main` après vérification.
- Le dépôt central permet de retrouver l'historique des contributions de chaque membre.