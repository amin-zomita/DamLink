# MS7 · Géo-urgence — geo-service

Responsable : Amin · Port : 8087 · Base : PostgreSQL 17 `damlink_geo` + extensions `cube` / `earthdistance` · Nom Eureka : GEO-SERVICE

Contrat (fait foi) : [docs/contracts/geo-service.md](../../docs/contracts/geo-service.md) v1.2.

## Rôle
Tient une copie locale de la position et de l'éligibilité des donneurs (événements `donor.*` de MS1), crée une **alerte d'urgence** quand le stock d'un groupe passe sous le seuil critique dans un centre (`stock.level.critical` de MS4), avec les donneurs éligibles et compatibles dans le rayon, et offre la recherche de ces donneurs autour d'un point.
Ne fait pas : profils des donneurs (MS1), stocks et seuils (MS4), envoi de notifications (le donneur consulte `GET /geo/alerts/me`). Aucun appel Feign, aucun événement produit.

## Lancer
Prérequis : PostgreSQL 17 avec la base `damlink_geo` (le script crée les extensions `cube` et `earthdistance` si besoin), RabbitMQ, Keycloak, Eureka, Config Server.
Mot de passe PostgreSQL **uniquement** par la variable d'environnement `DAMLINK_GEO_DB_PASSWORD` (utilisateur `postgres`) ; jamais dans un fichier suivi.
`.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"` depuis ce dossier, ou configuration IntelliJ « geo-service :8087 » (`.run/geo-service 8087.run.xml`, profil `dev`, sans variable d'environnement : `DAMLINK_GEO_DB_PASSWORD` doit être définie au niveau de l'utilisateur Windows, IntelliJ redémarré).
Profil `dev` : `DataInitializer` insère les 4 donneurs du contrat §10 si `donor_locations` est vide (1 `donor1` O_NEG ≈ 3 km, 2 `donor2` A_POS ≈ 6 km, 9001 Sfax hors rayon, 9002 non éligible).
Swagger UI : http://localhost:8087/swagger-ui.html.

## API (via la Gateway : http://localhost:8090/api/v1)
G-1 : toute route exige un jeton valide ; les rôles ci-dessous (`@PreAuthorize`) arrivent en G-2.

| Méthode | URI | Rôles (G-2) | Codes |
|---|---|---|---|
| GET | `/geo/alerts?status=&page=&size=` | STOCK_MANAGER, COLLECTION_AGENT, ADMIN | 200 (`{content, page}`), 400 `VALIDATION_ERROR`, 401 |
| GET | `/geo/alerts/{id}` | STOCK_MANAGER, COLLECTION_AGENT, ADMIN | 200, 401, 404 `NOT_FOUND` |
| PATCH | `/geo/alerts/{id}/status` | STOCK_MANAGER, ADMIN | 200, 400 `VALIDATION_ERROR` / `MALFORMED_JSON`, 401, 404, 409 `INVALID_STATUS_TRANSITION` / `CONCURRENT_UPDATE` |
| GET | `/geo/alerts/me` | DONOR | 200 (liste vide si aucune alerte ou claim `preferred_username` absent), 401 |
| GET | `/geo/donors/nearby?lat=&lon=&radiusKm=&bloodGroup=` | STOCK_MANAGER, COLLECTION_AGENT, ADMIN | 200, 400 `VALIDATION_ERROR` (lat ∉ [−90, 90], lon ∉ [−180, 180], radiusKm ≤ 0 ou > 100, groupe inconnu, paramètre manquant), 401 |

## Événements
| Produit / consommé | Événement | File (+ `.dlq`) | Effet |
|---|---|---|---|
| consommé | `stock.level.critical` (MS4) | `geo-service.stock.level.critical` | alerte `OPEN` + destinataires, sauf si une alerte `OPEN` existe pour (centre, groupe) ; créée même avec 0 donneur |
| consommé | `donor.registered` (MS1) | `geo-service.donor.registered` | upsert de `DonorLocation` |
| consommé | `donor.updated` (MS1) | `geo-service.donor.updated` | upsert de `DonorLocation` |
| consommé | `donor.eligibility.changed` (MS1) | `geo-service.donor.eligibility.changed` | upsert (`bloodGroup` toléré absent) |

Idempotence : `eventId` dans `processed_events`, même transaction. `occurredAt` antérieur au dernier appliqué → ignoré. Champ obligatoire absent → `INVALID_EVENT_PAYLOAD`, 3 tentatives (1 s, 2 s, 4 s) puis DLQ. Aucune publication.

## Appels synchrones et repli
Aucun (contrat §8).

## Paramètres (Config Server)
`config-repo/geo-service.properties`, lus par `config/GeoProperties` (mêmes valeurs par défaut dans le code) : `damlink.geo.default-radius-km=10`, `damlink.geo.max-radius-km=100`, `damlink.geo.max-recipients=50`.

