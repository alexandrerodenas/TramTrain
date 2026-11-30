# Tram-train Nantes ↔ Châteaubriant

Appli Android perso (Kotlin + Jetpack Compose) : les prochains tram-trains de la ligne C7,
avec retards, suppressions et alertes. **Aucune clé API** : elle utilise les flux publics
de la SNCF publiés sur [transport.data.gouv.fr](https://transport.data.gouv.fr/datasets/horaires-sncf).

## Ce que fait l'appli

- Deux onglets : **La Chapelle Centre → Nantes** et **Nantes (Jardin des Plantes) → La Chapelle Centre**.
  L'onglet vers Nantes s'ouvre avant 14 h, celui du retour après.
- Pour chaque train : heure prévue, heure réelle si retard, « À l'heure », « +N min » ou « Supprimé »,
  heure d'arrivée, numéro du train et messages de perturbation. Mise à jour chaque minute, ou en tirant la liste.
- **Alertes** : toutes les 15 minutes (quand des trains circulent), l'appli vérifie les trains des
  2 prochaines heures sur les deux trajets et envoie une notification si l'un est supprimé ou a
  5 min de retard ou plus. Désactivables dans Options.
- **Trains favoris** (du lundi au vendredi) : 8 h 44 La Chapelle Centre → Nantes et 17 h 35 Nantes → La Chapelle Centre
  préréglés, étoile ☆ sur chaque train pour en ajouter ou retirer. Toute alerte sur un favori donne une notification
  (suppression, retard même d'1 min, info trafic), surveillée jusqu'à 4 h avant le départ.
- **Infos X** : un troisième onglet affiche le compte X [@TERPays2LaLoire](https://x.com/TERPays2LaLoire).
  On s'y connecte une fois à X, la connexion est gardée.
- **Options avancées** : changer les deux arrêts (n'importe quel arrêt de la ligne).

## Installer

Télécharge https://github.com/alexandrerodenas/TramTrain/releases/latest/download/tramtrain.apk
(connecté à GitHub, le dépôt est privé), ouvre-le sur le téléphone et autorise l'installation.
Les nouvelles versions s'installent par-dessus l'ancienne.

## Données

| Flux | Usage | Taille |
| --- | --- | --- |
| [GTFS SNCF](https://eu.ftp.opendatasoft.com/sncf/plandata/Export_OpenData_SNCF_GTFS_NewTripId.zip) | horaires théoriques, téléchargés tous les 3 jours, seuls les ~185 trains de la ligne sont gardés | ≈ 5 Mo |
| [API Train Nomade](https://trainnomade.fr/api/) `gare/{uic}.json` | retards, suppressions et voies à nos deux arrêts (source principale) | ≈ 1,5 Ko par appel |
| [GTFS-RT trip updates](https://proxy.transport.data.gouv.fr/resource/sncf-gtfs-rt-trip-updates) | retards et suppressions, en secours si Train Nomade ne répond pas | ≈ 210 Ko compressés |
| [GTFS-RT service alerts](https://proxy.transport.data.gouv.fr/resource/sncf-gtfs-rt-service-alerts) | messages de perturbation, rechargés au plus toutes les 10 min | ≈ 130 Ko compressés |

Train Nomade compile les données temps réel SNCF (SIRI Lite, licence ODbL), sans clé, limité à
30 requêtes / 10 s : l'appli l'interroge au plus une fois par minute. Attribution affichée dans l'appli :
« Données SNCF compilées par Train Nomade ».

## Compiler

- **GitHub** : le workflow `.github/workflows/build.yml` lance les tests, vérifie les vrais flux
  (`:sncf:smoke`), compile l'APK et le publie dans la release `latest`.
- **Android Studio** : ouvrir le dossier, puis Run.
- Tests (JVM pur) : `./gradlew :sncf:test`. Vérification sur les vrais flux : `./gradlew :sncf:smoke`.

## Organisation

- `sncf/` : lecture du GTFS et du GTFS-RT (lecteur protobuf maison), calcul des départs. Kotlin pur, testé.
- `app/` : appli Android (écran Compose, ViewModel, préférences, alertes WorkManager).
