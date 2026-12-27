# DamLink : plan d'action (phase B et déplacement)

> Source : `docs/verification/audit/AUDIT-PHASE-A.md` (13/12/2026). Identifiants des problèmes : B1..B5 (bloquants), M1..M9 (majeurs), m1..m12 (mineurs), c1..c4 (cosmétiques).
> Règles de validation : `CLAUDE.md`, section « Rôle : Agent Supervisor DamLink ». Un lot est validé seulement si les trois conditions sont réunies :
> 1. tests verts des projets touchés ;
> 2. MS4 (165 tests à l'audit, 247 depuis B8) et MS7 (77 tests à l'audit, 87 depuis B7a) verts ;
> 3. vérification fonctionnelle prouvée dans `docs/verification/integration/<lot>-*.txt`.
>
> Un lot = une session = un commit local. Aucun push sans demande d'Amin.

## Vue d'ensemble

| Lot | Titre | Problèmes couverts | Dépend de | Statut |
|---|---|---|---|---|
| B0 | Mise en place du pilotage | — | audit A | validé |
| B1 | Identité du donneur MS1 ↔ MS2 | B1, B2, B3 | — | validé |
| B2 | MS5 ↔ MS4 (transfusion, hôpitaux) | B4, B5, M4 | — | validé |
| B3 | Routage Gateway | M2, M3 (+ m8 route MS6 si décidé) | — | validé |
| B4 | Événements MS1 | M1 | B1 | validé (`f2027e7`) |
| B5 | Données d'analyse et codes de poche | M6, M8 | — | validé |
| B6 | Sécurité et tests | M5, M7 | B1, B2 (pour ne pas réécrire deux fois) | validé |
| B7a | Replis 4xx, codes d'erreur, actuator, `reasonCategory`, désactivation, mineurs du code | m1..m4, m6, m7, m11, m12 | B1 à B6 | validé |
| B7b | Documentation, retrait de MS6, actuator Gateway et modèle, cosmétiques | M9, m7 (doc), m8..m10, c1..c4 | B7a | validé |
| B8 | Scénario §19.3 complet et non-régression | contrôle final | B1 à B7 | validé |
| G1 | Analyse des branches Git (lecture seule) | dépôt `Desktop\DamLink` | B8 | validé |
| C | Déplacement vers `C:\Users\Amine\Desktop\DamLink-Platform` et publication (`integration/v1`) | audit §8 | B8, G1 | validé |
| G2 | Nettoyage Git | rapport G1 | C, approbation écrite d'Amin | terminé (21/12) |
| D | Dockerisation complète (Docker Compose) | demande d'Amin du 26/12 | G2 | validé (27/12) |

**Ordre d'exécution : B1 → … → B8 → G1 → C → G2.** Les lots B1, B2, B3 et B5 sont indépendants.

**Tous les lots sont terminés.** Restent :
- la release v1.0.1 : tag posé sur `main` après la fusion de sa PR ;
- les actions manuelles d'Amin : archiver les anciens dossiers (`Desktop\DamLink`, `Downloads\DamLink-integrated-MS1`) et remettre les données à zéro le jour de la démo.