## Règles métier et tests associés
`.\mvnw.cmd clean test` : **53 tests**, sans aucun autre composant (ni PostgreSQL, ni RabbitMQ, ni Keycloak).
`.\mvnw.cmd test "-Dtest=DonorLocationRepositoryIT" "-Dsurefire.failIfNoSpecifiedTests=false"` : **5 tests** contre la base locale (profil `it`, transaction annulée).

| Test | Prouve |
|---|---|
| `BloodCompatibilityTest` | table §2.1 : 8 groupes, O_NEG → {O_NEG}, A_POS → 4 groupes, AB_POS → 8 |
| `AlertServiceTest` | création OPEN + destinataires ; OPEN existante → rien ; 0 donneur → alerte quand même ; payload incomplet → `INVALID_EVENT_PAYLOAD` ; clôture, 409 si déjà CLOSED ou cible ≠ CLOSED ; 404 ; `/me` |
| `DonorLocationServiceTest` | création, mise à jour, événement plus ancien ignoré, sans coordonnées → latitude/longitude null, `eligibility.changed` sans groupe |
| `NearbyDonorServiceTest` | rayon par défaut, groupes compatibles, date du jour, arrondi 0,01 ; radiusKm > max → 400 |
| `*ConsumerTest` (×4) | même `eventId` deux fois → un seul appel au service ; payload invalide → exception, événement non enregistré |
| `EventDeserializationTest` | enveloppe générique sans `__TypeId__`, champ inconnu `productType` ignoré |
| `GeoControllerTest` | 401 sans jeton ; liste 200 au format `{content, page}` ; détail 200 / 404 `NOT_FOUND` ; PATCH 200 puis 409 ; 400 corps ; `/me` lit `preferred_username` ; nearby 200, 400 (radiusKm=0, lat=100, bloodGroup=XX, radiusKm=150, lat manquant) |
| `DonorLocationRepositoryIT` | `findNearby` autour de Tunis : O_NEG → donor1 seul ; A_POS → donor1 puis donor2 ; 9001 hors rayon, 9002 non éligible (puis retenu à sa date) ; limite ; index unique partiel |

## Choix techniques et limites
- **PostGIS prévu ; remplacé par cube/earthdistance à cause d'un problème d'installation sur le poste** (`postgis-3.dll`, erreur 126). **Migration vers PostGIS = changement du repository uniquement** (requête native `findNearby` et index du script). Positions en colonnes `latitude`/`longitude` (`double precision`), aucun type spatial Hibernate, pas de `hibernate-spatial`.
- Requête de proximité : `earth_box(ll_to_earth(:lat, :lon), :radiusM) @> ll_to_earth(latitude, longitude)` (sert l'index GiST `ix_donor_locations_earth`) puis `earth_distance(...) <= :radiusM` ; tri par distance puis `donor_id`. `earthdistance` suppose une Terre sphérique : ≈ 3,01 km au lieu de 3,00 km pour donor1.
- Index que Hibernate ne génère pas : `src/main/resources/db/geo-indexes.sql`, rejouable, exécuté à chaque démarrage **après** la création des tables (`spring.sql.init.mode=always` + `spring.jpa.defer-datasource-initialization=true`) ; vérifié sur une base vide (premier démarrage par le test IT, puis par le service).
- Profil de test : H2 en mémoire (`MODE=PostgreSQL`), `spring.sql.init.mode=never` (pas d'earthdistance en H2) ; le contexte démarre sans exclusion d'auto-configuration ; le test de contrôleur simule les repositories (`@MockitoBean`).
- Pas de `@Validated` sur les contrôleurs : la validation intégrée de Spring MVC lève `HandlerMethodValidationException` (contrat §5) ; avec `@Validated`, Spring passerait par l'AOP et lèverait `ConstraintViolationException`.
- `EmergencyAlert` porte la liste `recipients` (`@OneToMany`, relation interne) : `recipientCount` et le détail sans requête supplémentaire.
- Pas de console H2 (base PostgreSQL) : `application-dev.properties` et la chaîne `h2ConsoleFilterChain` du modèle retirés. `EventPublisher`/`RabbitEventRelay` et l'exemple Feign du modèle retirés (aucune publication, aucun appel synchrone).
- Messages de log sans accents (console Windows).

## Vérifications (docs/verification/geo-service/)
`g1-tests.txt` (tests), `g1-infra.txt` (Eureka, health, Config Server, psql, files RabbitMQ), `g1-health.json`, `g1-events.txt` (alertes, idempotence, anti-doublon, nearby après `donor.updated`), `g1-alert-oneg.json`, `g1-alert-apos.json`, `g1-dlq-401.txt` (DLQ, 401, `/alerts/me`), `g1-log.txt`, messages publiés `g1-pub-*.json`.
