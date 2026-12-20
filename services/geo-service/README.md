# MS7 · Géo-urgence — geo-service

Responsable : Amin · Port : 8087 · Base : PostgreSQL 17 `damlink_geo` + extensions `cube` / `earthdistance` · Nom Eureka : GEO-SERVICE · Route Gateway : `/api/v1/geo/**`

Contrat (fait foi) : [docs/contracts/geo-service.md](../../docs/contracts/geo-service.md).

## Rôle
Tient une copie locale de la position et de l'éligibilité des donneurs (événements `donor.*` de MS1), crée une **alerte d'urgence** quand le stock d'un groupe passe sous le seuil critique dans un centre (`stock.level.critical` de MS4), avec les donneurs éligibles et compatibles dans le rayon, et offre la recherche de ces donneurs autour d'un point.

Ne fait pas : profils des donneurs (MS1), stocks et seuils (MS4), envoi de notifications (le donneur consulte `GET /geo/alerts/me`). Aucun appel synchrone, aucun événement produit.

## Lancer
Prérequis :
- **PostgreSQL 17** avec la base `damlink_geo` ; les extensions **`cube`** et **`earthdistance`** sont créées par le script `db/geo-indexes.sql` si elles manquent (l'utilisateur `postgres` en a le droit) ;
- mot de passe PostgreSQL **uniquement** par la variable d'environnement **`DAMLINK_GEO_DB_PASSWORD`** (utilisateur `postgres`), jamais dans un fichier suivi ;
- RabbitMQ, Keycloak (realm `damlink`), eureka-server, config-server ; gateway-service pour les appels `/api/v1`.

Démarrage (profil **`dev`**) :
- `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"` depuis ce dossier ;
- ou configuration IntelliJ « geo-service :8087 » (`.run/geo-service 8087.run.xml`) : `DAMLINK_GEO_DB_PASSWORD` doit alors être définie au niveau de l'utilisateur Windows (IntelliJ redémarré).

Arrêt : Ctrl+C dans la fenêtre, ou Stop dans IntelliJ.

Profil `dev` : `DataInitializer` insère les 4 donneurs du contrat §10 si `donor_locations` est vide (1 `donor1` O_NEG ≈ 3 km du centre 1, 2 `donor2` A_POS ≈ 6 km, non éligible pendant 15 jours car ajourné dans MS1, 9001 à Sfax hors rayon, 9002 non éligible). Aucune alerte initiale.

Tests :
- `.\mvnw.cmd clean test`, sans aucun autre composant (ni PostgreSQL, ni RabbitMQ, ni Keycloak) ;
- test IT (profil `it`, base locale, transactions annulées) : `.\mvnw.cmd test "-Dtest=DonorLocationRepositoryIT" "-Dsurefire.failIfNoSpecifiedTests=false"` (exige `DAMLINK_GEO_DB_PASSWORD`).

Swagger UI : http://localhost:8087/swagger-ui.html (bouton **Authorize** : coller un jeton Keycloak).
Collection Postman : [docs/postman/geo-service.postman_collection.json](../../docs/postman/geo-service.postman_collection.json) (prérequis : dossier « 0 · Jetons » de la collection d'infrastructure).

## API (via la Gateway : http://localhost:8090/api/v1)
Tout endpoint : 401 sans jeton ou jeton invalide, 403 sans corps avec un rôle non listé (`@PreAuthorize` sur chaque méthode, vérifié avant tout accès aux données).

| Méthode | URI | Rôles | Codes |
|---|---|---|---|
| GET | `/geo/alerts?status=&page=&size=` | STOCK_MANAGER, COLLECTION_AGENT, ADMIN | 200 (`{content, page}`), 400 `VALIDATION_ERROR`, 401, 403 |
| GET | `/geo/alerts/{id}` | STOCK_MANAGER, COLLECTION_AGENT, ADMIN | 200, 400 (`{id}` non numérique), 401, 403, 404 `NOT_FOUND` |
| PATCH | `/geo/alerts/{id}/status` | STOCK_MANAGER, ADMIN | 200, 400 `VALIDATION_ERROR` / `MALFORMED_JSON`, 401, 403, 404, 409 `INVALID_STATUS_TRANSITION` / `CONCURRENT_UPDATE` |
| GET | `/geo/alerts/me` | DONOR | 200 : alertes `OPEN` dont le donneur est destinataire, d'après le claim `preferred_username` du jeton (jamais un paramètre) ; liste vide si aucune ou si le claim manque (log WARN) ; 401, 403 |
| GET | `/geo/donors/nearby?lat=&lon=&radiusKm=&bloodGroup=` | STOCK_MANAGER, COLLECTION_AGENT, ADMIN | 200, 400 `VALIDATION_ERROR` (lat ∉ [−90, 90], lon ∉ [−180, 180], radiusKm ≤ 0 ou > 100, groupe inconnu, paramètre manquant), 401, 403 |

## Événements
| Produit / consommé | Événement | File (+ `.dlq`) | Effet |
|---|---|---|---|
| consommé | `stock.level.critical` (MS4) | `geo-service.stock.level.critical` | alerte `OPEN` + destinataires, sauf si une alerte `OPEN` existe pour (centre, groupe) ; créée même avec 0 donneur |
| consommé | `donor.registered` (MS1) | `geo-service.donor.registered` | upsert de `DonorLocation` |
| consommé | `donor.updated` (MS1) | `geo-service.donor.updated` | upsert de `DonorLocation` |
| consommé | `donor.eligibility.changed` (MS1) | `geo-service.donor.eligibility.changed` | upsert (`bloodGroup` toléré absent) |

Idempotence : `eventId` dans `processed_events`, même transaction que l'effet. `occurredAt` antérieur au dernier appliqué → ignoré. Champ obligatoire absent → `INVALID_EVENT_PAYLOAD`, 3 tentatives (attentes de 1 s puis 2 s) puis DLQ ; message non désérialisable → DLQ directement. **Aucun événement produit** : une alerte est une information consultée, pas un fait attendu par un autre service (contrat §6).

## Appels synchrones et repli
**Aucun** (contrat §8) : MS7 ne réagit qu'à des faits accomplis, et tout ce dont il a besoin (position et nom du centre, état du donneur) est dans les payloads. Un consommateur RabbitMQ n'appelle donc jamais un autre service, et une panne de MS1 ou de MS4 n'empêche ni la recherche ni la consultation des alertes. Pas de client Feign ni de circuit breaker à prouver.

## Paramètres (Config Server)
`config-repo/geo-service.properties`, lus par `config/GeoProperties` (`@ConfigurationProperties(prefix = "damlink.geo")`, mêmes valeurs par défaut dans le code) :

| Propriété | Valeur | Rôle |
|---|---|---|
| `damlink.geo.default-radius-km` | 10 | rayon des alertes et de `/donors/nearby` sans `radiusKm` |
| `damlink.geo.max-radius-km` | 100 | borne haute de `radiusKm` (au-delà : 400) |
| `damlink.geo.max-recipients` | 50 | nombre maximal de donneurs par recherche et par alerte |

## Règles métier et tests associés
| Règle (contrat) | Test |
|---|---|
| Compatibilité globules rouges §2.1 (O_NEG → {O_NEG}, A_POS → 4 groupes, AB_POS → 8) | `BloodCompatibilityTest` |
| Création d'alerte OPEN + destinataires ; anti-doublon (OPEN existante → rien) ; 0 donneur → alerte quand même ; payload incomplet → `INVALID_EVENT_PAYLOAD` §7.1 | `AlertServiceTest`, `StockLevelCriticalConsumerTest` |
| Clôture OPEN → CLOSED seulement, 409 sinon ; 404 §5 | `AlertServiceTest`, `GeoControllerTest` (PATCH 200 puis 409) |
| `/me` : claim `preferred_username` seulement, alertes OPEN seulement, claim absent → [] | `AlertServiceTest`, `GeoSecurityTest` (donor1 → alerte O_NEG, donor2 → [], alerte CLOSED absente, claim absent → []) |
| Règle de recherche §2.2 (rayon, éligibilité, date, compatibilité, tri, limite) | `NearbyDonorServiceTest`, `DonorLocationRepositoryIT` (O_NEG → donor1 seul ; A_POS → donor1 puis donor2 ; 9001 hors rayon ; 9002 non éligible puis retenu à sa date) |
| Index unique partiel (une alerte OPEN par centre et groupe) | `DonorLocationRepositoryIT` |
| Upsert `DonorLocation`, désordre ignoré, coordonnées partielles → null, `eligibility.changed` sans groupe §7.2 | `DonorLocationServiceTest`, `Donor*ConsumerTest` |
| Idempotence (même `eventId` deux fois → un seul effet) | les 4 `*ConsumerTest` |
| Enveloppe générique, champ inconnu ignoré | `EventDeserializationTest` |
| Erreurs 400 `VALIDATION_ERROR` / `MALFORMED_JSON`, Problem Details §5 | `GeoControllerTest` |
| Sécurité : 401 sans jeton, 403 mauvais rôle, 200 par rôle autorisé, sur les 5 endpoints | `GeoSecurityTest` |
| Actuator : `health` et `info` publics, `metrics` réservé à ADMIN | `ActuatorSecurityTest` |
| Configuration principale chargée en test | `GeoServiceApplicationTests` |

## Choix techniques et limites
**Choix**
- **Plan B `earthdistance`** : PostGIS était prévu, mais inutilisable sur le poste (`postgis-3.dll`, erreur Windows 126). Positions en colonnes `latitude`/`longitude` (`double precision`), sans type spatial Hibernate. Requête native `DonorLocationRepository.findNearby` : `earth_box(ll_to_earth(:lat, :lon), :radiusM) @> ll_to_earth(latitude, longitude)` (sert l'**index GiST** `ix_donor_locations_earth` sur `ll_to_earth(latitude, longitude)`), puis `earth_distance(...) <= :radiusM` pour retirer les coins de la boîte ; tri par distance puis `donor_id`. Terre sphérique : ≈ 3,01 km au lieu de 3,00 km pour donor1. **Migration vers PostGIS limitée au repository** (requête et index du script : `ST_DWithin` / `ST_Distance` sur `geography`) ; domaine, DTO, services, API et événements inchangés.
- **Compatibilité** codée en dur (`BloodCompatibility`, `EnumMap`) : règle médicale stable, pas un paramètre.
- **Anti-doublon par index partiel** `ux_alert_open_center_group (center_id, blood_group) WHERE status = 'OPEN'`, créé par le script rejouable `db/geo-indexes.sql` exécuté après Hibernate (`spring.sql.init.mode=always` + `spring.jpa.defer-datasource-initialization=true`) : garanti par la base même si deux événements sont traités en parallèle.
- **Copie de lecture** : `DonorLocation` est une copie alimentée par les seuls événements de MS1 (référence par identifiant, aucune jointure inter-services) ; les destinataires d'une alerte sont une photographie au moment de sa création.
- `@Version` sur `EmergencyAlert` (clôtures concurrentes → 409 `CONCURRENT_UPDATE`).
- `/me` : identité tirée du jeton dans `AlertService.myAlerts()` (`CurrentUser.username()`), statut `OPEN` filtré par la requête et revérifié dans le service.
- Pas de `@Validated` sur les contrôleurs : la validation intégrée de Spring MVC lève `HandlerMethodValidationException`, traduite en 400 `VALIDATION_ERROR`.
- Profil de test : H2 `MODE=PostgreSQL`, `spring.sql.init.mode=never` (pas d'`earthdistance` en H2), repositories simulés dans les tests de contrôleur ; requêtes spatiales testées sous le profil `it`.
- Pas de console H2 ni d'`EventPublisher`/exemple Feign du modèle (base PostgreSQL, aucune publication, aucun appel synchrone). Messages de log sans accents (console Windows).

**Limites (v1)**
- Payloads `donor.*` : proposés par MS7, adoptés par MS1 au lot B4 ([events.md](../../docs/contracts/events.md) §4.1 et §4.2). Les données de démonstration de MS1 ne publient rien : réinitialiser ensemble MS1 et la table `donor_locations`, sinon les deux copies divergent.
- Pas de notification push : le donneur doit consulter `/geo/alerts/me`.
- Une alerte n'est **pas fermée automatiquement** quand le stock remonte : clôture manuelle (STOCK_MANAGER, ADMIN) ; un événement `stock.level.restored` de MS4 serait l'évolution.
- Pas de recalcul des destinataires ; compatibilité globules rouges seulement ; pas de réponse du donneur ; pas de sites ni de carte des stocks (contrat §12).

## Définition de « terminé » (guide §18)
État à la fin de la phase G-2 (10/12/2026).
- [x] Contrat `docs/contracts/geo-service.md` à jour et identique au code
- [x] Démarre seul ; visible et UP dans Eureka ; `/actuator/health` détaillé (`g1-infra.txt`, `g1-health.json`)
- [x] Toutes les routes passent par la Gateway (`/api/v1/geo/...`)
- [x] Toutes les règles métier du contrat sont implémentées et testées (tableau ci-dessus)
- [x] Sécurité : 401 sans jeton, 403 avec un mauvais rôle ou sur la ressource d'un autre (`/me` ne renvoie que les alertes du donneur du jeton), 200 avec le bon rôle (`GeoSecurityTest`, `g2-matrix.txt`)
- [x] Erreurs au format Problem Details avec un `code` stable (401/403 produits par Spring Security, sans corps)
- [ ] Événements produits conformes au catalogue — **non applicable** : MS7 ne produit aucun événement (contrat §6). Consommateurs idempotents et DLQ testée : [x] (`g1-events.txt`, `g1-dlq-401.txt`, `g2-dlq.txt`)
- [ ] Appels Feign, jeton relayé, circuit breaker et repli — **non applicable** : aucun appel synchrone (contrat §8)
- [x] Paramètres métier lus depuis le Config Server (`damlink.geo.*`, vérifiés en G-2)
- [x] `mvn test` vert sans autre service démarré
- [x] README, Swagger avec Authorize, collection Postman, preuves dans `docs/verification/`
- [x] Aucun secret ni jeton dans Git

## Vérifications (docs/verification/geo-service/)
- G-1 : `g1-tests.txt`, `g1-infra.txt`, `g1-health.json`, `g1-events.txt`, `g1-alert-*.json`, `g1-dlq-401.txt`, `g1-log.txt`, messages `g1-pub-*.json`.
- G-2 : `g2-tests.txt`, `g2-matrix.txt` (matrice réelle 401/403/200), `g2-closure.txt` (clôture 200 puis 409), `g2-demo-ms7.txt` (scénario côté MS7, publication manuelle `g2-pub-critical-oneg.json`), `g2-swagger.txt`, `g2-postman.txt` (Postman CLI, 27 requêtes, 42 assertions), `g2-dlq.txt`, `g2-log.txt`, messages `g2-pub-*.json` ; script de la démonstration de validation : [g2-demo.md](../../docs/verification/geo-service/g2-demo.md).
- Intégration : événements réels de MS1 ([B4-evenements-donneur.txt](../../docs/verification/integration/B4-evenements-donneur.txt)), donneur désactivé ou ajourné et Actuator ([B7a-gateway.txt](../../docs/verification/integration/B7a-gateway.txt)). Résultats des tests à jour : [docs/verification/integration/](../../docs/verification/integration/).

## Historique
| Phase | Changement |
|---|---|
| G-0 | contrat v1.0 / v1.1 |
| G-1 | squelette, plan B earthdistance, domaine, API, consommateurs, tests |
| G-2 | `@PreAuthorize` par rôle, `/me` filtré dans le service, Swagger (`@Operation`, `@ApiResponse`), README, collection Postman, preuves ; contrat v1.3 |
| B7a | Actuator : `metrics` réservé à ADMIN ; `donor2` de démonstration aligné sur MS1 |
