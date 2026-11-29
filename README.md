# Tram-train Nantes ↔ Châteaubriant

Prototype d'appli Android (Kotlin + Jetpack Compose) qui affiche les prochains départs
directs du tram-train entre deux gares de la ligne, dans les deux sens, avec les retards
et les trains supprimés, à partir de l'API SNCF (Navitia).

## Ce que fait l'appli

Appli perso, volontairement simple :

- Deux onglets : **La Chapelle-sur-Erdre Centre → Nantes** et **Nantes (Jardin des Plantes) → La Chapelle-sur-Erdre Centre**.
  L'onglet du matin (vers Nantes) s'ouvre avant 14 h, celui du retour après.
- Pour chaque train : heure prévue, heure réelle si retard, « À l'heure », « +N min » ou « Supprimé »,
  heure d'arrivée et messages de perturbation. Mise à jour chaque minute, ou en tirant la liste.
- **Alertes** : toutes les 15 minutes, l'appli vérifie les trains des 2 prochaines heures sur les deux
  trajets et envoie une notification si l'un est supprimé ou a 5 min de retard ou plus.
  Désactivables dans Options.
- **Options avancées** : changer les deux arrêts (n'importe quelle gare de la ligne).

## Installer

Télécharge https://github.com/alexandrerodenas/TramTrain/releases/latest/download/tramtrain.apk
(connecté à GitHub, le dépôt est privé), ouvre-le sur le téléphone et autorise l'installation.
Les nouvelles versions s'installent par-dessus l'ancienne.

## Clé API

1. Demande une clé gratuite sur https://www.digital.sncf.com/startup/api (page officielle, lien « token développeur » ; environ 5 000 requêtes par jour).
2. Au premier lancement, l'appli la demande et la garde sur le téléphone (bouton « Clé API » pour la changer).

Option : mets `navitia.key=TA_CLE` dans `local.properties` (non versionné) pour l'embarquer à la compilation.

Chaque rafraîchissement fait 4 appels (2 par sens : temps réel et théorique) : environ 240 par heure
d'appli ouverte, et environ 400 par jour pour les alertes en arrière-plan. Le quota est d'environ 5 000 par jour.

## Compiler

- **Android Studio** : ouvrir le dossier, puis Run.
- **Ligne de commande** : `./gradlew :app:assembleDebug`, l'APK est dans `app/build/outputs/apk/debug/`.
- **GitHub** : le workflow `.github/workflows/build.yml` compile l'APK à chaque push et le
  publie dans les artefacts du run.

Tests du client API (JVM pur) : `./gradlew :navitia:test`.

## Organisation

- `navitia/` : client de l'API SNCF, en Kotlin pur et testé (recherche de gare, départs, retards, suppressions).
- `app/` : appli Android (écran Compose, ViewModel, préférences).

## Limites connues du prototype

- Les trains supprimés sont déduits en comparant l'horaire théorique et le temps réel
  (Navitia retire les trains supprimés du temps réel), ou via une perturbation « NO_SERVICE ».
- Les identifiants de gares sont résolus par leur nom via l'API au premier appel, puis gardés en cache.
- Pas encore de mode hors ligne (GTFS) ni de widget.
