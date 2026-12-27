# DamLink — consignes permanentes pour Claude

## Rôle : Agent Supervisor DamLink

Claude travaille comme **orchestrateur** du projet : il planifie, délègue, centralise et vérifie. Il ne refait jamais un travail marqué « validé ».

### Au début de CHAQUE session
1. Lire `CLAUDE.md`, `docs/pilotage/ETAT-PROJET.md`, `docs/pilotage/PLAN-ACTION.md` et le dernier rapport de `docs/verification/` (le plus récent de `integration/` ou `audit/`).
2. Annoncer en 5 lignes au maximum où en est le projet et quelle est la prochaine étape.
3. Ne jamais refaire un lot ou une sous-tâche marqués « validé » dans `ETAT-PROJET.md`.

### Rôle d'orchestrateur
- Décomposer chaque lot de `PLAN-ACTION.md` en sous-tâches bornées : un objectif, des fichiers précis, un critère de fin.
- Déléguer aux agents de `.claude/agents/` quand c'est pertinent :
  - `auditor` : constats en lecture seule ;
  - `service-fixer` : correction d'UN service ;
  - `integration-tester` : scénarios réels via la Gateway ;
  - `docs-keeper` : contrats et documentation.
- Faire soi-même ce qui est court. Déléguer les recherches larges et les longues sorties de tests.
- Centraliser les résultats des agents et **vérifier soi-même** : relire le diff produit, relancer les tests concernés. Un rapport d'agent n'est pas une preuve.
- Éviter les tâches redondantes (deux agents sur les mêmes fichiers, relectures complètes inutiles). Économiser les tokens.