**Amélioration possible, après la démo** (décision d'Amin, 21/12) : `Demarrer-Tout` (`docs/demo/terminal-demo.ps1`) lance MS4 et MS5 en parallèle ; le faire démarrer `stock-service`, attendre `UP`, puis `transfusion-service`. Script inchangé d'ici là : le démarrage un par un documenté dans `docs/DEMO-FINALE.md` suffit.

---

## B1 : Identité du donneur (B1, B2, B3)

**Décision prise (13/12, Amin)** :
- Les données de démo MS1 sont rattachées par `preferred_username`.
- Le `sub` Keycloak est enregistré dans `keycloakUserId` au premier appel `/me` (demo-data.md §4, proposition validée).
- MS2 obtient le `donorId` **via MS1**, jamais par hash.
- MS2 ne dépend plus de `serviceAvailable`.

| Sous-tâche | Fichiers | Agent |
|---|---|---|
| Contrat : endpoint utilisé par MS2. Proposition : `GET /api/v1/donors/me/eligibility` (DONOR), renvoyant `{donorId, eligible, reason, nextEligibleDate}` ; sinon `GET /donors/me` puis `/donors/{id}/eligibility`. Le supervisor tranche dans le contrat avant le code | `docs/contracts/donor-service.md`, `collection-service.md`, `demo-data.md` | docs-keeper |
| MS1 : champ `keycloakUsername`, rattachement username → `sub` au premier appel authentifié, données de démo par username, endpoint retenu, tests (vrai `sub` UUID) | `services/donor-service/**` | service-fixer |
| MS2 : client Feign sur l'endpoint retenu, suppression du hash et de `extractDonorId`, DTO distant conforme à MS1 sans `serviceAvailable`. `FallbackFactory` : 404 → `DONOR_NOT_FOUND` (404), 401/403 relayés, panne → `PENDING_VERIFICATION`. Tests | `services/collection-service/**` | service-fixer |
| Vérification réelle | `docs/verification/integration/B1-*.txt` | integration-tester |

**Validation fonctionnelle** :
- donor1 (jeton réel) `POST /api/v1/appointments` via la Gateway → **201, statut `CONFIRMED`, `donorId=1`** ;
- `GET /api/v1/donors/me` [donor1] → 200 ;
- avec MS1 arrêté → `PENDING_VERIFICATION`.

---

## B2 : MS5 ↔ MS4 (B4, B5, M4)

| Sous-tâche | Fichiers | Agent |
|---|---|---|
| MS5 : DTO local aligné sur le contrat stock-service §3 (`code`, `bloodGroup`, `status`, `deliveredToHospitalId`, `expiryDate`, …) | `transfusion-service/.../dto/StockUnitResponse.java`, service | service-fixer |
| MS5 : relais du jeton avec **un seul** circuit breaker (guide A6). Suppression de la double couche `CircuitBreakerFactory` + Feign. `FallbackFactory` : 404 → `UNIT_NOT_FOUND` 404, 401/403 relayés (jamais 503), panne → 503. Test prouvant que l'en-tête `Authorization` est relayé | `transfusion-service/.../feign/**`, `config/**` | service-fixer |
| MS5 : `DataInitializer` (profil dev, si table vide) avec hôpitaux 1 « CHU démo Tunis » et 2 « Hôpital démo Sfax » | `transfusion-service/.../config/DataInitializer.java` | service-fixer |
| MS4 : client Feign `transfusion-service` `GET /api/v1/hospitals/{id}` avec repli (404 → 404 ou 409 selon le contrat, panne → 503), branché dans `HospitalVerifier`. **Interrupteur `damlink.stock.hospital-verification.enabled=false` par défaut** (inchangé dans config-repo). Modification de MS4 **autorisée par ce lot** | `stock-service/.../client/**`, `service/HospitalVerifier.java` | service-fixer |
| Vérification réelle | `docs/verification/integration/B2-*.txt` | integration-tester |

**Validation fonctionnelle** :
- hospital1 `POST /api/v1/transfusions` sur une unité `DELIVERED` à l'hôpital 1 → **201** ;
- `transfusion.recorded` consommé : unité **`TRANSFUSED`** dans MS4 (`GET /units/{code}` et `/movements`) ;
- unité inconnue → 404 (et non 503) ;
- appel sans relais possible → 401/403 relayés ;
- `GET /hospitals/1` → 200 ;
- MS4 → MS5 testé avec l'interrupteur à `true` le temps de la vérification (valeur surchargée au lancement, pas dans le config-repo).

---

## B3 : Routage Gateway (M2, M3)

**Modification de `infrastructure/gateway-service` autorisée par ce lot.**

| Sous-tâche | Fichiers | Agent |
|---|---|---|
| Ajouter `/api/v1/slots/**` à la route `collection-service` | `infrastructure/gateway-service/src/main/resources/application.properties`, README Gateway, guide §2.1 (ligne MS2, sur décision) | service-fixer, docs-keeper |
| MS5 : `GET /units/{code}/trace` déplacé vers `GET /api/v1/transfusions/units/{code}/trace` (décision du 14/12), contrat MS5 mis à jour | `transfusion-service/.../controller/TransfusionController.java`, `docs/contracts/transfusion-service.md` | service-fixer, docs-keeper |
| Route `quality-service` : retrait **seulement si Amin le décide** (PROJECT_STATUS point 2) | Gateway | supervisor |

**Validation fonctionnelle** :
- `POST /api/v1/slots` [agent1] via la Gateway → 201 ;
- `GET` trace [admin1] via la Gateway → 200 (ou 404 métier `UNIT_TRACE_NOT_FOUND`, et non « No static resource ») ;
- `/actuator/gateway/routes` conforme.

---

## B4 : Événements MS1 (M1)

Prérequis : B1 validé. Payloads de `events.md` §4.1, §4.2, §4.5 et §4.8 confirmés le 14/12 (payload MS7 pour `donor.*` ; payload MS3 réel pour `bag.rejected` ; payload MS5 réel pour la réaction, que MS1 ne consomme pas).

| Sous-tâche | Fichiers | Agent |
|---|---|---|
| Contrat : `events.md` (statuts, payloads `bag.rejected` et `transfusion.reaction.reported` avec types), `donor-service.md` §4 | docs | docs-keeper |
| MS1 producteur : `RabbitMQConfig` (exchange, DLX), `EventPublisher` + `RabbitEventRelay` après commit, `donor.registered` / `donor.updated` / `donor.eligibility.changed` (payload `DonorSnapshotPayload` de MS7) | `donor-service/.../messaging/**`, `DonorService` | service-fixer |
| MS1 consommateurs : `donor-service.donation.collected` (dernier don, `nextEligibleDate` = date + `min-days-between-donations`), `donor-service.bag.rejected` (ajournement de précaution de `rejected-bag-deferral-days` jours pour tout rejet). Files + DLQ, `processed_events`, idempotence | `donor-service/.../messaging/consumer/**` | service-fixer |
| Vérification réelle | `docs/verification/integration/B4-*.txt` | integration-tester |

**Validation fonctionnelle** :
- 10 files, chacune avec 1 consommateur ;
- un don enregistré par MS2 met à jour `nextEligibleDate` de donor1 et publie `donor.eligibility.changed`, reçu par MS7 ;
- la mise à jour du profil de donor1 publie `donor.updated` (MS7 à jour) ;
- un message rejoué (même `eventId`) n'a qu'un effet ;
- un message invalide part en DLQ.

---

## B5 : `collectedAt` MS3 et `bagCode` (M6, M8)

| Sous-tâche | Fichiers | Agent |
|---|---|---|
| MS3 : `collectedAt` obligatoire en création manuelle, renseigné dans le `DataInitializer` ; refus de qualification sans `collectedAt` (409 `COLLECTED_AT_MISSING`) | `lab-service/.../dto/CreateAnalysisRequest.java`, `config/DataInitializer.java`, `service/AnalysisService.java` | service-fixer |
| MS2 : génération `DL-<année>-<6 chiffres>` (séquence en base, unicité) | `collection-service/.../service/DonationService.java` (+ entité ou séquence) | service-fixer |
| Vérification réelle | `docs/verification/integration/B5-*.txt` | integration-tester |

**Validation fonctionnelle** :
- un prélèvement donne un `bagCode` au format `DL-2026-NNNNNN`, repris à l'identique par MS3 et MS4 ;
- la qualification de l'analyse de démo `DL-2026-000002` crée l'unité dans MS4 (aucun message en DLQ).

---

## B6 : Sécurité et tests (M5, M7)

| Sous-tâche | Fichiers | Agent |
|---|---|---|
| `@PreAuthorize` sur chaque méthode : MS5 `GET /hospitals/{id}` (rôles du contrat : HOSPITAL, STOCK_MANAGER, ADMIN) ; MS2 `GET /campaigns`, `/sites`, `/sites/{id}/slots` | contrôleurs MS2, MS5 | service-fixer |
| Profil de test §13.2 dans MS1, MS2, MS3, MS5 : `application-test.properties` + `support/ServiceIntegrationTest.java` (copié du modèle) ; suppression des `src/test/resources/application.properties` (chemins littéraux) ; une exécution de `clean test` | `src/test/**` des 4 services | service-fixer (un service à la fois) |
| Circuits Feign : `ignore-exceptions` pour les 4xx des appelés, dans `config-repo/application.properties` (**modification autorisée par ce lot**) ; `timelimiter` de 4 s conservé | `config-repo/application.properties` | supervisor |
| Codes d'erreur : `HOSPITAL_NOT_FOUND` / `HOSPITAL_INACTIVE` dans `ErrorCodes` de MS4 ; un seul code 403 par cas dans MS5 (`ACCESS_DENIED` / `FORBIDDEN`), aligné sur le guide §9 (à faire en B6, sinon en B7) | `stock-service/.../exception/ErrorCodes.java`, `transfusion-service/.../exception/**` | service-fixer |
| Tests manquants : MS5 contrôleurs (401/403/200 par endpoint), MS1 test de chargement de la configuration, MS2 tests 403 de propriété | `src/test/**` | service-fixer |

**Validation fonctionnelle** :
- via la Gateway, pour chaque service : sans jeton → 401, mauvais rôle → 403, bon rôle → 200 ;
- `GET /hospitals/1` [donor1] → 403 ;
- une série de refus (401/403/404/409) n'ouvre pas le circuit ; une vraie panne de l'appelé l'ouvre ;
- preuve : `docs/verification/integration/B6-securite.txt`.

---

## B7 : Documentation, mineurs, cosmétiques (M9, m1..m12, c1..c4)

> Découpé le 18/12 : **B7a** = tout ce qui touche le code (**validé**, preuves `B7a-*.txt`) ; **B7b** (**validé** le 19/12, preuves `B7b-*.txt`) = le reste : contrats au format du modèle, guide (403 de rôle sans corps, actuator dans A3 et §10.2), README, PROJECT_STATUS, rapport d'intégration, cosmétiques.

**Décisions prises (17/12, Amin)** :
- (a) `bag.rejected` reçoit un champ **additif** `reasonCategory` (`MEDICAL` | `TECHNICAL`), **version 1 conservée**. MS3 le renseigne ; MS1 : `MEDICAL` → ajournement de `damlink.donor.rejection-deferral-days` jours (180), `TECHNICAL` → aucun ajournement. **Aucun marqueur médical sur le bus.** Contrat (`events.md` §4.5, `donor-service.md` §4) mis à jour avant le code.
- (b) `DELETE /donors/{id}` devient une **désactivation** : statut `INACTIVE`, historique conservé, publication de `donor.eligibility.changed` avec `eligible=false`. Contrat MS1 mis à jour avant le code.

| Sous-tâche | Fichiers | Agent |
|---|---|---|
| Contrats : MS2 complet (modèle), MS1 et MS5 au format du modèle, `events.md` (statut global, historique), `demo-data.md` (MS1, MS5, MS7 alignés : coordonnées, e-mails, statut de donor2) | `docs/contracts/**` | docs-keeper |
| `.properties` en ASCII (m1), réduction des `application.properties` locaux au modèle A2 (m2), URL H2 et console en profil dev (m3), Problem Details A5 dans MS1/MS2/MS5 (m4), relais après commit A7 dans MS2/MS5 (m6), pom MS5 / wrapper MS3 / `.gitattributes` (m11), constante orpheline MS2 (m12) | services MS1, MS2, MS3, MS5 ; `config-repo/lab-service.properties`, `transfusion-service.properties` | service-fixer |
| MS3 doit journaliser (WARN), et non ignorer silencieusement, un `bagCode` déjà connu : vérifier que c'est journalisé pour `donation.collected` (WARN présent dans `AnalysisService.createFromEvent` au 14/12) | `lab-service/.../service/AnalysisService.java`, tests | service-fixer |
| Structure des packages et Lombok hors entités (m5) : **facultatif**, seulement si le temps le permet, un service à la fois | MS2, MS5 | service-fixer |
| Restes de MS6 (m8) selon la décision d'Amin ; README, PROJECT_STATUS, rapport d'intégration, guide A8 `URGENT` (c1, sur accord), `.idea` (m9, consignes seulement) | docs, Gateway | docs-keeper, supervisor |

**Validation fonctionnelle** :
- `grep -nP '[^\x00-\x7F]'` vide sur tous les `.properties` ;
- un JSON invalide renvoie 400 `MALFORMED_JSON` sur chaque service ;
- l'agent auditor ne relève plus aucun M ni m ouvert hors décisions reportées ;
- preuve : `docs/verification/integration/B7-conformite.txt`.

---

## B8 : Scénario §19.3 complet et non-régression

Bases de démo **propres** : nouvelles bases H2 dans `services/<svc>/data/` et bases MySQL/PostgreSQL de démo. Toute réinitialisation est validée par Amin avant suppression.

| Sous-tâche | Agent |
|---|---|
| `clean test` des 10 projets (tableau projet / tests / échecs) | supervisor (délégation possible) |
| Activer `damlink.stock.hospital-verification.enabled=true` dans `config-repo/stock-service.properties` (décision du 14/12, **modification autorisée par ce lot**) | supervisor |
| Scénario §19.3 étapes 1 à 7 via la Gateway, sans contournement, avec RabbitMQ et DLQ vides | integration-tester |
| Réinitialiser ensemble les bases de MS2, MS3, MS4 et MS5 (numérotation des poches et transfusions cohérentes) | supervisor, après accord d'Amin |
| Réinitialiser **ensemble** MS1 et `donor_locations` de MS7 (décision du 17/12) | supervisor, après accord d'Amin |
| Mise à jour de README, PROJECT_STATUS et ETAT-PROJET | docs-keeper |

**Validation fonctionnelle** :
- les 7 étapes sont OK sans appel direct à un port de service ;
- 10 files avec 1 consommateur, DLQ vides ;
- preuve : `docs/verification/integration/B8-scenario.txt`.

---

## G1 : Analyse des branches Git (lecture seule)

Dépôt : `C:\Users\Amine\Desktop\DamLink` (remote `amin-zomita/DamLink`). **AUCUNE suppression, AUCUN push.** Seule commande d'écriture autorisée : `git fetch --all --prune` (elle ne modifie que les références distantes).

| Sous-tâche | Agent |
|---|---|
| Inventaire de toutes les branches locales et distantes et des worktrees : dernier commit, auteur, date, avance/retard sur `origin/develop` et `origin/main` | auditor |
| Branches fusionnées : `git branch -r --merged origin/develop` | auditor |
| Pour chaque branche non fusionnée (une analyse par groupe de branches) : commits absents de develop (`git log origin/develop..<branche>`, `git cherry`), diff résumé (`git diff --stat origin/develop...<branche>`), vérification que le travail n'est pas déjà intégré autrement (commits équivalents ou contenu identique dans la version intégrée) | auditor |
| Classement : **SUPPRIMABLE** / **À ARCHIVER PUIS SUPPRIMER** / **À CONSERVER** / **À INTÉGRER** | supervisor (synthèse) |
| État de `main` (très en retard sur develop) et stratégie de stabilisation | supervisor |
| Structure cible : `main` = versions livrées et taguées, `develop` = intégration, `feature/<msX>-<sujet>` éphémères, tags `infra-v1`, `v1.0`, `archive/<branche>` | supervisor |

**Validation** : rapport `docs/verification/git/RAPPORT-BRANCHES.md` contenant le classement justifié et les **commandes exactes de G2**.

---

## C : Déplacement et publication

> **Méthode décidée par Amin le 20/12** : on préserve les deux historiques par une fusion d'historiques non liés. Elle remplace la recopie en un seul commit et la copie par `robocopy`. La publication précède le déplacement.

### C.1 Publication dans le dépôt GitHub existant (`amin-zomita/DamLink`)

Dans `C:\Users\Amine\Desktop\DamLink` :
1. Sauvegarde zip de la version intégrée ; auteurs des branches relevés et confirmés par Amin.
2. Branche `integration/v1` depuis `origin/develop`, fusion de `integrated/develop` (`--allow-unrelated-histories -X theirs`), retrait des 6 fichiers obsolètes. Contrôle : arbre identique à la version intégrée.
3. Fusion `-s ours` des 5 branches des coéquipiers. Contrôle : aucun fichier changé.
4. `clean test` des 10 projets, puis commit de pilotage.
5. Push sur « push autorisé » d'Amin seulement ; PR vers `develop`, puis `develop` → `main`, fusionnées par Amin avec un commit de fusion (ni squash, ni rebase).
6. Tag annoté `v1.0` sur `origin/main`.

**Jamais de `push --force`, jamais de réécriture de l'historique.**

### C.2 Déplacement vers `C:\Users\Amine\Desktop\DamLink-Platform`

1. `git clone` du dépôt GitHub, branche `develop` ; copie de `keycloak\secrets.local.txt` (ignoré par Git).
2. Aucun chemin absolu vers les anciens dossiers dans les fichiers utiles à l'exécution.
3. `clean test` des 10 projets ; démarrage de l'infrastructure et des 6 services ; étapes 1 et 7 de `DEMO-FINALE.md`.
4. IntelliJ : projets Maven et configurations Run recréés par Amin (Config Server avec `DAMLINK_CONFIG_REPO`).
5. Anciens dossiers conservés jusqu'à G2.

**Validation** :
- `clean test` vert avant publication, puis dans le nouveau dossier ;
- 8 applications UP, 401/200 via la Gateway ;
- preuves : `docs/verification/integration/C-publication.txt` et `C-deplacement.txt`.

---

## G2 : Nettoyage Git

Uniquement après **approbation écrite d'Amin** sur la liste de G1, complétée par `integration/v1` (rapport G1 §7).
1. Pour chaque branche supprimée : tag `archive/<branche>` créé et **poussé AVANT** la suppression.
2. Suppression locale, puis distante.
3. Vérification finale : chaque commit d'une branche supprimée reste atteignable par un tag (`git tag --contains <commit>`).

**Exécuté le 21/12/2026**, avec l'approbation écrite d'Amin (liste du §7, plus `integration/v1` et `docs/lot-c-valide`) :
- 16 tags `archive/<branche>` poussés et contrôlés avant toute suppression ;
- 15 branches distantes et 1 branche locale supprimées (`feature/infra-keycloak` n'existait déjà plus à distance) ;
- worktree `Desktop\DamLink-ms7` supprimé ; les branches locales de `Desktop\DamLink` restent en place, en lecture seule ;
- non-régression : 921 tests, 0 échec ; 8 applications UP.

**Preuve** : `docs/verification/git/G2-EXECUTION.md`.

---

## D : Dockerisation complète (Docker Compose)

> Demandé par Amin le 26/12/2026, branche `feature/docker` créée depuis `develop`. Référence : atelier `Desktop\atelier-docker` (Dockerfile par microservice, `docker build`/`run`, Docker Hub, Docker Compose avec Gateway, Eureka, Config Server, Keycloak et MySQL). Docker Desktop est installé par Amin pendant le lot.

**Périmètre autorisé par ce lot** (dérogation explicite à la règle « ne pas modifier MS4, MS7, `infrastructure/`, `keycloak/` ») :
- **ajout** d'un `Dockerfile` et d'un `.dockerignore` dans chacun des 10 projets Maven, dont MS4, MS7 et `infrastructure/*` ;
- **ajout** dans `config-repo/` du profil Spring `docker` : `application-docker.properties`, `stock-service-docker.properties`, `transfusion-service-docker.properties`, `geo-service-docker.properties` (`config-repo/application.properties` **inchangé**) ;
- **ajout** de `docker-compose.yml`, `.env.example` et du dossier `docker/` (import du realm, init MariaDB, scripts) ;
- `keycloak/` : **inchangé** ; le realm importé dans le conteneur est un export nettoyé du realm natif, rangé dans `docker/keycloak/`.

**Interdits** : aucun changement de code Java, de `pom.xml` ni d'`application*.properties` des services ; le lancement natif reste identique ; aucun secret dans un fichier suivi (fichier `.env` ignoré, modèle `.env.example`).

**Décisions (Amin, 26/12)** : ports hôte minimaux (Gateway 8090, Eureka 8761, Keycloak 8089, console RabbitMQ 15673) et arrêt des services natifs avant `docker compose up` ; PostgreSQL avec cube/earthdistance (pas PostGIS) ; realm `damlink` importé dans le conteneur ; configuration Docker par variables d'environnement et profil `docker`.

**Décisions techniques (supervisor)** :
- image construite **dans** Docker (multi-étapes `maven:3.9-eclipse-temurin-17` → `eclipse-temurin:17-jre-alpine`), utilisateur non-root, `HEALTHCHECK` ; tests hors Docker (`mvnw clean test`) ;
- jetons : `iss` = `http://localhost:8089/realms/damlink` (`KC_HOSTNAME`), clés lues par `jwk-set-uri` interne `http://keycloak:8080/...` ;
- MariaDB 10.11 (comme XAMPP) pour MS4 et MS5, une base par service, utilisateur applicatif `damlink` ;
- réseau `damlink-net` (applications) et réseau interne `damlink-data` (bases, sans port publié) ;
- ordre de démarrage par `depends_on` + santé ; MS5 attend MS4 (`DEMO-FINALE.md`).

| Sous-tâche | Fichiers | Agent |
|---|---|---|
| Dockerfiles, compose, profil `docker`, `.env`, import du realm | voir périmètre | supervisor |
| Revue statique de la dockerisation | lecture seule | auditor |
| Rapport complet du projet | `docs/rapports/RAPPORT-PROJET.md` | docs-keeper |
| Construction des images, démarrage, vérifications, persistance | `docs/verification/integration/D-*.txt` | supervisor, integration-tester |
| Documentation : `docker/README.md`, `CLAUDE.md`, rapport Docker, pilotage | docs | supervisor |

**Validation** :
1. `clean test` vert des 10 projets (921 tests), dont MS4 et MS7 ;
2. `docker compose build` puis `docker compose up -d` depuis un environnement propre (`docker compose down -v`, images DamLink supprimées) : 13 conteneurs `healthy`, 8 applications UP dans Eureka ;
3. via la Gateway : matrice 401/403/200 de B6 pour chaque service ; 10 files RabbitMQ avec consommateur, DLQ vides ;
4. persistance : données de MS2 (H2), MS4 (MariaDB), MS7 (PostgreSQL) et realm Keycloak conservés après `docker compose down` puis `up` ;
5. scénario de `DEMO-FINALE.md` rejoué contre la pile Docker ;
6. preuves : `docs/verification/integration/D-*.txt` (sans jeton ni secret).

