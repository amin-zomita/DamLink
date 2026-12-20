# DamLink — Guide de développement des microservices

> Version 1.0 — 08/12/2026 — validée par le chef d'équipe ; à présenter à l'équipe.
> v1.4 — 19/12/2026 — lot B8 : vérification de l'hôpital activée, tri inconnu en 400, déroulé de la démonstration dans `docs/DEMO-FINALE.md`.
> v1.3 — 18/12/2026 — guide aligné sur le code intégré (lots B1 à B7b) : restes de MS6 retirés, MS7 sur PostgreSQL + `cube` / `earthdistance`, norme commune des erreurs 401 / 403, relais des 4xx par les replis Feign, Actuator réservé à `ADMIN` sauf `health` et `info`, arrêt des services (voir l'historique en fin de document).
> v1.2 — 09/12/2026 — MS6 `quality-service` retiré du périmètre : 3 appels synchrones, 8 événements, scénario final sans MS6.
> v1.1 — 09/12/2026 — profil de test, annexes alignées sur le modèle `services/_template-service`, délais Eureka de développement, arrêt propre des services H2 (voir l'historique en fin de document).
> Référence fonctionnelle : document « DamLink — Conception des microservices » (fiches MS1 à MS7, événements, résilience).
> Ce guide reprend la méthode, les conventions et l'architecture des ateliers AWD (Workshops 1 à 6) et les applique au mini-projet.

Chaque membre doit pouvoir développer son microservice **seul**, en suivant ce guide, et obtenir un service qui s'intègre sans retouche avec ceux des autres. Si une règle de ce guide ne convient pas à votre cas, on en discute en équipe et on met à jour le guide : on ne la contourne pas en silence.

---

## Sommaire

1. [Règles d'or](#1-règles-dor)
2. [Architecture et répartition](#2-architecture-et-répartition)
3. [Environnement de travail](#3-environnement-de-travail)
4. [Organisation du dépôt Git](#4-organisation-du-dépôt-git)
5. [Structure d'un microservice](#5-structure-dun-microservice)
6. [Conventions de code et d'API](#6-conventions-de-code-et-dapi)
7. [Configuration : properties, Config Server, Eureka, Actuator](#7-configuration)
8. [Persistance des données](#8-persistance-des-données)
9. [Gestion des erreurs](#9-gestion-des-erreurs)
10. [Sécurité avec Keycloak](#10-sécurité-avec-keycloak)
11. [Communication synchrone : OpenFeign + Resilience4j](#11-communication-synchrone)
12. [Communication asynchrone : RabbitMQ](#12-communication-asynchrone)
13. [Tests](#13-tests)
14. [Documentation et preuves](#14-documentation-et-preuves)
15. [Méthode de travail : les phases d'un microservice](#15-méthode-de-travail)
16. [Travailler avec Claude dans IntelliJ](#16-travailler-avec-claude-dans-intellij)
17. [Workflow Git et revue](#17-workflow-git-et-revue)
18. [Définition de « terminé »](#18-définition-de--terminé-)
19. [Démarrage de l'ensemble](#19-démarrage-de-lensemble)
20. [Annexes : modèles de code](#20-annexes--modèles-de-code)

---

## 1. Règles d'or

1. **Une base par service.** Personne ne lit ni n'écrit dans la base d'un autre service. On passe par son API (Feign) ou on réagit à ses événements (RabbitMQ).
2. **Référence par identifiant.** Jamais de `@ManyToOne` vers une donnée d'un autre service : on stocke son `id` (ou son code métier) et on vérifie par un appel si c'est nécessaire (atelier 1).
3. **Contrat d'abord.** Avant d'écrire du code, chaque responsable publie le contrat de son service : endpoints, DTO, codes HTTP, événements produits et consommés (`docs/contracts/`). Les autres codent contre ce contrat.
4. **Synchrone seulement si on ne peut pas continuer sans la réponse.** Tout ce qui est la conséquence d'un fait déjà accompli passe par un événement (conception, section 5).
5. **Un consommateur d'événement ne fait jamais d'appel Feign.** Il n'a pas de jeton utilisateur, et un message doit pouvoir être traité même si les autres services sont arrêtés. L'événement transporte les données nécessaires.
6. **Tout passe par la Gateway.** Le front et Postman n'appellent que `http://localhost:8090/api/v1/...`. Les ports directs servent uniquement au débogage.
7. **401 et 403 ne deviennent jamais 503**, et une erreur métier n'est jamais une 500 (ateliers 4 et 6).
8. **Pas de secret dans Git** : mots de passe, secrets clients et jetons restent dans des fichiers `*.local.*` ignorés.
9. **Tests verts avant chaque commit poussé.** Un `mvn test` rouge ne part pas sur GitHub.
10. **On documente ce qu'on prouve** : chaque règle métier importante a un test et une trace de vérification (`docs/verification/`).

---

## 2. Architecture et répartition

### 2.1 Composants

| # | Service | Responsable | Base | Port | Nom Eureka | Préfixes routés par la Gateway |
|---|---|---|---|---|---|---|
| MS1 | `donor-service` — Donneurs | Ismail Hajali | H2 (fichier) | 8081 | DONOR-SERVICE | `/api/v1/donors/**` |
| MS2 | `collection-service` — Collectes | Nidhal Gouader | H2 (fichier) | 8082 | COLLECTION-SERVICE | `/api/v1/campaigns/**`, `/api/v1/sites/**`, `/api/v1/slots/**`, `/api/v1/appointments/**`, `/api/v1/donations/**` |
| MS3 | `lab-service` — Laboratoire | Mohamed Nasri | H2 (fichier) | 8083 | LAB-SERVICE | `/api/v1/analyses/**` |
| MS4 | `stock-service` — Stock | Amin (chef d'équipe) | MySQL `damlink_stock` | 8084 | STOCK-SERVICE | `/api/v1/units/**`, `/api/v1/orders/**`, `/api/v1/centers/**` |
| MS5 | `transfusion-service` — Transfusion | Anis Bouattay | MySQL `damlink_transfusion` | 8085 | TRANSFUSION-SERVICE | `/api/v1/hospitals/**`, `/api/v1/patients/**`, `/api/v1/transfusions/**` |
| MS7 | `geo-service` — Géo-urgence (commun) | _équipe, coordinateur à désigner_ | PostgreSQL 17 `damlink_geo` + extensions `cube` / `earthdistance` | 8087 | GEO-SERVICE | `/api/v1/geo/**` |

Soit 6 microservices (ports 8081 à 8085 et 8087). La Gateway a 7 routes : une par microservice, plus `/api/v1/template/**` vers le modèle `template-service` (8099, vérifications uniquement). Un préfixe appartient à un seul service.

| Infrastructure | Port | Rôle |
|---|---|---|
| `eureka-server` | 8761 | Annuaire |
| `config-server` | 8888 | Paramètres métier centralisés (`config-repo/`) |
| `gateway-service` | 8090 | Point d'entrée unique, routage `lb://`, validation JWT |
| Keycloak 26 | 8089 | Realm `damlink`, 7 rôles |
| RabbitMQ | 5672 / 15672 | Exchange `damlink.events` |
| Front Angular `damlink-web` | 4200 | Interface des 7 rôles (à faire) |

Les ports 8080 (souvent occupé) et 8180 de la première conception sont remplacés par 8090 et 8089, comme dans les ateliers.

### 2.2 Responsabilités transverses

| Sujet | Responsable | Livrable |
|---|---|---|
| Infrastructure (Eureka, Config Server, Gateway, script Keycloak, exchange RabbitMQ) | coordinateur infra : Amin | Disponible **avant** la phase 2 des services |
| Modèle de service `services/_template-service` | coordinateur infra | Point de départ de chaque service |
| Catalogue des événements `docs/contracts/events.md` | chaque producteur pour ses événements, relu par le chef d'équipe | Avant la phase 5 |
| MS7 Géo-urgence (commun) | toute l'équipe, un coordinateur | Développé après les services individuels |
| Front Angular | chaque membre code les écrans des rôles de son service ; un membre assemble le squelette (routing, login Keycloak, intercepteur JWT) | Après la phase 7 |

---

## 3. Environnement de travail

| Outil | Version | Remarque |
|---|---|---|
| JDK | Temurin 17 | Tous les services |
| Maven | 3.9.x via le wrapper `mvnw` | Dans IntelliJ : Settings → Build Tools → Maven → *Maven home* = **Bundled (Maven 3)** (sinon erreur Guice `ArtifactHandlerManager`) |
| Spring Boot | **3.5.6** | Ne pas accepter la 4.x proposée par Spring Initializr : générer, puis corriger le `pom.xml` |
| Spring Cloud | **2025.0.0** | BOM dans `dependencyManagement` |
| IntelliJ IDEA | récent, un projet = une fenêtre | Configurations Run nommées `<service> :<port>` |
| MySQL | XAMPP | Bases `damlink_stock`, `damlink_transfusion` |
| PostgreSQL | 17, extensions `cube` et `earthdistance` | Pour MS7 ; les extensions sont créées par le script `db/geo-indexes.sql` du service. PostGIS était prévu, puis écarté : installation impossible sur le poste |
| RabbitMQ | 4.4.x + Erlang 28 | Plugin `rabbitmq_management` activé |
| Keycloak | 26.x, `start-dev --http-port=8089` | Fonctionne avec Java 17 |
| Node.js + Angular CLI | Node 22/24, Angular 20+ | Front |
| Postman | récent | Collections partagées dans `docs/postman/` |
| Docker | facultatif au début | Docker Compose prévu pour la démonstration finale (décision en attente) |

Chaque membre n'installe que ce dont son service a besoin, plus RabbitMQ et Keycloak, qui servent à tout le monde.

---

## 4. Organisation du dépôt Git

Un seul dépôt : **`amin-zomita/DamLink`**. Chaque service reste un **projet Maven indépendant** (son propre `pom.xml`, son wrapper, sa fenêtre IntelliJ), comme dans les ateliers. Il n'y a pas de pom parent commun : un service doit pouvoir être construit et lancé seul.

```text
DamLink/
├── README.md                     # vue d'ensemble, ports, ordre de démarrage
├── GUIDE-DEVELOPPEMENT.md        # ce guide
├── CLAUDE.md                     # consignes permanentes des sessions Claude
├── PROJECT_STATUS.md             # état d'avancement
├── .claude/agents/               # agents spécialisés (audit, correction, tests, documentation)
├── infrastructure/
│   ├── eureka-server/
│   ├── config-server/
│   └── gateway-service/
├── config-repo/                  # fichiers servis par le Config Server
│   ├── application.properties    # valeurs communes à tous les services
│   ├── donor-service.properties
│   └── ...
├── services/
│   ├── _template-service/        # modèle à copier (ne pas lancer en production)
│   ├── donor-service/
│   ├── collection-service/
│   ├── lab-service/
│   ├── stock-service/
│   ├── transfusion-service/
│   └── geo-service/
├── keycloak/
│   ├── start-keycloak.cmd
│   ├── setup-realm.cmd           # realm damlink, rôles, clients, utilisateurs de démo
│   ├── *.json                    # scope, mapper hospital_id et profil utilisateur lus par le script
│   └── README.md
├── frontend/
│   └── damlink-web/              # à faire (dossier vide)
└── docs/
    ├── contracts/
    │   ├── _modele-contrat.md    # modèle de contrat
    │   ├── <service>.md          # contrat REST de chaque service
    │   ├── events.md             # catalogue des événements
    │   └── demo-data.md          # données de démonstration communes
    ├── pilotage/                 # ETAT-PROJET.md (lots, décisions) et PLAN-ACTION.md
    ├── postman/                  # collections et environnement (sans secrets)
    ├── verification/             # preuves : codes HTTP, réponses JSON, extraits de logs
    │   ├── <service>/            # preuves d'un service
    │   ├── infrastructure/       # phases I-0 à I-5
    │   ├── audit/                # audit de la phase A
    │   └── integration/          # preuves des lots d'intégration (<lot>-*.txt)
    └── architecture/             # conception et infrastructure
```

Un `docker-compose.yml` à la racine est à faire (décision en attente, §3).

`.gitignore` racine : `target/`, `.idea/`, `*.iml`, `node_modules/`, `dist/`, `*.local.*`, `secrets*.txt`, `.env`, `data/` (fichiers H2), `HELP.md`, `*.log`, `logs/`.

---

## 5. Structure d'un microservice

### 5.1 Packages

Package racine : `com.damlink.<module>` (`donor`, `collection`, `lab`, `stock`, `transfusion`, `geo`).

```text
com.damlink.stock
├── StockServiceApplication.java
├── config/          # SecurityConfig, RabbitMQConfig, OpenApiConfig, FeignConfig, propriétés @ConfigurationProperties
├── controller/      # @RestController : HTTP seulement, aucune règle métier
├── service/         # règles métier, transactions (@Transactional)
├── repository/      # Spring Data (JpaRepository)
├── domain/          # entités et enums métier
├── dto/             # records Request / Response exposés par l'API
├── mapper/          # conversion entité <-> DTO (classes statiques ou MapStruct)
├── client/          # interfaces Feign + client/dto (copie locale des DTO distants)
├── messaging/
│   ├── event/       # records des événements (enveloppe + payloads)
│   ├── EventPublisher.java
│   └── consumer/    # un @RabbitListener par événement consommé
├── exception/       # exceptions métier + GlobalExceptionHandler
└── security/        # KeycloakRealmRoleConverter, CurrentUser, FeignAuthInterceptor
```

### 5.2 Responsabilités des couches

| Couche | Fait | Ne fait pas |
|---|---|---|
| Controller | Valide l'entrée (`@Valid`), applique `@PreAuthorize`, appelle le service, renvoie le bon code HTTP | Accéder au repository, contenir des `if` métier |
| Service | Règles métier, transactions, appels Feign, publication d'événements | Construire des `ResponseEntity` |
| Repository | Requêtes | Logique métier |
| Consumer | Désérialise, vérifie l'idempotence, délègue au service | Appeler un autre service en Feign |
| Mapper | Conversion entité ↔ DTO | Accès à la base |

---

## 6. Conventions de code et d'API

### 6.1 Code

- Identifiants (classes, méthodes, champs, endpoints, JSON) **en anglais** ; README, commentaires, messages de commit et documentation **en français**.
- Classes : `PascalCase` (`HospitalOrder`). Méthodes et champs : `camelCase`. Constantes et valeurs d'enum : `UPPER_SNAKE_CASE` (`IN_QUARANTINE`).
- DTO = **records Java** : `CreateOrderRequest`, `OrderResponse`, `OrderStatusUpdateRequest`. Une entité n'est jamais renvoyée par un contrôleur.
- Injection **par constructeur** (champs `final`), pas de `@Autowired` sur un champ.
- Logs avec SLF4J (`private static final Logger log = LoggerFactory.getLogger(...)`), jamais `System.out.println`.
- Pas de `catch (Exception e)` muet ; une exception attrapée est soit transformée, soit journalisée avec son contexte.
- Lombok autorisé uniquement pour les entités (`@Getter`, `@Setter`, `@NoArgsConstructor`) ; pas de `@Data` sur une entité JPA.

### 6.2 API REST

| Règle | Exemple |
|---|---|
| Préfixe versionné dans le contrôleur | `@RequestMapping("/api/v1/orders")` |
| Ressources au pluriel, en minuscules, mots séparés par `-` | `/api/v1/appointments/me` |
| Ressource de l'utilisateur connecté | `/me` (jamais un `id` passé par le client pour « soi-même ») |
| Changement d'état | `PATCH /{id}/status` avec `{ "status": "CONFIRMED", "reason": "..." }` |
| Création | `201 Created` + en-tête `Location` + corps |
| Suppression | `204 No Content` |
| Filtres | paramètres de requête : `?status=AVAILABLE&bloodGroup=O_NEG` |
| Pagination des listes longues | `?page=0&size=20&sort=createdAt,desc` (`Pageable`) |
| Dates | ISO-8601 : `LocalDate` (`2026-12-08`), instants en UTC (`Instant`, `2026-12-08T09:15:00Z`) |
| Groupes sanguins | enum `BloodGroup` : `A_POS, A_NEG, B_POS, B_NEG, AB_POS, AB_NEG, O_POS, O_NEG` (identique dans tous les services) |
| Identifiants | `Long` en JPA ; code métier lisible en plus si utile (code de poche `DL-AAAA-NNNNNN`, par exemple `DL-2026-000042`) |

### 6.3 Codes HTTP

| Code | Quand |
|---|---|
| 200 / 201 / 204 | Succès |
| 400 | Entrée invalide (Bean Validation, JSON mal formé) |
| 401 | Jeton absent, expiré ou invalide : réponse de Spring Security, sans corps |
| 403 | Rôle insuffisant (réponse de Spring Security, **sans corps**) **ou** ressource qui n'appartient pas à l'utilisateur (Problem Details avec un `code`, voir §9) |
| 404 | Ressource inexistante |
| 409 | Règle métier violée (créneau complet, transition interdite, doublon, stock insuffisant) |
| 503 | Service appelé injoignable et pas de repli possible |

Les enums partagées (`BloodGroup`, types de produits) sont **recopiées** dans chaque service qui en a besoin, à l'identique. Pas de bibliothèque commune : elle couplerait les déploiements.

---

## 7. Configuration

### 7.1 `application.properties` local (dans chaque service)

Il ne contient que ce qui permet de démarrer et de trouver le Config Server. Modèle complet en annexe A2.

### 7.2 Config Server

- `infrastructure/config-server` lit le dossier `config-repo/` (profil `native`).
- `config-repo/application.properties` : valeurs communes (Eureka, Actuator, RabbitMQ, issuer Keycloak).
- `config-repo/<service>.properties` : **paramètres métier** du service, préfixés `damlink.<module>.*` et lus avec `@ConfigurationProperties`.

| Service | Paramètres (valeurs de `config-repo/`) |
|---|---|
| donor-service | `damlink.donor.min-days-between-donations=56` ; `damlink.donor.rejection-deferral-days=180` |
| collection-service | aucun |
| lab-service | `damlink.lab.red-cells-shelf-life-days=42` (doit rester égal à `damlink.stock.shelf-life-days.RED_CELLS`) |
| stock-service | `damlink.stock.critical-threshold.<GROUPE>` (`O_POS=20`, `O_NEG=10`, `A_POS=15`, `A_NEG=5`, `B_POS=10`, `B_NEG=3`, `AB_POS=5`, `AB_NEG=2`) ; `damlink.stock.expiry-check-cron=0 0 * * * *` ; `damlink.stock.default-center-id=1` ; `damlink.stock.shelf-life-days.<TYPE>` (`RED_CELLS=42`, `PLASMA=365`, `PLATELETS=5`) ; `damlink.stock.hospital-verification.enabled=true` |
| transfusion-service | aucun |
| geo-service | `damlink.geo.default-radius-km=10` ; `damlink.geo.max-radius-km=100` ; `damlink.geo.max-recipients=50` |

Réglages techniques hors `config-repo/` : `damlink.donor.eligibility-refresh.initial-delay=PT1M` et `fixed-delay=PT1H` (`application.properties` de donor-service), `damlink.stock.scheduling.enabled` (`false` dans le profil de test de stock-service seulement).

Import côté service : `spring.config.import=optional:configserver:http://localhost:8888`. Le `optional:` permet de démarrer (avec des valeurs par défaut) si le Config Server est arrêté.

### 7.3 Eureka et Actuator (identique partout)

- `eureka.client.service-url.defaultZone=http://localhost:8761/eureka/`
- `eureka.client.healthcheck.enabled=true` : le vrai état de santé est publié dans Eureka (atelier 2).
- `management.endpoints.web.exposure.include=health,info,metrics`, `management.endpoint.health.show-details=always`. La Gateway expose en plus `gateway`, en lecture seule (`management.endpoint.gateway.access=read-only`).
- **Accès à Actuator** : `/actuator/health` (et ses sous-chemins) et `/actuator/info` sont publics ; tout le reste de `/actuator/**` exige le rôle `ADMIN`. La règle est la même dans les 6 services, le modèle et la Gateway (annexe A3) : `/actuator/metrics` et, sur la Gateway, `/actuator/gateway/routes` répondent 401 sans jeton, 403 avec un autre rôle et 200 avec un jeton `ADMIN`.
- `info.app.name`, `info.app.description`, `info.app.owner` renseignés (dans les `.properties`, écrire les accents sous la forme `\u00e9` pour é, `\u00f4` pour ô, etc.).
- **Délais de découverte (valeurs de développement)**. Par défaut, un service qui vient de démarrer reste injoignable par la Gateway pendant environ 30 s (503, constaté en I-4) : le serveur Eureka ne rafraîchit son cache de réponses que toutes les 30 s, le client Eureka relit le registre toutes les 30 s et le cache du LoadBalancer garde la liste des instances 35 s. En développement, on réduit ces délais :
  - `config-repo/application.properties` (tous les services) : `eureka.instance.lease-renewal-interval-in-seconds=5` et `eureka.client.registry-fetch-interval-seconds=5` ;
  - `gateway-service/application.properties` : `eureka.client.registry-fetch-interval-seconds=5` et `spring.cloud.loadbalancer.cache.ttl=5s` (nom vérifié dans les métadonnées de Spring Cloud 2025.0.0) ;
  - `eureka-server/application.properties` : `eureka.server.use-read-only-response-cache=false` (sans lui, les réglages précédents ne suffisent pas : 19,8 s mesurées en I-5, contre 1,5 s avec).

  Résultat mesuré en I-5 : voir `docs/verification/infrastructure/I-5-decouverte.txt`. Ne pas reprendre ces valeurs en production (trafic de renouvellement multiplié par 6). Ne pas les redéfinir dans le `application.properties` local d'un service.

### 7.4 Fichiers `.properties` écrits par un outil

Un fichier `.properties` écrit par un outil (Claude, script, éditeur mal configuré) doit être vérifié : **aucun caractère non ASCII** (`grep -nP '[^\x00-\x7F]' src/main/resources/*.properties src/test/resources/*.properties` ne doit rien afficher), accents en `\uXXXX`.

---

## 8. Persistance des données

| Base | Services | Règles |
|---|---|---|
| H2 | MS1, MS2, MS3 | Mode **fichier** (`jdbc:h2:file:./data/<service>;MODE=MySQL;DB_CLOSE_ON_EXIT=TRUE`) pour garder les données entre deux démarrages ; console H2 sur `/h2-console` en profil `dev` uniquement |
| MySQL | MS4, MS5 | Une base par service ; `spring.jpa.hibernate.ddl-auto=update` en développement ; utilisateur `root` sans mot de passe sur XAMPP, valeur surchargée par `application.local.properties` si besoin |
| PostgreSQL 17 | MS7 | Base `damlink_geo` ; extensions `cube` et `earthdistance` ; position en deux colonnes `latitude` et `longitude`, sans Hibernate Spatial ; extensions, index GiST sur `ll_to_earth(latitude, longitude)` et index unique partiel créés au démarrage par `db/geo-indexes.sql` ; mot de passe lu dans la variable d'environnement `DAMLINK_GEO_DB_PASSWORD` |

> **Services H2 : arrêt propre et dossier de lancement.** Lancer un service H2 (MS1, MS2, MS3) par `java -jar` et l'arrêter par Ctrl+C, avec « Graceful shutdown complete » dans le log (méthode complète au §19.4), jamais par kill du processus : H2 peut perdre les dernières écritures (lignes disparues constatées en I-4 après un arrêt brutal). `DB_CLOSE_ON_EXIT=TRUE` (valeur par défaut de H2, écrite explicitement dans l'URL) ferme la base à l'arrêt de la JVM. Lancer le service depuis son propre dossier (*Working directory* de la configuration Run IntelliJ = `$MODULE_WORKING_DIR$`, ou `java -jar target\...` lancé dans `services/<service>`) pour que `./data` désigne toujours le même dossier : sinon une base vide est créée ailleurs et les données semblent perdues.

Règles communes :

- **Données de démonstration** : un `DataInitializer` (`CommandLineRunner`, profil `dev`) qui n'insère que si la table est vide. Les identifiants de démonstration sont alignés entre services et listés dans `docs/contracts/demo-data.md` (par exemple, le donneur 1 correspond à l'utilisateur Keycloak `donor1`).
- **Concurrence** : `@Version` sur toute entité modifiée en parallèle (unités de stock, commandes, créneaux). `OptimisticLockingFailureException` → 409.
- **Lien avec Keycloak** : une donnée qui appartient à un utilisateur stocke son `keycloakUserId` (claim `sub` du jeton). Un hôpital est identifié par le claim `hospital_id` (attribut utilisateur Keycloak).
- **Idempotence des consommateurs** : table `processed_events(event_id PK, type, processed_at)`.

---

## 9. Gestion des erreurs

Toutes les erreurs produites par l'application sortent au format **Problem Details (RFC 9457)** (seuls le 401 sans jeton valide et le 403 de rôle, produits par Spring Security, n'ont pas de corps : voir plus bas), avec `spring.mvc.problemdetails.enabled=true` et un `GlobalExceptionHandler` (annexe A5) :

```json
{
  "type": "https://damlink/errors/business-rule",
  "title": "Règle métier violée",
  "status": 409,
  "detail": "Le créneau 2026-12-10 09:00 est complet",
  "instance": "/api/v1/appointments",
  "code": "SLOT_FULL"
}
```

Exceptions communes, à recopier dans `exception/` :

| Exception | Code HTTP |
|---|---|
| `ResourceNotFoundException` | 404 |
| `BusinessRuleException(code, message)` | 409 |
| `ForbiddenOperationException` | 403 (refus de propriété), `code` `FORBIDDEN` par défaut ou plus précis (tableau ci-dessous) |
| `RemoteServiceUnavailableException` | 503, `code` `REMOTE_UNAVAILABLE` |
| `RemoteAccessDeniedException` | 401 / 403 de l'appelé, statut relayé, `code` `REMOTE_ACCESS_DENIED` |
| `RemoteRequestRejectedException(status, code, message)` | autre 4xx de l'appelé, statut et `code` relayés (§11.2) ; à recopier de `stock-service` |
| `MethodArgumentNotValidException` (Spring) | 400, `code` `VALIDATION_ERROR`, propriété `errors` = liste `{field, message}` |
| Tri (`sort`) sur une propriété hors de la liste du contrat | 400, `code` `VALIDATION_ERROR`, `errors` sur `sort` ; contrôlé avant la requête, jamais 500 |
| `HttpMessageNotReadableException` (Spring) | 400, `code` `MALFORMED_JSON` (corps absent ou JSON mal formé) |

`code` est une constante stable (`SLOT_FULL`, `INVALID_STATUS_TRANSITION`, `UNIT_ALREADY_RESERVED`) que le front utilise pour afficher un message.

**Norme commune des refus d'accès** (6 services) :

| Cas | Réponse | Corps |
|---|---|---|
| Jeton absent, expiré ou invalide | 401, Spring Security | aucun |
| Refus de **rôle** (`@PreAuthorize` ou règle d'URL) | 403, Spring Security | aucun |
| Refus de **propriété** (contrôle dans le service) | 403, `GlobalExceptionHandler` | Problem Details avec un `code` stable |

Codes renvoyés pour un refus de propriété :

| Service | `code` |
|---|---|
| MS1 | `DONOR_NOT_OWNED` (éligibilité d'un autre donneur) |
| MS2 | `FORBIDDEN` (rendez-vous d'un autre donneur, ou donneur qui demande autre chose que l'annulation) |
| MS4 | `FORBIDDEN` (commande ou unité d'un autre hôpital, hôpital qui demande autre chose que l'annulation) ; `HOSPITAL_CLAIM_MISSING` (jeton `HOSPITAL` sans claim `hospital_id` exploitable) |
| MS5 | `FORBIDDEN` (hôpital, patient ou transfusion d'un autre établissement) ; `HOSPITAL_CLAIM_MISSING` |
| MS3, MS7 | aucun refus de propriété aujourd'hui |

Un `GlobalExceptionHandler` n'attrape jamais `AccessDeniedException` et n'a pas de gestionnaire générique (`Exception`, `RuntimeException`) qui l'attraperait : le refus de rôle deviendrait une 500.

---

## 10. Sécurité avec Keycloak

### 10.1 Realm `damlink`

Le script `keycloak/setup-realm.cmd`, rejouable, crée :

- **7 rôles de realm** : `DONOR`, `COLLECTION_AGENT`, `LAB_TECHNICIAN`, `STOCK_MANAGER`, `HOSPITAL`, `QUALITY_AGENT`, `ADMIN`. Ce sont des rôles **de realm** (et non de client comme dans l'atelier 6), car ils sont partagés par tous les services. `QUALITY_AGENT` (utilisateur `quality1`) sert à la traçabilité : `GET /transfusions/units/{code}/trace` (MS5) et `GET /appointments/{id}` (MS2).
- **Clients** :
  - `damlink-web` : public, Standard flow + PKCE, pour Angular ;
  - `damlink-postman` : confidentiel, Direct access grants, pour les tests (développement seulement) ;
  - `damlink-gateway` : confidentiel, Service accounts, pour les tests Client Credentials.
- **Mapper** : attribut utilisateur `hospitalId` → claim `hospital_id` dans le jeton.
- **Utilisateurs de démonstration**, un par rôle : `donor1`, `donor2`, `agent1`, `lab1`, `stock1`, `hospital1` (`hospitalId=1`), `hospital2`, `quality1`, `admin1`. Les mots de passe sont dans `keycloak/README.md` et marqués « démo uniquement ».
- **Mauvais mot de passe** sur le endpoint de jeton : Keycloak répond **400** `{"error":"invalid_grant"}` (RFC 6749 §5.2), et non 401. C'est le comportement attendu ; le 401 est réservé aux appels d'API sans jeton valide.
- Collection Postman des vérifications de l'infrastructure (jetons des 9 utilisateurs, routes Gateway) : `docs/postman/infrastructure.postman_collection.json`.

### 10.2 Chaque microservice est un *resource server*

- Dépendances : `spring-boot-starter-security`, `spring-boot-starter-oauth2-resource-server` ; `spring-security-test` en test.
- `spring.security.oauth2.resourceserver.jwt.issuer-uri=http://localhost:8089/realms/damlink`
- `SecurityConfig` (annexe A3) :
  - sessions STATELESS, CSRF désactivé ;
  - `/actuator/health`, `/actuator/info`, `/v3/api-docs/**` et `/swagger-ui/**` permis ;
  - le reste de `/actuator/**` réservé au rôle `ADMIN` ;
  - tout le reste authentifié.
- `KeycloakRealmRoleConverter` : `realm_access.roles` → `ROLE_DONOR`, etc. Sans lui, `hasRole` ne fonctionne pas (atelier 6).
- Autorisation **sur chaque méthode de contrôleur** : `@PreAuthorize("hasRole('STOCK_MANAGER')")`. Un refus de rôle donne un 403 sans corps (§9).
- **Propriété des données**, dans le service et pas dans le contrôleur : un `DONOR` ne voit que ses rendez-vous, un `HOSPITAL` que les commandes de son `hospital_id`. Sinon, `ForbiddenOperationException` → 403 au format Problem Details, avec les codes du §9. Le helper `CurrentUser` (annexe A3) lit `sub`, `hospital_id` et les rôles.

### 10.3 La Gateway

La Gateway valide le jeton (première barrière), puis le relaie au service, qui le revalide (défense en profondeur). Elle n'applique pas les règles de rôle de l'API : chaque service les applique. Seul son propre Actuator est filtré par rôle : `/actuator/health` et `/actuator/info` publics, le reste (dont `/actuator/gateway/routes`) réservé à `ADMIN`.

### 10.4 Endpoints marqués « interne » dans la conception

Le jeton de l'utilisateur est relayé par Feign (annexe A6). Un endpoint « interne » accepte donc aussi le rôle de l'utilisateur à l'origine de l'appel, **avec contrôle de propriété**. Exemple : `GET /appointments/{id}` accepte `DONOR` (son propre rendez-vous), `COLLECTION_AGENT` et `QUALITY_AGENT`. Ce choix est documenté dans le contrat du service.

---

## 11. Communication synchrone

### 11.1 Les 3 appels prévus (conception, section 5)

| Appelant → appelé | Endpoint | Repli si l'appelé est en panne |
|---|---|---|
| MS2 → MS1 | `GET /api/v1/donors/me/eligibility` | Rendez-vous créé (201) au statut `PENDING_VERIFICATION`, sans `donorId` |
| MS4 → MS5 | `GET /api/v1/hospitals/{id}` | Commande refusée, 503 `REMOTE_UNAVAILABLE` |
| MS5 → MS4 | `GET /api/v1/units/{code}` | Transfusion refusée, 503 `STOCK_SERVICE_UNAVAILABLE` |

L'appel MS4 → MS5 dépend de `damlink.stock.hospital-verification.enabled`, à `true` dans `config-repo/` depuis le lot B8. À `false` (ou sans Config Server), la commande est acceptée sans appel, avec un WARN.

Aucun autre appel synchrone sans accord de l'équipe.

### 11.2 Règles

- `@FeignClient(name = "stock-service", path = "/api/v1")` : **nom Eureka, jamais d'URL fixe** (atelier 4).
- Les DTO distants sont recopiés dans `client/dto` avec **uniquement les champs utiles**. Jackson ignore les champs en plus.
- **Timeouts** : connexion 2 s, lecture 3 s ; le *TimeLimiter* borne l'appel complet à 4 s. **Circuit breaker** Resilience4j sur chaque client : celui d'OpenFeign, un seul par client (annexe A6).
- **Traduction des erreurs par la `FallbackFactory`** du client (il n'y a pas d'`ErrorDecoder` spécifique : celui de Feign, par défaut, lève une `FeignException` que le repli reçoit). Un 4xx de l'appelé est une **réponse**, pas une panne : il est relayé et ne devient jamais 503.
  - 404 → erreur métier de l'appelant : 404 `DONOR_NOT_FOUND` (MS2), 404 `UNIT_NOT_FOUND` (MS5), 409 `HOSPITAL_NOT_FOUND` (MS4) ;
  - 401 / 403 → statut relayé, `code` `REMOTE_ACCESS_DENIED` (MS4, MS5) ; `UNAUTHORIZED` / `FORBIDDEN` dans MS2 ;
  - tout autre 4xx (400, 409, 422…) → statut **et** `code` de l'appelé relayés ; si l'appelé ne donne pas de `code`, `REMOTE_REQUEST_REJECTED` (dans MS2, un 409 sans `code` devient `DONOR_IDENTITY_MISMATCH`) ;
  - panne, timeout, 5xx ou circuit ouvert, et seulement ces cas → le **repli** du tableau (503 ou `PENDING_VERIFICATION`).
- **Circuit et 4xx** : `ignore-exceptions` (`config-repo/application.properties`) exclut du calcul 400, 401, 403, 404 et 409. Un autre 4xx est relayé lui aussi, mais compte comme un échec du circuit. Preuve : `docs/verification/integration/B6-circuits.txt`.
- Le `FeignAuthInterceptor` relaie l'en-tête `Authorization` de la requête entrante (atelier 6).

---

## 12. Communication asynchrone

### 12.1 Topologie

- Un seul exchange **topic** durable : `damlink.events`. Il est déclaré par **tous** les services, producteurs comme consommateurs ; une déclaration identique est sans effet si l'exchange existe déjà. On n'a donc plus d'ordre de démarrage imposé, contrairement à l'atelier 5.
- Clé de routage = type d'événement : `donation.collected`.
- Une file par (service consommateur, événement) : `<service>.<événement>`, par exemple `lab-service.donation.collected`. Elle est déclarée par le consommateur.
- File d'erreurs : exchange `damlink.events.dlx` et file `<file>.dlq`.
- Messages en JSON (`Jackson2JsonMessageConverter`).

### 12.2 Enveloppe commune

```json
{
  "eventId": "8f0c3c1e-3e0b-4a5e-9f43-2a7d3f0f9a11",
  "type": "donation.collected",
  "version": 1,
  "occurredAt": "2026-12-08T09:15:00Z",
  "source": "collection-service",
  "payload": { "donationId": 42, "bagCode": "DL-2026-000042", "donorId": 7, "bloodGroup": "O_NEG", "collectedAt": "2026-12-08T09:10:00Z" }
}
```

Le contenu exact de chaque `payload` est défini dans `docs/contracts/events.md` par le producteur, **avant** que le consommateur commence. Règle d'évolution : on ajoute des champs, on n'en retire ni n'en renomme jamais sans passer par `version: 2`.

### 12.3 Les 8 événements

| Événement | Producteur | Consommateurs |
|---|---|---|
| `donor.registered`, `donor.updated` | MS1 | MS7 |
| `donor.eligibility.changed` | MS1 | MS7 |
| `donation.collected` | MS2 | MS3, MS1 |
| `bag.qualified` | MS3 | MS4 |
| `bag.rejected` | MS3 | MS1 |
| `stock.level.critical` | MS4 | MS7 |
| `transfusion.recorded` | MS5 | MS4 |
| `transfusion.reaction.reported` | MS5 | MS3 |

Soit **10 files**, chacune avec sa `.dlq` (liste dans `docs/contracts/events.md` §3) : `donor.registered` et `donor.updated`, comptés comme un seul événement, ont chacun leur file, et `donation.collected` a deux consommateurs.

- MS1 ne consomme pas `transfusion.reaction.reported` (décision du 14/12) : l'événement ne porte pas le donneur et un consommateur n'appelle aucun service. L'ajournement après une réaction est saisi à la main (`POST /donors/{id}/deferrals`).
- `bag.rejected` porte `reasonCategory` (`MEDICAL` ou `TECHNICAL`), champ additif : la version reste 1. `MEDICAL` → ajournement de précaution du donneur (`damlink.donor.rejection-deferral-days`) ; `TECHNICAL` → aucun ajournement.

### 12.4 Fiabilité

- **Publication après commit** : le service publie un événement applicatif Spring, et un `@TransactionalEventListener(phase = AFTER_COMMIT)` l'envoie à RabbitMQ (annexe A7). On ne publie jamais un fait qui n'a pas été enregistré. Limite assumée : si RabbitMQ est arrêté au moment de l'envoi, l'événement est journalisé en erreur. Le *pattern Outbox* est une amélioration possible, hors périmètre.
- **Consommation** : le message n'est acquitté qu'après un traitement réussi. En cas d'erreur : 3 tentatives au total (attentes de 1 s, puis 2 s), puis le message part en DLQ, sans boucle infinie.
- **Idempotence** : chaque consommateur enregistre l'`eventId` dans `processed_events` **dans la même transaction** que son traitement, et ignore un `eventId` déjà vu.
- Un consommateur n'appelle **aucun** autre service (règle d'or 5).

---

## 13. Tests

### 13.1 Ce qui est obligatoire

| Niveau | Outil | Minimum attendu |
|---|---|---|
| Service (unitaire) | JUnit 5 + Mockito | **Chaque règle métier** : un cas qui passe et un cas refusé (409, 403…) |
| Contrôleur | `@SpringBootTest` + `MockMvc` + `jwt()` | Par endpoint : succès, 400 ou 404, **401 sans jeton**, **403 avec un mauvais rôle** |
| Repository | `@DataJpaTest` | Requêtes personnalisées et contraintes d'unicité |
| Consommateur | appel direct de la méthode du listener | Traitement normal et **idempotence** (même `eventId` deux fois → un seul effet) |
| Producteur | `@MockitoBean RabbitTemplate` ou `EventPublisher` | Le bon événement est publié, et seulement après succès |
| Client Feign | `@MockitoBean` du client | Comportement de repli quand le client lève une exception |

Nombre de tests par projet : `docs/verification/integration/B7b-tests.txt`.

### 13.2 Profil de test (`application-test.properties` + `@ServiceIntegrationTest`)

**Ne jamais créer `src/test/resources/application.properties`** : dans le classpath de test, il **remplace** celui de `src/main`, et le test tourne alors sans la vraie configuration (routes, `problemdetails`, `info.app.*`…) sans que rien ne le signale (problème rencontré en I-1+I-2). À la place :

`src/test/resources/application-test.properties`, qui ne fait que **surcharger** `src/main` :

```properties
eureka.client.enabled=false
spring.cloud.config.enabled=false
spring.config.import=
spring.rabbitmq.listener.simple.auto-startup=false
spring.datasource.url=jdbc:h2:mem:testdb;MODE=MySQL;DB_CLOSE_DELAY=-1
spring.jpa.hibernate.ddl-auto=create-drop
# Exposition de config-repo, absente ici : permet de tester que /actuator/metrics exige ADMIN
management.endpoints.web.exposure.include=health,info,metrics
```

et la méta-annotation `src/test/java/com/damlink/<module>/support/ServiceIntegrationTest.java` (copiée du modèle), posée sur chaque classe de test qui démarre Spring :

```java
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(properties = {"spring.cloud.config.enabled=false", "eureka.client.enabled=false"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@MockitoBean(types = {JwtDecoder.class, RabbitTemplate.class})
public @interface ServiceIntegrationTest {}
```

- `spring.cloud.config.enabled=false` est **aussi** dans l'annotation : `spring.config.import` est résolu pendant l'amorçage, avant les fichiers de profil ; avec le seul fichier de profil, le test tente encore `http://localhost:8888` (vérifié en I-4). Les propriétés en ligne de `@SpringBootTest` sont visibles dès l'amorçage.
- `JwtDecoder` simulé : les tests passent sans Keycloak, les jetons sont fournis par `jwt()` de spring-security-test.
- `RabbitTemplate` simulé : aucune connexion à RabbitMQ ; un test de producteur injecte `RabbitTemplate` (le mock) et vérifie `convertAndSend`. Les mocks sont remis à zéro après chaque test, et toutes les classes annotées partagent le même contexte.
- Un test prouve que la configuration principale est chargée (par exemple `info.app.name` lu dans l'`Environment`).
- Après le passage d'un ancien `application.properties` de test à `application-test.properties`, lancer **une fois** `mvnw clean test` : la copie périmée dans `target/test-classes` masquerait encore `src/main`.
- Services d'infrastructure : même règle avec `@ActiveProfiles("test")` (Config Server : `@ActiveProfiles({"native", "test"})`, car `@ActiveProfiles` remplace `spring.profiles.active` de `src/main`).
- PostgreSQL (MS7) : profil de test sur H2 en `MODE=PostgreSQL`, avec `spring.sql.init.mode=never` (H2 n'a pas `cube` / `earthdistance`) et des repositories simulés. La requête de proximité est testée sous le profil `it`, contre la base locale, lancé à la main (hors `mvn test`).
- **`mvn test` doit passer sans aucun autre service démarré.**

---

## 14. Documentation et preuves

Chaque service livre :

1. `README.md` (modèle en annexe A9) : rôle, port, base, comment lancer, endpoints, événements, paramètres, choix techniques, limites.
2. Swagger UI (`/swagger-ui.html`) avec le bouton **Authorize** (bearer JWT) et la description des codes de retour sur chaque endpoint (`@ApiResponse`).
3. `docs/contracts/<service>.md` : contrat REST et événements, tenu à jour.
4. `docs/verification/<service>/` : résultats des vérifications de fin de phase (codes HTTP, réponses JSON, extraits de logs). **Jamais de jeton ni de secret.**
5. Une collection Postman `docs/postman/<service>.postman_collection.json` qui passe **par la Gateway** et utilise les variables d'environnement `{{gateway}}` et `{{token_*}}`.

---

## 15. Méthode de travail

On reprend le rythme des ateliers : des **phases**, chacune terminée par ses tests et ses vérifications, puis **un commit et une PR par phase**. On avance en continu dans une phase ; les vérifications se font à la fin de la phase.

| Phase | Contenu | Résultat attendu |
|---|---|---|
| **0. Contrat** | Relire la fiche du service dans la conception. Écrire `docs/contracts/<service>.md` : entités, DTO (JSON d'exemple), endpoints avec rôles et codes, événements produits (payload) et consommés, appels Feign, paramètres Config Server. | Contrat relu par le chef d'équipe et par les services voisins. **Aucun code avant.** |
| **1. Squelette** | Copier `services/_template-service`, renommer (artifactId, package, nom Eureka, port), configurer la base. Lancer : visible dans Eureka, `/actuator/health` UP, route Gateway OK (même si elle renvoie 401). | Le service démarre et s'inscrit. |
| **2. Domaine et CRUD** | Entités, repositories, DTO, mappers, contrôleurs, validation, `GlobalExceptionHandler`, données de démonstration. | Endpoints de base fonctionnels, erreurs au format Problem Details. |
| **3. Règles métier** | Toutes les règles de la fiche (409, transitions d'état, calculs, `@Version`, tâches planifiées). Paramètres via `@ConfigurationProperties`. | Un test par règle. |
| **4. Sécurité** | `SecurityConfig`, convertisseur, `@PreAuthorize` sur chaque endpoint, contrôles de propriété (`/me`, `hospital_id`). | Tests 401 / 403 / 200 par rôle. |
| **5. Événements** | Publier ses événements (après commit) et consommer ceux qui le concernent (files, DLQ, idempotence). Avant d'avoir les vrais producteurs, tester en publiant le message JSON depuis la console RabbitMQ. | Événements visibles dans RabbitMQ, DLQ testée. |
| **6. Appels synchrones** | Clients Feign, relais du jeton, Resilience4j, repli défini. Tant que l'appelé n'existe pas, le tester avec un `@MockitoBean`. | Repli prouvé en arrêtant le service appelé. |
| **7. Vérification et documentation** | Scénario complet via la Gateway (Postman), README, Swagger, preuves dans `docs/verification/`. | PR « phase 7 » validée = service livrable. |
| **8. Intégration** | Démarrage avec les autres services, scénario de bout en bout (voir 19.3), correction des écarts de contrat. | Le parcours de la poche fonctionne. |
| **9. Front** | Écrans Angular des rôles du service. | Démonstrable. |

**Dépendances entre membres.** Grâce aux contrats (phase 0), personne n'attend personne : on code contre le contrat, on simule l'autre service avec des mocks en test, et on intègre en phase 8.

---

## 16. Travailler avec Claude dans IntelliJ

Une session Claude dans la fenêtre IntelliJ du service. Une phase = un prompt. Modèle à compléter :

```text
Contexte : dépôt DamLink, service <nom-du-service> (<MSx>), dossier <chemin>. Spring Boot 3.5.6, Spring Cloud 2025.0.0, Java 17.
Règles du projet : GUIDE-DEVELOPPEMENT.md à la racine du dépôt (lis-le) ; contrat du service : docs/contracts/<service>.md ; fiche fonctionnelle : <coller la fiche MSx de la conception>.
Mission : réaliser la phase <N — titre> en continu, sans me demander de valider chaque étape. Si une décision importante n'est pas couverte par le guide ou le contrat, arrête-toi et explique.
Contenu de la phase : <liste issue de la section 15 + spécificités>.
Contraintes : respecter la structure des packages, les conventions d'API, le format d'erreur, la sécurité, les règles RabbitMQ et Feign du guide ; aucune suppression de fichiers avec des variables (chemins littéraux uniquement) ; aucun secret ni jeton dans les fichiers suivis par git.
Fin de phase : mvn test ; puis vérifications <liste> avec des résultats enregistrés dans docs/verification/<service>/phase-<N>-*.{json,txt} ; mise à jour du README et du contrat si besoin ; un commit local "<type>(<module>): <message>" ; ne pousse pas.
Rapport final : fichiers créés ou modifiés, résultats des tests et des vérifications, problèmes rencontrés, écarts au contrat, ce qui me reste à faire à la main.
```

Bonnes pratiques retenues des ateliers :

- Relire le rapport de Claude avant de pousser, et refuser toute commande destructive douteuse (par exemple `rm` avec des variables).
- Les tests et vérifications se font **en fin de phase**, pas à chaque petite étape.
- Si Claude s'écarte du guide, on corrige le code, pas le guide (sauf décision d'équipe).

---

## 17. Workflow Git et revue

- Branches :
  - `main` : versions validées, démontrables ;
  - `develop` : intégration ;
  - `feature/<msX>-<sujet>`, par exemple `feature/ms4-reservation-units`.
- Une PR par phase, vers `develop`, relue par **le chef d'équipe + un membre**. Pas de fusion avec des tests rouges.
- Commits au format *Conventional Commits*, message en français :
  - `feat(stock): réservation d'unités avec verrou optimiste`
  - `fix(stock): transition RESERVED → CANCELLED refusée à tort`
  - `test(lab): idempotence du consommateur donation.collected`
  - `docs(transfusion): contrat REST v1`
  - Types : `feat`, `fix`, `test`, `docs`, `refactor`, `chore`.
- Une PR ne touche que **son** service, plus ses fichiers de contrat et de configuration. Une modification de l'infrastructure ou du guide passe par le coordinateur infra ou le chef d'équipe.
- On fusionne `develop` dans sa branche au moins une fois par jour pour détecter tôt les conflits.

**Checklist de revue** : structure des packages, DTO en records, `@PreAuthorize` partout, erreurs au format Problem Details, pas d'entité exposée, pas de `System.out`, tests des règles et des 401/403, contrat à jour, aucun secret.

---

## 18. Définition de « terminé »

Un microservice est terminé quand **toutes** les cases sont cochées :

- [ ] Contrat `docs/contracts/<service>.md` à jour et identique au code
- [ ] Démarre seul ; visible et UP dans Eureka ; `/actuator/health` détaillé
- [ ] Toutes les routes passent par la Gateway (`/api/v1/...`)
- [ ] Toutes les règles métier de la fiche sont implémentées et testées
- [ ] Sécurité : 401 sans jeton, 403 avec un mauvais rôle ou sur la ressource d'un autre, 200 avec le bon rôle
- [ ] Erreurs au format Problem Details avec un `code` stable
- [ ] Événements produits conformes au catalogue ; consommateurs idempotents ; DLQ testée
- [ ] Appels Feign par nom Eureka, jeton relayé, circuit breaker et repli prouvés service arrêté
- [ ] Paramètres métier lus depuis le Config Server
- [ ] `mvn test` vert sans autre service démarré
- [ ] README, Swagger avec Authorize, collection Postman, preuves dans `docs/verification/`
- [ ] Aucun secret ni jeton dans Git

---

## 19. Démarrage de l'ensemble

### 19.1 Ordre

1. MySQL (XAMPP), PostgreSQL, RabbitMQ (service Windows)
2. Keycloak : `keycloak\start-keycloak.cmd` (puis `setup-realm.cmd` au premier lancement)
3. `eureka-server` (8761), puis `config-server` (8888)
4. Les 6 microservices, dans n'importe quel ordre (l'exchange et les files sont déclarés par chacun) ; commandes au §19.4
5. `gateway-service` (8090)
6. Front : `ng serve` (4200), quand il existera (à faire)

### 19.2 Vérification rapide

- http://localhost:8761 : tous les services UP
- http://localhost:15672 : exchange `damlink.events`, files avec 1 consommateur chacune
- `GET http://localhost:8090/api/v1/donors/me` sans jeton → 401 ; avec le jeton de `donor1` → 200

### 19.3 Scénario de bout en bout (démonstration finale)

Déroulé pour le jury, commandes et plan de secours : [docs/DEMO-FINALE.md](docs/DEMO-FINALE.md) (même scénario, raconté en partant de la pénurie).

1. `donor1` prend rendez-vous (MS2 → MS1, éligibilité).
2. `agent1` enregistre le prélèvement → `donation.collected` (MS3 crée l'analyse, MS1 recalcule l'éligibilité).
3. `lab1` saisit les résultats et qualifie la poche → `bag.qualified` (MS4 met l'unité en stock).
4. `hospital1` commande 2 poches O_NEG → `stock1` réserve (FEFO) puis délivre ; les unités passent `DELIVERED` au nom de l'hôpital 1.
5. `hospital1` enregistre la transfusion (MS5 → MS4) → `transfusion.recorded`.
6. `stock1` met en quarantaine une unité suspecte (`PATCH /units/{code}/status`), puis la détruit ou lève la quarantaine ; chaque geste est visible dans `/units/{code}/movements`.
7. La réservation de l'étape 4 fait passer le stock O_NEG de Tunis sous le seuil → `stock.level.critical` → MS7 crée une alerte, que `donor1` (O_NEG, près de Tunis) voit (`/geo/alerts/me`) ; `donor2` (A_POS) ne la voit pas.

### 19.4 Lancer et arrêter les services

Chaque composant se lance depuis son propre dossier, dans sa propre fenêtre.

| Composants | Lancement | Arrêt |
|---|---|---|
| Services H2 : MS1, MS2, MS3 | `.\mvnw.cmd package`, puis `java -jar target\<service>-1.0.0-SNAPSHOT.jar` (par exemple `target\donor-service-1.0.0-SNAPSHOT.jar`) | Ctrl+C |
| Les autres : MS4, MS5, MS7 et l'infrastructure | `.\mvnw.cmd spring-boot:run`, ou `java -jar` comme ci-dessus | Ctrl+C |

- **Contrôle de l'arrêt** : le log d'un service H2 doit montrer « Graceful shutdown complete ». Sans cette ligne, l'arrêt n'est pas propre.
- **Pourquoi `java -jar` pour H2** : avec `spring-boot:run`, Ctrl+C arrête brutalement la JVM (constaté au lot B4) et H2 peut perdre des écritures. `spring-boot:run` est donc réservé aux services sans H2.
- **Console qui ignore Ctrl+C** (processus lancé par un script) : arrêt par les crochets d'arrêt Spring (un `System.exit` dans la JVM), avec la même ligne de log à vérifier. Jamais de kill (`taskkill /F`, `Stop-Process`).
- Arrêter DamLink ne demande jamais d'arrêter Keycloak, MySQL, RabbitMQ ni PostgreSQL : ils restent en marche.

---

## 20. Annexes : modèles de code

Les modèles ci-dessous seront regroupés dans `services/_template-service`. Remplacez `stock` / `Stock` par votre module.

### A1. `pom.xml` (extraits)

Le `pom.xml` complet (commentaires MySQL / PostgreSQL, Lombok) est dans `services/_template-service`.

```xml
<parent>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-parent</artifactId>
  <version>3.5.6</version>
  <relativePath/>
</parent>

<groupId>com.damlink</groupId>
<artifactId>stock-service</artifactId>
<version>1.0.0-SNAPSHOT</version>

<properties>
  <java.version>17</java.version>
  <spring-cloud.version>2025.0.0</spring-cloud.version>
  <springdoc.version>2.8.13</springdoc.version>
</properties>

<dependencies>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-web</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-validation</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-actuator</artifactId></dependency>
  <!-- Persistance : starter-data-jpa + h2 / mysql-connector-j / postgresql (sans hibernate-spatial) -->
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-data-jpa</artifactId></dependency>
  <!-- H2 en runtime (MS1-MS3) : aussi au classpath de test. MySQL (MS4, MS5) : mysql-connector-j en runtime + h2 en test ; PostgreSQL (MS7) : postgresql en runtime + h2 en test -->
  <dependency><groupId>com.h2database</groupId><artifactId>h2</artifactId><scope>runtime</scope></dependency>
  <!-- Lombok : entités uniquement (§6.1) ; déclaré aussi dans annotationProcessorPaths du maven-compiler-plugin -->
  <dependency><groupId>org.projectlombok</groupId><artifactId>lombok</artifactId><optional>true</optional></dependency>
  <!-- Sécurité -->
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-security</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-oauth2-resource-server</artifactId></dependency>
  <!-- Spring Cloud -->
  <dependency><groupId>org.springframework.cloud</groupId><artifactId>spring-cloud-starter-netflix-eureka-client</artifactId></dependency>
  <dependency><groupId>org.springframework.cloud</groupId><artifactId>spring-cloud-starter-config</artifactId></dependency>
  <dependency><groupId>org.springframework.cloud</groupId><artifactId>spring-cloud-starter-openfeign</artifactId></dependency>
  <dependency><groupId>org.springframework.cloud</groupId><artifactId>spring-cloud-starter-circuitbreaker-resilience4j</artifactId></dependency>
  <!-- Messages -->
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-amqp</artifactId></dependency>
  <!-- Documentation : springdoc 2.8.13, vérifié avec Boot 3.5.6 en I-4 (la lignée 3.x vise Boot 4) -->
  <dependency><groupId>org.springdoc</groupId><artifactId>springdoc-openapi-starter-webmvc-ui</artifactId><version>${springdoc.version}</version></dependency>
  <!-- Tests -->
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-test</artifactId><scope>test</scope></dependency>
  <dependency><groupId>org.springframework.security</groupId><artifactId>spring-security-test</artifactId><scope>test</scope></dependency>
  <dependency><groupId>org.springframework.amqp</groupId><artifactId>spring-rabbit-test</artifactId><scope>test</scope></dependency>
</dependencies>

<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>org.springframework.cloud</groupId>
      <artifactId>spring-cloud-dependencies</artifactId>
      <version>${spring-cloud.version}</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>
```

### A2. `application.properties` du service

```properties
spring.application.name=stock-service
server.port=8084
spring.config.import=optional:configserver:http://localhost:8888
spring.profiles.default=dev

# Base (MySQL)
spring.datasource.url=jdbc:mysql://localhost:3306/damlink_stock?createDatabaseIfNotExist=true
spring.datasource.username=root
spring.datasource.password=
spring.jpa.hibernate.ddl-auto=update
spring.jpa.open-in-view=false

# Erreurs
spring.mvc.problemdetails.enabled=true

# Infos Actuator
info.app.name=Stock Service
info.app.description=Inventaire des produits sanguins et commandes des h\u00f4pitaux
info.app.owner=<nom du responsable>
```

`config-repo/application.properties`, commun à tous :

```properties
eureka.client.service-url.defaultZone=http://localhost:8761/eureka/
eureka.client.healthcheck.enabled=true
eureka.instance.prefer-ip-address=false
eureka.instance.lease-renewal-interval-in-seconds=5
eureka.client.registry-fetch-interval-seconds=5

management.endpoints.web.exposure.include=health,info,metrics
management.endpoint.health.show-details=always
management.info.env.enabled=true

spring.security.oauth2.resourceserver.jwt.issuer-uri=http://localhost:8089/realms/damlink

spring.rabbitmq.host=localhost
spring.rabbitmq.port=5672
spring.rabbitmq.username=guest
spring.rabbitmq.password=guest
spring.rabbitmq.listener.simple.retry.enabled=true
spring.rabbitmq.listener.simple.retry.max-attempts=3
spring.rabbitmq.listener.simple.retry.initial-interval=1s
spring.rabbitmq.listener.simple.retry.multiplier=2
spring.rabbitmq.listener.simple.default-requeue-rejected=false

spring.cloud.openfeign.circuitbreaker.enabled=true
spring.cloud.openfeign.client.config.default.connect-timeout=2000
spring.cloud.openfeign.client.config.default.read-timeout=3000
resilience4j.circuitbreaker.configs.default.sliding-window-size=10
resilience4j.circuitbreaker.configs.default.failure-rate-threshold=50
resilience4j.circuitbreaker.configs.default.wait-duration-in-open-state=10s
resilience4j.circuitbreaker.configs.default.ignore-exceptions=feign.FeignException$BadRequest,feign.FeignException$Unauthorized,feign.FeignException$Forbidden,feign.FeignException$NotFound,feign.FeignException$Conflict
resilience4j.timelimiter.configs.default.timeout-duration=4s
```

### A3. Sécurité

```java
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    /** Console H2 : profil dev uniquement, sans jeton, frames de même origine. Retirer pour MySQL et PostgreSQL. */
    @Bean @Profile("dev") @Order(1)
    SecurityFilterChain h2ConsoleFilterChain(HttpSecurity http) throws Exception {
        http.securityMatcher("/h2-console/**")
            .csrf(csrf -> csrf.disable())
            .headers(h -> h.frameOptions(f -> f.sameOrigin()))
            .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }

    @Bean @Order(2)
    SecurityFilterChain apiFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info",
                        "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                // Tout autre endpoint Actuator exposé (metrics) : rôle ADMIN
                .requestMatchers("/actuator/**").hasRole("ADMIN")
                .anyRequest().authenticated())
            .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())));
        return http.build();
    }

    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new KeycloakRealmRoleConverter());
        return converter;
    }
}
```

```java
/** Keycloak place les rôles de realm dans realm_access.roles ; Spring ne lit que "scope" par défaut. */
public class KeycloakRealmRoleConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess == null || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
            return List.of();
        }
        return roles.stream()
                .map(Object::toString)
                .map(role -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + role))
                .toList();
    }
}
```

```java
/** Accès à l'utilisateur connecté, à injecter dans les services. */
@Component
public class CurrentUser {

    public String id() {                       // claim "sub" = identifiant Keycloak
        return jwt().getSubject();
    }

    public String username() {                 // claim "preferred_username"
        return jwt().getClaimAsString("preferred_username");
    }

    public Optional<Long> hospitalId() {       // claim "hospital_id" (mapper Keycloak)
        Object value = jwt().getClaims().get("hospital_id");
        return value == null ? Optional.empty() : Optional.of(Long.valueOf(value.toString()));
    }

    public boolean hasRole(String role) {
        return SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }

    public List<String> roles() {              // rôles de realm sans le préfixe ROLE_
        return SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring(5)).sorted().toList();
    }

    private Jwt jwt() {
        return (Jwt) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }
}
```

Utilisation dans un contrôleur :

```java
@PreAuthorize("hasRole('HOSPITAL')")
@PostMapping
public ResponseEntity<OrderResponse> create(@Valid @RequestBody CreateOrderRequest request) {
    OrderResponse created = orderService.create(request);
    return ResponseEntity.created(URI.create("/api/v1/orders/" + created.id())).body(created);
}
```

### A4. DTO et mapper

```java
public record CreateOrderRequest(
        @NotNull BloodGroup bloodGroup,
        @NotNull ProductType productType,
        @Min(1) @Max(50) int quantity,
        @NotNull Urgency urgency,                    // NORMAL, URGENT, VITAL
        Long centerId,                               // facultatif : centre par défaut sinon
        @Size(max = 500) String note) {}

public record OrderResponse(Long id, Long hospitalId, Long centerId, BloodGroup bloodGroup, ProductType productType,
                            int quantity, Urgency urgency, OrderStatus status, String statusReason, String note,
                            List<OrderLineResponse> lines, Instant createdAt, Instant reservedAt,
                            Instant deliveredAt, Instant updatedAt) {}

public final class OrderMapper {
    private OrderMapper() {}
    public static OrderResponse toResponse(HospitalOrder o, List<OrderLine> lines) {
        List<OrderLineResponse> lineResponses = lines.stream()
                .map(l -> new OrderLineResponse(l.getUnit().getCode(), l.getUnit().getExpiryDate()))
                .toList();
        return new OrderResponse(o.getId(), o.getHospitalId(), o.getCenterId(), o.getBloodGroup(), o.getProductType(),
                o.getQuantity(), o.getUrgency(), o.getStatus(), o.getStatusReason(), o.getNote(), lineResponses,
                o.getCreatedAt(), o.getReservedAt(), o.getDeliveredAt(), o.getUpdatedAt());
    }
}
```

### A5. Erreurs

```java
public class BusinessRuleException extends RuntimeException {
    private final String code;
    public BusinessRuleException(String code, String message) { super(message); this.code = code; }
    public String getCode() { return code; }
}

/** Étend ResponseEntityExceptionHandler : remplace le gestionnaire Problem Details de Boot (ordre 0),
 *  qui sinon passerait avant celui-ci pour les exceptions MVC et ignorerait nos codes. */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(ResourceNotFoundException.class)
    ProblemDetail notFound(ResourceNotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "Ressource introuvable", ex.getMessage(), "NOT_FOUND");
    }

    @ExceptionHandler(BusinessRuleException.class)
    ProblemDetail businessRule(BusinessRuleException ex) {
        return problem(HttpStatus.CONFLICT, "Règle métier violée", ex.getMessage(), ex.getCode());
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ProblemDetail concurrentUpdate(OptimisticLockingFailureException ex) {
        return problem(HttpStatus.CONFLICT, "Modification concurrente", "La ressource a été modifiée entre-temps, recommencez", "CONCURRENT_UPDATE");
    }

    @ExceptionHandler(ForbiddenOperationException.class)
    ProblemDetail forbidden(ForbiddenOperationException ex) {
        return problem(HttpStatus.FORBIDDEN, "Accès refusé", ex.getMessage(), "FORBIDDEN");
    }

    @ExceptionHandler(RemoteServiceUnavailableException.class)
    ProblemDetail unavailable(RemoteServiceUnavailableException ex) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "Service indisponible", ex.getMessage(), "REMOTE_UNAVAILABLE");
    }

    @ExceptionHandler(RemoteAccessDeniedException.class)       // 401 / 403 de l'appelé, relayé tel quel
    ProblemDetail remoteAccessDenied(RemoteAccessDeniedException ex) {
        HttpStatus status = ex.getStatus() == 401 ? HttpStatus.UNAUTHORIZED : HttpStatus.FORBIDDEN;
        return problem(status, "Accès refusé par le service appelé", ex.getMessage(), "REMOTE_ACCESS_DENIED");
    }

    @Override                                                  // 400 + liste des champs invalides
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> Map.of("field", fe.getField(),
                        "message", fe.getDefaultMessage() == null ? "invalide" : fe.getDefaultMessage()))
                .toList();
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "Requête invalide", "Un ou plusieurs champs sont invalides", "VALIDATION_ERROR");
        pd.setProperty("errors", errors);
        return handleExceptionInternal(ex, pd, headers, HttpStatus.BAD_REQUEST, request);
    }

    @Override                                                  // corps absent ou JSON mal formé
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "Requête invalide",
                "Le corps de la requête est absent ou n'est pas un JSON valide", "MALFORMED_JSON");
        return handleExceptionInternal(ex, pd, headers, HttpStatus.BAD_REQUEST, request);
    }

    private ProblemDetail problem(HttpStatus status, String title, String detail, String code) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setTitle(title);
        pd.setProperty("code", code);
        return pd;
    }
}
```

`AccessDeniedException` (levée par `@PreAuthorize`) n'est **pas** attrapée ici : Spring Security la transforme en 403 sans corps (§9).

Un service qui a des codes de propriété plus précis (§9) donne un `code` à `ForbiddenOperationException` (constructeurs `(message)` = `FORBIDDEN` et `(code, message)`) et renvoie `ex.getCode()` : voir `stock-service`. Un service qui a un client Feign ajoute le relais des 4xx (§11.2) :

```java
    @ExceptionHandler(RemoteRequestRejectedException.class)    // autre 4xx de l'appelé : statut et code relayés
    ProblemDetail remoteRejected(RemoteRequestRejectedException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(ex.getStatus()), ex.getMessage());
        pd.setTitle("Requête refusée par le service appelé");
        pd.setProperty("code", ex.getCode());
        return pd;
    }
```

`RemoteAccessDeniedException(int status)` porte le statut de l'appelé (`getStatus()`). Code complet (avec `ForbiddenOperationException`, `RemoteServiceUnavailableException`) : `services/_template-service/.../exception/`.

### A6. Feign, relais du jeton et Resilience4j

```java
@FeignClient(name = "transfusion-service", path = "/api/v1", fallbackFactory = TransfusionClientFallbackFactory.class)
public interface TransfusionClient {
    @GetMapping("/hospitals/{id}")
    HospitalDto getHospital(@PathVariable("id") Long id);
}

@Component
public class TransfusionClientFallbackFactory implements FallbackFactory<TransfusionClient> {

    private static final Logger log = LoggerFactory.getLogger(TransfusionClientFallbackFactory.class);

    @Override
    public TransfusionClient create(Throwable cause) {
        return id -> {
            int status = cause instanceof FeignException fe ? fe.status() : -1;
            log.warn("Repli transfusion-service pour l'hopital {} : {} (statut HTTP {})",   // jamais de jeton
                    id, cause.getClass().getSimpleName(), status);
            if (status == 404) {                                  // réponse métier de l'appelant
                throw new BusinessRuleException("HOSPITAL_NOT_FOUND", "Hôpital " + id + " inconnu de transfusion-service");
            }
            if (status == 401 || status == 403) {                 // statut relayé, REMOTE_ACCESS_DENIED
                throw new RemoteAccessDeniedException(status);
            }
            if (status >= 400 && status < 500) {                  // autre 4xx : statut et code relayés
                RemoteProblem problem = RemoteProblem.of((FeignException) cause, RemoteProblem.DEFAULT_CODE,
                        "Requête refusée par transfusion-service");
                throw new RemoteRequestRejectedException(status, problem.code(), problem.detail());
            }
            throw new RemoteServiceUnavailableException(          // panne, timeout, 5xx, circuit ouvert : 503
                    "transfusion-service indisponible : vérification de l'hôpital impossible, commande refusée");
        };
    }
}

/** code et detail du Problem Details de l'appelé ; corps absent, illisible ou sans code : valeurs par défaut. */
record RemoteProblem(String code, String detail) {

    static final String DEFAULT_CODE = "REMOTE_REQUEST_REJECTED";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    static RemoteProblem of(FeignException ex, String defaultCode, String defaultDetail) {
        JsonNode body = null;
        try {
            body = MAPPER.readTree(ex.contentUTF8());
        } catch (JsonProcessingException ignored) {
            // corps non JSON : valeurs par défaut
        }
        return new RemoteProblem(text(body, "code", defaultCode), text(body, "detail", defaultDetail));
    }

    private static String text(JsonNode body, String field, String defaultValue) {
        String value = body == null ? null : body.path(field).asText(null);
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
```

Code d'après `stock-service` (`client/`). Même principe dans `collection-service` (`feign/DonorClientFallbackFactory`, dont la panne est traduite en `PENDING_VERIFICATION` par `AppointmentService`) et `transfusion-service` (`feign/StockClientFallbackFactory`). Dans le modèle, un exemple est commenté dans `client/ExampleRemoteClient.java`.

Avec le circuit breaker activé, le repli reçoit aussi les 4xx de l'appelé : c'est pour cela que la `FallbackFactory` les distingue de la vraie panne. `ignore-exceptions` (annexe A2) évite que 400, 401, 403, 404 et 409 comptent comme des échecs du circuit ; le repli est appelé dans tous les cas. Un autre 4xx est relayé, mais compte comme un échec.

```java
/** Relaie le jeton de l'utilisateur dans les appels Feign (atelier 6). */
@Component
public class FeignAuthInterceptor implements RequestInterceptor {
    @Override
    public void apply(RequestTemplate template) {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            String auth = attrs.getRequest().getHeader(HttpHeaders.AUTHORIZATION);
            if (auth != null) {
                template.header(HttpHeaders.AUTHORIZATION, auth);
            }
        }
    }
}
```

Avec le circuit breaker, l'appel s'exécute dans un autre thread, mais celui d'OpenFeign y recopie les `RequestAttributes` : l'intercepteur ci-dessus trouve l'en-tête sans aucun réglage (`spring.cloud.openfeign.circuitbreaker.group.enabled` n'est défini nulle part dans le projet). Ne pas ajouter une seconde couche `CircuitBreakerFactory` autour du client : elle changerait de thread sans recopier ce contexte. Le test de la phase 6 doit prouver que le jeton arrive bien chez l'appelé (exemple : `TransfusionClientIntegrationTest` de `stock-service`).

### A7. RabbitMQ : configuration, publication, consommation

```java
@Configuration
public class RabbitMQConfig {
    public static final String EXCHANGE = "damlink.events";
    public static final String DLX = "damlink.events.dlx";

    @Bean TopicExchange eventsExchange() { return new TopicExchange(EXCHANGE, true, false); }
    @Bean DirectExchange deadLetterExchange() { return new DirectExchange(DLX, true, false); }
    @Bean MessageConverter jsonMessageConverter(ObjectMapper mapper) { return new Jackson2JsonMessageConverter(mapper); }

    // Une file par événement consommé, par exemple dans stock-service :
    public static final String Q_BAG_QUALIFIED = "stock-service.bag.qualified";

    @Bean Queue bagQualifiedQueue() {
        return QueueBuilder.durable(Q_BAG_QUALIFIED)
                .withArgument("x-dead-letter-exchange", DLX)
                .withArgument("x-dead-letter-routing-key", Q_BAG_QUALIFIED + ".dlq")
                .build();
    }
    @Bean Queue bagQualifiedDlq() { return QueueBuilder.durable(Q_BAG_QUALIFIED + ".dlq").build(); }
    @Bean Binding bagQualifiedBinding() {
        return BindingBuilder.bind(bagQualifiedQueue()).to(eventsExchange()).with("bag.qualified");
    }
    @Bean Binding bagQualifiedDlqBinding() {
        return BindingBuilder.bind(bagQualifiedDlq()).to(deadLetterExchange()).with(Q_BAG_QUALIFIED + ".dlq");
    }
}
```

```java
public record EventEnvelope<T>(UUID eventId, String type, int version, Instant occurredAt, String source, T payload) {
    public static <T> EventEnvelope<T> of(String type, String source, T payload) {
        return new EventEnvelope<>(UUID.randomUUID(), type, 1, Instant.now(), source, payload);
    }
}
```

```java
/** Publication après commit : le service appelle publisher.publish(...) dans sa transaction. */
@Component
public class EventPublisher {
    private final ApplicationEventPublisher springEvents;
    public EventPublisher(ApplicationEventPublisher springEvents) { this.springEvents = springEvents; }
    public void publish(EventEnvelope<?> event) { springEvents.publishEvent(event); }
}

@Component
public class RabbitEventRelay {
    private static final Logger log = LoggerFactory.getLogger(RabbitEventRelay.class);
    private final RabbitTemplate rabbitTemplate;
    public RabbitEventRelay(RabbitTemplate rabbitTemplate) { this.rabbitTemplate = rabbitTemplate; }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void send(EventEnvelope<?> event) {
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE, event.type(), event);
            log.info("Événement publié {} {}", event.type(), event.eventId());
        } catch (AmqpException ex) {
            log.error("Échec de publication {} {} : {}", event.type(), event.eventId(), ex.getMessage());
        }
    }
}
```

```java
@Component
public class BagQualifiedConsumer {
    private final ProcessedEventRepository processedEvents;
    private final UnitService unitService;

    public BagQualifiedConsumer(ProcessedEventRepository processedEvents, UnitService unitService) {
        this.processedEvents = processedEvents;
        this.unitService = unitService;
    }

    @RabbitListener(queues = RabbitMQConfig.Q_BAG_QUALIFIED)
    @Transactional
    public void onBagQualified(EventEnvelope<BagQualifiedPayload> event) {
        if (processedEvents.existsById(event.eventId())) {
            return;                                   // déjà traité : idempotence
        }
        unitService.addQualifiedUnit(event.payload());
        processedEvents.save(new ProcessedEvent(event.eventId(), event.type(), Instant.now()));
    }
}
```

Le type générique du paramètre (`EventEnvelope<BagQualifiedPayload>`) est résolu par le `Jackson2JsonMessageConverter` grâce à la signature de la méthode, **même sans en-tête `__TypeId__`** (message publié par un autre service ou depuis la console RabbitMQ) : vérifié en I-4 (test `jsonConverter_resolvesGenericEnvelopeFromListenerSignature` du modèle et publication réelle). Aucun passage par `EventEnvelope<JsonNode>` n'est nécessaire.

### A8. Test de contrôleur avec rôles

```java
@ServiceIntegrationTest          // §13.2 : profil test, MockMvc, JwtDecoder et RabbitTemplate simulés
class OrderControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean TransfusionClient transfusionClient;

    @Test
    void createOrder_withoutToken_returns401() throws Exception {
        mvc.perform(post("/api/v1/orders").contentType(APPLICATION_JSON).content(VALID_ORDER))
           .andExpect(status().isUnauthorized());
    }

    @Test
    void createOrder_asDonor_returns403() throws Exception {
        mvc.perform(post("/api/v1/orders").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_DONOR")))
                .contentType(APPLICATION_JSON).content(VALID_ORDER))
           .andExpect(status().isForbidden());
    }

    @Test                       // prérequis en base de test : centre par défaut actif et 2 unités O_NEG disponibles
    void createOrder_asHospital_returns201() throws Exception {
        when(transfusionClient.getHospital(1L)).thenReturn(new HospitalDto(1L, "CHU Tunis", true));
        mvc.perform(post("/api/v1/orders")
                .with(jwt().jwt(j -> j.claim("hospital_id", "1")).authorities(new SimpleGrantedAuthority("ROLE_HOSPITAL")))
                .contentType(APPLICATION_JSON).content(VALID_ORDER))
           .andExpect(status().isCreated())
           .andExpect(header().exists("Location"));
    }

    private static final String VALID_ORDER = """
        {"bloodGroup":"O_NEG","productType":"RED_CELLS","quantity":2,"urgency":"URGENT"}""";
}
```

### A9. Modèle de README de service

```markdown
# <MSx> · <Nom> — <service-name>

Responsable : <nom> · Port : <port> · Base : <base> · Nom Eureka : <NOM>

## Rôle
<2-3 phrases reprises de la fiche de conception, plus ce que le service ne fait pas.>

## Lancer
Prérequis : <base>, RabbitMQ, Keycloak, Eureka, Config Server.
Service H2 : `.\mvnw.cmd package`, puis `java -jar target\<service>-1.0.0-SNAPSHOT.jar`. Autre base : `.\mvnw.cmd spring-boot:run`.
Arrêt : Ctrl+C, « Graceful shutdown complete » dans le log (guide §19.4).

## API (via la Gateway : http://localhost:8090/api/v1)
| Méthode | URI | Rôles | Codes |
|---|---|---|---|

## Événements
| Produit / consommé | Événement | File | Effet |
|---|---|---|---|

## Appels synchrones et repli
## Paramètres (Config Server)
## Règles métier et tests associés
## Choix techniques et limites
## Vérifications (docs/verification/<service>/)
```

---

## Historique des changements

| Version | Date | Changements |
|---|---|---|
| 1.0 | 08/12/2026 | Version initiale |
| 1.1 | 09/12/2026 | Phase I-4 (modèle `services/_template-service`) : §7.4 vérification ASCII des `.properties` ; §9 codes `VALIDATION_ERROR` et `MALFORMED_JSON` ; §13.2 réécrit (`application-test.properties` + `@ServiceIntegrationTest`, plus jamais d'`application.properties` de test) ; A1 H2 runtime, Lombok, springdoc 2.8.13 confirmée ; A3 chaîne console H2 en profil dev, `CurrentUser.username()` et `roles()` ; A5 `GlobalExceptionHandler` étend `ResponseEntityExceptionHandler`, validation, JSON illisible, `RemoteAccessDeniedException` ; A6 renvoi vers l'exemple du modèle ; A7 désérialisation générique confirmée ; A8 `@ServiceIntegrationTest`. Phase I-5 (livraison de l'infrastructure v1) : §7.3 délais de découverte de développement (`lease-renewal-interval-in-seconds=5`, `registry-fetch-interval-seconds=5`, `spring.cloud.loadbalancer.cache.ttl=5s` sur la Gateway, `use-read-only-response-cache=false` sur le serveur Eureka) ; §8 URL H2 avec `DB_CLOSE_ON_EXIT=TRUE`, arrêt propre des services H2 et *Working directory* ; mauvais mot de passe Keycloak = 400 `invalid_grant` (RFC 6749), et non 401 |
| 1.2 | 09/12/2026 | Décision d'équipe : MS6 `quality-service` supprimé. §2.1 ligne MS6 barrée ; §11.1 appels MS6 → MS2 et MS6 → MS4 retirés (3 appels) ; §12.3 8 événements (`order.delivered`, `complaint.unit.reported` retirés, MS6 retiré de `donation.collected`) ; §19.3 étapes 4 et 6 sans MS6, étape 7 avec `donor1` |
| 1.3 | 18/12/2026 | Lot B7b, guide aligné sur le code intégré. **Retrait complet de MS6 `quality-service`** (décision du 09/12) : §2.1, §3 (MongoDB), §4, §5.1 (modules `complaint` / `feedback`), §6.2, §7.2, §8, §11.1, §13, §17, §19.1, A1, A3 ; rôle `QUALITY_AGENT` et utilisateur `quality1` conservés (§10.1). **MS7** : PostgreSQL 17 + `cube` / `earthdistance`, colonnes `latitude` / `longitude` (§2.1, §3, §8, §13.2, A1). §2.1 : 6 microservices, 7 routes. §4 : arborescence réelle. **Erreurs** (§6.3, §9, §10.2, A5) : 401 et 403 de rôle sans corps, 403 de propriété en Problem Details, codes par service. **Feign** (§11, A2, A5, A6) : chemin réel MS2 → MS1 (`/donors/me/eligibility`), relais des 4xx par la `FallbackFactory` (et non un `ErrorDecoder`), `REMOTE_REQUEST_REJECTED`, `ignore-exceptions`, TimeLimiter 4 s, propagation du jeton par OpenFeign. **Actuator** (§7.3, §10.2, §10.3, §13.2, A3) : `health` et `info` publics, le reste `ADMIN`. **Événements** (§12) : exemple `donation.collected` conforme, MS1 retiré de `transfusion.reaction.reported`, `reasonCategory`, 10 files, attentes entre tentatives de 1 s puis 2 s. §7.2 : paramètres `damlink.*` réels. **Lancement et arrêt** (§8, nouveau §19.4, A9) : `java -jar` + Ctrl+C pour les services H2. A2 : `spring.profiles.default` et délais Eureka. A4, A8 : DTO de commande réels, `urgency` `URGENT` au lieu de `HIGH` |
| 1.4 | 19/12/2026 | Lot B8 : §2.1 MS2 attribué à Nidhal ; §7.2 et §11.1 vérification de l'hôpital par MS5 activée ; §9 tri sur une propriété inconnue en 400 `VALIDATION_ERROR` ; démonstration finale détaillée dans `docs/DEMO-FINALE.md` (§19.3) |

*Toute modification de ce guide passe par une PR relue par le chef d'équipe et annoncée à toute l'équipe.*