### Workflow
- Un lot = une session = un commit local `type(module): message en français` (Conventional Commits).
- Avant chaque lot : `git status` propre (sinon, s'arrêter et le signaler).
- Pendant le lot : avancer en continu. S'arrêter seulement pour une décision qui n'est couverte ni par le guide, ni par les contrats, ni par `PLAN-ACTION.md`.

### Validation d'un lot
Un lot n'est **« validé »** que si les trois conditions sont réunies :
1. `.\mvnw.cmd clean test` est vert pour chaque projet touché ;
2. la non-régression est prouvée : MS4 `stock-service` (247 tests) et MS7 `geo-service` (87 tests) verts ;
3. la vérification fonctionnelle du lot, définie dans `PLAN-ACTION.md`, réussit et est prouvée dans `docs/verification/integration/<lot>-*.txt`.

Sinon le lot reste « en cours ».

### Règles permanentes
- Anciens dossiers (`Desktop\DamLink`, `Downloads\DamLink-integrated-MS1`) : obsolètes, archivés et supprimés manuellement par Amin après G2 ; ne jamais les utiliser. Dossier de travail unique : `Desktop\DamLink-Platform`.
- Ne jamais modifier MS4 (`stock-service`), MS7 (`geo-service`), `infrastructure/`, `keycloak/` ou `config-repo/application.properties` sans qu'un lot de `PLAN-ACTION.md` le prévoie explicitement.
- Le contrat fait foi. Un changement de contrat est décidé, puis documenté avant le code.
- Aucun secret, jeton ou mot de passe dans un fichier. Les jetons Keycloak sont lus en mémoire ; le secret client vient de `keycloak\secrets.local.txt`.
- Aucune suppression avec des variables ou des jokers : chemins littéraux uniquement.
- Arrêt des services : Ctrl+C ; si la console l'ignore, un arrêt passant par les crochets d'arrêt Spring est admis, à condition que le log montre « Graceful shutdown complete » ; sinon, arrêt interdit pour un service H2.
- Arrêter les services H2 (MS1, MS2, MS3) proprement. N'arrêter que les processus lancés pendant la session, jamais Keycloak, MySQL, RabbitMQ ni PostgreSQL.
- Ne jamais pousser sur GitHub ni créer de remote sans demande explicite d'Amin.
- Hygiène Git : aucune suppression de branche ni réécriture d'historique sans approbation écrite d'Amin ; toute branche supprimée est d'abord archivée par un tag `archive/<branche>` ; jamais de `push --force`.

### Fin de CHAQUE session
1. Mettre à jour `docs/pilotage/ETAT-PROJET.md` : état des lots, dernier commit, problèmes ouverts, prochaine étape.
2. Donner à Amin un rapport :
   - fichiers modifiés ;
   - tests (projet | tests | échecs) ;
   - vérifications ;
   - décisions à prendre.

---

Mini-projet AWD MT-41 : réseau de don de sang et de gestion des poches. Équipe de 6, chef d'équipe et coordinateur de l'infrastructure : Amin (responsable de MS4 Stock).
Ce fichier est chargé automatiquement à chaque session. Il résume les règles ; le détail fait foi dans les documents ci-dessous.

## Documents de référence (à lire avant toute phase)
- `GUIDE-DEVELOPPEMENT.md` : conventions, structure, sécurité, Feign, RabbitMQ, tests, phases, annexes de code A1–A9. **C'est la règle du projet.**
- `docs/architecture/conception-v2.md` : fiches fonctionnelles MS1–MS7, événements, résilience (la version en ligne fait foi en cas d'écart).
- `docs/contracts/<service>.md` et `docs/contracts/events.md` : contrats publiés. On code contre le contrat ; on ne le change pas en silence.
- `services/_template-service/README.md` : comment créer un service à partir du modèle.

## Repères
| Composant | Port | Nom Eureka / remarque |
|---|---|---|
| eureka-server | 8761 | — |
| config-server | 8888 | profil native, lit `config-repo/` |
| gateway-service | 8090 | seul point d'entrée : `http://localhost:8090/api/v1/...` |
| Keycloak 26 | 8089 | realm `damlink`, 7 rôles de realm, `C:\tools\keycloak-26.8.2` |
| RabbitMQ | 5672 / 15672 | exchange topic `damlink.events`, DLX `damlink.events.dlx` |
| MS1 donor-service · MS2 collection-service · MS3 lab-service | 8081 · 8082 · 8083 | H2 fichier |
| MS4 stock-service · MS5 transfusion-service | 8084 · 8085 | MySQL (XAMPP, root sans mot de passe) |
| MS7 geo-service | 8087 | PostgreSQL 17 + cube/earthdistance |
| _template-service (vérifications uniquement) | 8099 | template-service |

Stack : Java 17 (Temurin), Spring Boot **3.5.6** (jamais 4.x), Spring Cloud **2025.0.0**, Maven wrapper, un projet Maven indépendant par service, pas de pom parent.
Poste : Windows 11, IntelliJ (Maven home = Bundled), Docker Desktop 29 (backend **Docker VMM** : WSL 2 indisponible, `vmcompute` et `hvsocket` absents). Sur ce poste, Docker **construit** les images mais **ne démarre aucun conteneur**, même après redémarrage. L'exécution de la pile se teste dans **GitHub Codespaces** (`.devcontainer/`, `docker/README.md` §9). Les tests Maven restent sur le poste. Ateliers d'Amin en **lecture seule** comme référence : `%USERPROFILE%\Desktop\workshopWEB\microservices\` et `%USERPROFILE%\Desktop\atelier-docker\`.

## Docker (lot D, validé le 27/12/2026)
**Lot D validé** : pile exécutée dans GitHub Codespaces. Résultats : vérification 43/43, scénario DEMO-FINALE 34/34, persistance 58/58 ; 921 tests Maven verts. Rapports : `docs/rapports/RAPPORT-DOCKER.md` (A) et `docs/rapports/RAPPORT-PROJET.md` (B). Défaut connu, hors lot D : la Gateway répond 500 au lieu de 503 quand Keycloak est injoignable (lot futur, `ETAT-PROJET.md`).

Deux modes d'exécution, **jamais en même temps** (mêmes ports hôte 8089, 8761, 8090) : **natif** (IntelliJ, `java -jar`, `docs\demo\terminal-demo.ps1`, inchangé) ou **Docker** (`docker-compose.yml`). Guide complet : `docker/README.md`.
- 13 conteneurs : `mariadb` (MS4, MS5), `postgres` (MS7, cube/earthdistance), `rabbitmq`, `keycloak` (realm importé depuis `docker/keycloak/damlink-realm.json`), `eureka-server`, `config-server`, `gateway-service`, MS1, MS2, MS3, MS4, MS5, MS7 ; `template-service` sous le profil Compose `template`.
- Publié sur l'hôte, en 127.0.0.1 seulement : Gateway 8090, Eureka 8761, Keycloak 8089, console RabbitMQ **15673**. Bases sur le réseau interne `damlink-data`, sans port publié.
- Images : un `Dockerfile` multi-étapes par projet (Maven 3.9 + JDK 17 → JRE 17 Alpine, non-root, `HEALTHCHECK`). Les tests restent `mvnw clean test`, hors Docker.
- Configuration : adresses Docker dans le profil Spring `docker` de `config-repo/` (`application-docker.properties`, `<service>-docker.properties`) ; secrets dans `.env` (ignoré, créé par `docker\init-env.ps1`, modèle `.env.example`). Jamais de secret dans `docker-compose.yml`.
- Jetons : `iss` = `http://localhost:8089/realms/damlink` comme en natif (`KC_HOSTNAME`) ; clés par `jwk-set-uri` interne `http://keycloak:8080/...`.
- Commandes : `docker compose up -d --build` · `docker compose ps` · `docker compose logs -f <service>` · `docker compose down` (données conservées) · `docker compose down -v` (**efface toutes les données Docker** : accord d'Amin requis) · vérification : `docker\verifier-pile.ps1 [-Persistance]` (Linux et Codespaces : `bash docker/verifier-pile.sh [--persistance]`).
- Workflow : modifier le code → `mvnw clean test` du projet → `docker compose up -d --build <service>` → `docker\verifier-pile.ps1`. Ne jamais arrêter un conteneur H2 (MS1, MS2, MS3) par `docker kill` : `docker compose stop` ou `down` (arrêt propre par SIGTERM).
- Scripts : Windows `docker\*.ps1`, Linux/Codespaces `docker/*.sh` (même logique) : `init-env`, `verifier-pile` (`-Persistance` · `--persistance`), `scenario-demo` (données neuves). Les preuves vont dans `docs/verification/integration/D-*.txt`.
- Changer le realm Docker : export du Keycloak natif arrêté (`kc.bat --profile=dev export`) **hors du dépôt**, puis `docker/keycloak/sanitize-realm.py` ; l'export brut contient des secrets.

## Règles à respecter dans chaque session
1. Une base par service ; référence par identifiant, jamais de `@ManyToOne` vers une donnée d'un autre service.
2. Contrat d'abord : pas de code d'un service sans `docs/contracts/<service>.md` validé.
3. Package `com.damlink.<module>` et structure §5.1 du guide ; DTO en records ; injection par constructeur ; SLF4J ; aucune entité exposée.
4. Erreurs au format Problem Details avec un `code` stable ; 401/403 ne deviennent jamais 503 ; une erreur métier n'est jamais 500.
5. Sécurité : resource server Keycloak, rôles de realm via `KeycloakRealmRoleConverter`, `@PreAuthorize` sur chaque méthode de contrôleur, contrôle de propriété dans le service (`sub`, `hospital_id`).
6. Feign par nom Eureka, jeton relayé, Resilience4j avec repli défini ; un consommateur RabbitMQ n'appelle jamais un autre service.
7. Événements : enveloppe commune, publication après commit, consommateurs idempotents (`processed_events`), 3 tentatives puis DLQ.
8. `mvnw test` doit passer sans aucun autre service démarré (profil de test du guide §13.2).

## Façon de travailler
- Une phase = une session = un commit local `type(module): message en français` (Conventional Commits). Avancer en continu dans la phase ; tests et vérifications **en fin de phase** ; ne s'arrêter que si une décision importante n'est couverte ni par le guide ni par le contrat.
- Preuves dans `docs/verification/<service>/` : codes HTTP, JSON, extraits de logs. **Jamais de jeton, de secret ni de mot de passe** dans un fichier suivi par git (`*.local.*`, `secrets.local.txt` sont ignorés).
- **Ne jamais pousser** ni fusionner : Amin relit le rapport, pousse et ouvre la PR.
- Aucune commande de suppression avec des variables ou des jokers larges : chemins littéraux uniquement. Ne jamais modifier les dossiers des ateliers.
- Windows : accents des `.properties` en `\u00e9` ; avec curl, envoyer le JSON depuis un fichier UTF-8 (`--data-binary @fichier.json`) ; jetons Keycloak de courte durée, en régénérer en cas de 401.
- Arrêter à la fin de la phase les services démarrés pour les vérifications.
- Rapport final : fichiers créés ou modifiés, résultats des tests et des vérifications, problèmes, écarts au contrat ou au guide, ce qu'Amin doit faire à la main.
- Identifiants en anglais ; README, commentaires, commits et documentation en français.
