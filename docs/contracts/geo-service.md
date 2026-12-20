# Contrat — geo-service (MS7 · Géo-urgence)

> **Statut : validé**
> Responsable : Amin · Port : 8087 · Base : PostgreSQL 17 (`damlink_geo`) + extensions `cube` / `earthdistance` (§2.3) · Nom Eureka : GEO-SERVICE · Route Gateway : `/api/v1/geo/**`
> Version : 1.4 — 2026-12-18

Les décisions de ce contrat priment sur la fiche MS7 de la conception v2 ; les différences sont listées en §1.1.

---

## 1. Rôle et limites

**Fait** :

- tient une **copie locale** de la position et de l'éligibilité des donneurs (`DonorLocation`), alimentée uniquement par les événements de MS1 ;
- crée une **alerte d'urgence** quand le stock d'un groupe sanguin passe sous le seuil critique dans un centre (événement `stock.level.critical` de MS4), avec la liste des donneurs éligibles et compatibles dans le rayon ;
- offre la **recherche** des donneurs éligibles et compatibles autour d'un point (`earthdistance`, index GiST, voir §2.3).

**Ne fait pas** : les profils des donneurs (MS1), les stocks et les seuils (MS4), l'envoi de notifications (aucun service de notifications : le donneur consulte `GET /geo/alerts/me`). **Aucun appel Feign** : MS7 ne fait que consommer des faits accomplis.

### 1.1 Écarts avec la conception v2

| Conception v2 (fiche MS7) | Contrat v1 | Justification |
|---|---|---|
| Lectures (`/geo/alerts`, `/geo/donors/nearby`) : ADMIN, COLLECTION_AGENT | STOCK_MANAGER **ajouté** (COLLECTION_AGENT et ADMIN conservés) | Le gestionnaire de stock est l'acteur qui vit la pénurie |
| `PATCH /geo/alerts/{id}/status` : ADMIN | STOCK_MANAGER **ajouté** (ADMIN conservé) | Le gestionnaire constate que le stock est reconstitué |
| Paramètre `lng` | `lon` | Abréviation la plus courante avec `lat` (GeoJSON, OSM), et identique au champ `longitude` des payloads |
| Statut `ACTIVE` | `OPEN` (puis `CLOSED`) | Couple ouvert / clos plus clair pour une alerte qu'on clôture |
| Entité `UrgentAlert` | `EmergencyAlert` + `AlertRecipient` | Les destinataires sont des lignes à part (distance, date) pour servir `/alerts/me` sans parcourir une liste embarquée |
| Entité `Place`, `GET /geo/sites/nearby`, carte des stocks | **Hors périmètre v1** | Aucun événement ne fournit aujourd'hui les sites (MS2) ni les centres (MS4) ; la position du centre arrive dans `stock.level.critical` |
| — | `GET /geo/alerts/{id}` ajouté | Détail d'une alerte avec ses destinataires, pour le gestionnaire |

## 2. Entités

Une seule base `damlink_geo` ; les données de MS1 et MS4 sont référencées par identifiant (`donorId`, `centerId`), sans jointure inter-services. Positions en **deux colonnes** `latitude` / `longitude` (`double precision`, degrés décimaux WGS84), sans type spatial Hibernate (§2.3).

### Enums

- `BloodGroup` : `A_POS, A_NEG, B_POS, B_NEG, AB_POS, AB_NEG, O_POS, O_NEG` (recopiée à l'identique du guide §6.2).
- `AlertStatus` : `OPEN`, `CLOSED`. Seule transition : `OPEN → CLOSED` ; `CLOSED` est terminal.

### `DonorLocation` (table `donor_locations`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `donorId` | `Long` | PK, **non généré** | identifiant du donneur dans MS1 |
| `keycloakUsername` | `String` | unique, nullable | `preferred_username` (convention demo-data §4) ; sert à `/alerts/me` |
| `bloodGroup` | `BloodGroup` | non nul | |
| `latitude` | `Double` | nullable | |
| `longitude` | `Double` | nullable, **index GiST** sur `ll_to_earth(latitude, longitude)` | l'une des deux null = pas de position connue (les deux sont alors mises à null) : le donneur n'apparaît dans aucune recherche |
| `eligible` | `boolean` | non nul | tel que publié par MS1 |
| `nextEligibleDate` | `LocalDate` | nullable | |
| `lastEventAt` | `Instant` | non nul | `occurredAt` du dernier événement appliqué (protection contre le désordre) |
| `updatedAt` | `Instant` | non nul | date de la dernière écriture locale |

### `EmergencyAlert` (table `emergency_alerts`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | |
| `centerId` | `Long` | non nul | référence MS4 |
| `centerName` | `String` | non nul | copié de l'événement (affichage sans appel à MS4) |
| `centerLatitude` | `double` | non nul | position du centre au moment de l'alerte |
| `centerLongitude` | `double` | non nul | |
| `bloodGroup` | `BloodGroup` | non nul | groupe **recherché** (celui en pénurie) |
| `compatibleGroups` | `List<BloodGroup>` | non nul | stockée en texte (`"A_POS,A_NEG,O_POS,O_NEG"`, `AttributeConverter`) : liste figée à la création, jamais filtrée en SQL |
| `radiusKm` | `double` | non nul, > 0 | `default-radius-km` à la création |
| `availableUnits` | `int` | non nul | copié de l'événement |
| `threshold` | `int` | non nul | copié de l'événement |
| `status` | `AlertStatus` | non nul | `OPEN` à la création |
| `sourceEventId` | `UUID` | non nul, unique | `eventId` de l'événement `stock.level.critical` à l'origine de l'alerte (traçabilité) |
| `createdAt` | `Instant` | non nul | moment du traitement de l'événement |
| `closedAt` | `Instant` | nullable | |
| `closedReason` | `String` | nullable, ≤ 500 | |
| `version` | `Long` | `@Version` | verrou optimiste (clôtures concurrentes) |

Index **unique partiel** `ux_alert_open_center_group` sur `(center_id, blood_group) WHERE status = 'OPEN'` : une seule alerte ouverte par centre et par groupe, garantie par la base même si deux événements sont traités en parallèle. Hibernate ne sachant pas générer un index partiel, il est créé par un script SQL rejouable (`src/main/resources/db/geo-indexes.sql`, exécuté au démarrage après la création des tables) :

```sql
CREATE EXTENSION IF NOT EXISTS cube;
CREATE EXTENSION IF NOT EXISTS earthdistance;

CREATE UNIQUE INDEX IF NOT EXISTS ux_alert_open_center_group
    ON emergency_alerts (center_id, blood_group)
    WHERE status = 'OPEN';

CREATE INDEX IF NOT EXISTS ix_donor_locations_earth
    ON donor_locations USING gist (ll_to_earth(latitude, longitude));
```

Ordre garanti par `spring.sql.init.mode=always`, `spring.sql.init.schema-locations=classpath:db/geo-indexes.sql` et `spring.jpa.defer-datasource-initialization=true` : Hibernate (`ddl-auto=update`) crée d'abord les tables, puis le script s'exécute (vérifié sur une base vide).

Le test de repository (profil `it`, base locale) vérifie qu'une seconde alerte `OPEN` pour le même couple est refusée, et qu'une nouvelle alerte est acceptée après clôture de la première.

### `AlertRecipient` (table `alert_recipients`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | |
| `alert` | `EmergencyAlert` | `@ManyToOne`, non nul | relation **interne** au service, autorisée |
| `donorId` | `Long` | non nul | référence MS1 |
| `keycloakUsername` | `String` | nullable | copié de `DonorLocation` au moment de l'alerte |
| `distanceKm` | `double` | non nul | arrondi à 0,01 km |
| `notifiedAt` | `Instant` | non nul | = `createdAt` de l'alerte |

Contrainte unique `(alert_id, donor_id)`. Pas de champ « réponse du donneur » en v1 (§12).

### `ProcessedEvent` (table `processed_events`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `eventId` | `UUID` | PK | |
| `type` | `String` | non nul | clé de routage |
| `processedAt` | `Instant` | non nul | |

### 2.1 Compatibilité (globules rouges : besoin → donneurs acceptés)

| Groupe recherché | Groupes donneurs acceptés |
|---|---|
| `O_NEG` | `O_NEG` |
| `O_POS` | `O_POS`, `O_NEG` |
| `A_NEG` | `A_NEG`, `O_NEG` |
| `A_POS` | `A_POS`, `A_NEG`, `O_POS`, `O_NEG` |
| `B_NEG` | `B_NEG`, `O_NEG` |
| `B_POS` | `B_POS`, `B_NEG`, `O_POS`, `O_NEG` |
| `AB_NEG` | `AB_NEG`, `A_NEG`, `B_NEG`, `O_NEG` |
| `AB_POS` | les 8 groupes |

Table codée en dur (`BloodCompatibility`, `EnumMap`) : c'est une règle médicale stable, pas un paramètre. Compatibilité **globules rouges uniquement** en v1 (décision du 09/12) ; la compatibilité plasma (inversée) est ignorée (§12).

### 2.2 Règle d'éligibilité d'une recherche

Un donneur est retenu si, en même temps :

1. `eligible = true` ;
2. `nextEligibleDate` est null **ou** ≤ aujourd'hui (date UTC, `ClockConfig`) ;
3. `latitude` et `longitude` non nulles, `earth_box(ll_to_earth(lat, lon), rayon_m) @> ll_to_earth(latitude, longitude)` (boîte englobante, utilise l'index GiST) **et** `earth_distance(ll_to_earth(lat, lon), ll_to_earth(latitude, longitude)) <= rayon_m` (retire les coins de la boîte) ;
4. `bloodGroup` figure dans la ligne du groupe recherché (§2.1).

Tri par distance croissante (`earth_distance`, en mètres, convertie en km et arrondie à 0,01, `HALF_UP`), puis par `donorId` pour départager ; au plus `damlink.geo.max-recipients` résultats. La même règle sert à `GET /geo/donors/nearby` et à la création d'une alerte.

### 2.3 Base retenue : `cube` + `earthdistance`

La v1 utilise les extensions PostgreSQL **`cube` et `earthdistance`**. **Option écartée : PostGIS**, prévu par la conception, à cause d'un problème d'installation sur le poste (`postgis-3.dll`, erreur Windows 126, décision d'Amin du 10/12). Une migration vers PostGIS ne changerait que le repository : la requête native `DonorLocationRepository.findNearby` (et l'index GiST du script) passerait à `ST_DWithin` / `ST_Distance` sur `geography` ; le domaine, les DTO, les services, l'API et les événements ne changent pas (on peut garder `latitude`/`longitude` et construire le point dans la requête, ou ajouter une colonne `geography` calculée).

Différences assumées avec PostGIS :

- `earthdistance` modélise la Terre comme une **sphère** (rayon 6 378 168 m) et non un ellipsoïde : écart de distance de l'ordre de 0,1 à 0,5 % (≈ 3,01 km au lieu de 3,00 km pour donor1), sans effet sur les règles de démonstration ;
- `ll_to_earth` et `earth_box` exigent les extensions `cube` et `earthdistance` (créées par le script si absentes ; l'utilisateur `postgres` en a le droit) ;
- les tests de repository restent sous le profil `it` contre la base locale (H2 ne connaît pas ces fonctions).

## 3. DTO

Records Java. Une entité n'est jamais exposée. Coordonnées en degrés décimaux WGS84.

### `AlertResponse`

```java
public record AlertResponse(Long id, Long centerId, String centerName, double centerLatitude, double centerLongitude,
                            BloodGroup bloodGroup, List<BloodGroup> compatibleGroups, double radiusKm,
                            int availableUnits, int threshold, AlertStatus status, int recipientCount,
                            Instant createdAt, Instant closedAt) {}
```

```json
{ "id": 3, "centerId": 1, "centerName": "CNTS Tunis",
  "centerLatitude": 36.8065, "centerLongitude": 10.1815, "bloodGroup": "A_POS",
  "compatibleGroups": ["A_POS", "A_NEG", "O_POS", "O_NEG"], "radiusKm": 10.0,
  "availableUnits": 14, "threshold": 15, "status": "OPEN", "recipientCount": 1,
  "createdAt": "2026-12-09T10:00:02Z", "closedAt": null }
```

### `AlertDetailResponse`

`AlertResponse` + la liste des destinataires, triée par distance croissante.

```java
public record AlertDetailResponse(Long id, Long centerId, String centerName, double centerLatitude, double centerLongitude,
                                  BloodGroup bloodGroup, List<BloodGroup> compatibleGroups, double radiusKm,
                                  int availableUnits, int threshold, AlertStatus status, int recipientCount,
                                  Instant createdAt, Instant closedAt, List<RecipientResponse> recipients) {}

public record RecipientResponse(Long donorId, String keycloakUsername, double distanceKm, Instant notifiedAt) {}
```

```json
{ "id": 3, "centerId": 1, "centerName": "CNTS Tunis",
  "centerLatitude": 36.8065, "centerLongitude": 10.1815, "bloodGroup": "A_POS",
  "compatibleGroups": ["A_POS", "A_NEG", "O_POS", "O_NEG"], "radiusKm": 10.0,
  "availableUnits": 14, "threshold": 15, "status": "OPEN", "recipientCount": 1,
  "createdAt": "2026-12-09T10:00:02Z", "closedAt": null,
  "recipients": [
    { "donorId": 1, "keycloakUsername": "donor1", "distanceKm": 3.01, "notifiedAt": "2026-12-09T10:00:02Z" } ] }
```

### `AlertStatusUpdateRequest`

```java
public record AlertStatusUpdateRequest(@NotNull AlertStatus status, @Size(max = 500) String reason) {}
```

```json
{ "status": "CLOSED", "reason": "Stock reconstitué après la collecte du 10/12" }
```

### `MyAlertResponse`

Vue du donneur : ni les autres destinataires, ni les chiffres de stock.

```java
public record MyAlertResponse(Long alertId, String centerName, double centerLatitude, double centerLongitude,
                              BloodGroup bloodGroup, double distanceKm, Instant createdAt) {}
```

```json
{ "alertId": 3, "centerName": "CNTS Tunis",
  "centerLatitude": 36.8065, "centerLongitude": 10.1815, "bloodGroup": "A_POS",
  "distanceKm": 3.01, "createdAt": "2026-12-09T10:00:02Z" }
```

### `NearbyDonorResponse`

```java
public record NearbyDonorResponse(Long donorId, String keycloakUsername, BloodGroup bloodGroup,
                                  double distanceKm, LocalDate nextEligibleDate) {}
```

```json
[ { "donorId": 1, "keycloakUsername": "donor1", "bloodGroup": "O_NEG", "distanceKm": 3.01, "nextEligibleDate": null } ]
```

`donor2`, non éligible dans les données de démonstration (§10), n'apparaît ni ici ni parmi les destinataires.

### Page d'alertes

`GET /geo/alerts` renvoie une `Page<AlertResponse>` sérialisée au format stable de Spring Data (`@EnableSpringDataWebSupport(pageSerializationMode = VIA_DTO)`), pour éviter le JSON instable de `PageImpl` signalé par Spring Data 3.3+ :

```json
{ "content": [ { "id": 3, "...": "AlertResponse" } ],
  "page": { "size": 20, "number": 0, "totalElements": 1, "totalPages": 1 } }
```

## 4. Endpoints

Base : `http://localhost:8090` (via la Gateway). Erreurs au format Problem Details (guide §9), sauf 401 et 403. **Tout endpoint** : 401 sans jeton ou jeton invalide, 403 avec un rôle non listé, tous deux **sans corps** (Spring Security, `@PreAuthorize` sur chaque méthode).

| Méthode | Chemin | Rôles | Contrôle de propriété | Codes | Description |
|---|---|---|---|---|---|
| `GET` | `/api/v1/geo/alerts` | `STOCK_MANAGER`, `COLLECTION_AGENT`, `ADMIN` | — | 200, 400, 401, 403 | paramètres facultatifs `status` (toutes si absent), `page` (0 par défaut), `size` (20 par défaut, 1 à 100) → `Page<AlertResponse>`, tri `createdAt` décroissant |
| `GET` | `/api/v1/geo/alerts/{id}` | `STOCK_MANAGER`, `COLLECTION_AGENT`, `ADMIN` | — | 200, 400, 401, 403, 404 | → `AlertDetailResponse` ; 400 si `{id}` n'est pas numérique (§5) |
| `PATCH` | `/api/v1/geo/alerts/{id}/status` | `STOCK_MANAGER`, `ADMIN` | — | 200, 400, 401, 403, 404, 409 | `AlertStatusUpdateRequest` → `AlertResponse` ; seule cible `CLOSED`, `reason` facultative ; renseigne `closedAt` et `closedReason` |
| `GET` | `/api/v1/geo/alerts/me` | `DONOR` | alertes `OPEN` dont le donneur est destinataire : `AlertRecipient.keycloakUsername` = claim `preferred_username` du jeton, **jamais un paramètre** ; contrôle fait dans `AlertService.myAlerts()` | 200, 401, 403 | → `List<MyAlertResponse>` (tri `createdAt` décroissant ; liste vide si aucune alerte, donneur inconnu ou claim absent, ce dernier cas avec un log WARN) |
| `GET` | `/api/v1/geo/donors/nearby` | `STOCK_MANAGER`, `COLLECTION_AGENT`, `ADMIN` | — | 200, 400, 401, 403 | paramètres `lat`, `lon`, `radiusKm`, `bloodGroup` (ci-dessous) → `List<NearbyDonorResponse>` (règle §2.2, au plus `max-recipients`) |

Total : 5 endpoints.

Paramètres de `/geo/donors/nearby` :

| Paramètre | Obligatoire | Bornes | Remarque |
|---|---|---|---|
| `lat` | oui | −90 … 90 | |
| `lon` | oui | −180 … 180 | |
| `radiusKm` | non | 0 < r ≤ `damlink.geo.max-radius-km` | défaut `damlink.geo.default-radius-km` |
| `bloodGroup` | oui | enum `BloodGroup` | groupe **recherché** ; la réponse contient les donneurs **compatibles** (§2.1), pas seulement ce groupe |

`/geo/alerts/me` est déclaré avant `/geo/alerts/{id}` ; `{id}` est typé `Long`, donc `me` n'y est jamais confondu.

Autorisation : `@PreAuthorize` sur chaque méthode — `hasAnyRole('STOCK_MANAGER','ADMIN','COLLECTION_AGENT')` pour les deux lectures d'alertes et `/donors/nearby`, `hasAnyRole('STOCK_MANAGER','ADMIN')` pour le `PATCH`, `hasRole('DONOR')` pour `/me`. Le rôle est vérifié avant tout accès aux données : un rôle non listé reçoit 403 même sur une alerte inexistante ou déjà `CLOSED`. Le 401 et le 403 sont produits par Spring Security (en-tête `WWW-Authenticate: Bearer`, corps vide), pas par le `GlobalExceptionHandler`. Matrice réelle : `docs/verification/geo-service/g2-matrix.txt`.

**Actuator** : `/actuator/health` et `/actuator/info` publics ; tout autre endpoint exposé (`metrics`) exige le rôle `ADMIN`.

## 5. Règles métier → code d'erreur stable

| Règle | HTTP | `code` |
|---|---|---|
| Champ du corps invalide (Bean Validation) ; paramètre de requête manquant, hors bornes (`lat`, `lon`, `radiusKm`, `page`, `size`) ou valeur d'enum inconnue (`status`, `bloodGroup`) | 400 | `VALIDATION_ERROR` |
| Corps absent ou JSON mal formé (dont valeur d'enum inconnue dans le corps) | 400 | `MALFORMED_JSON` |
| Alerte inexistante | 404 | `NOT_FOUND` |
| Transition interdite : alerte déjà `CLOSED`, ou cible autre que `CLOSED` | 409 | `INVALID_STATUS_TRANSITION` |
| Alerte modifiée entre-temps (`@Version`) | 409 | `CONCURRENT_UPDATE` |
| Événement consommé sans champ obligatoire (côté consommateur, pas de réponse HTTP) | — | `INVALID_EVENT_PAYLOAD` : exception levée, 3 tentatives puis DLQ |

Pour que les erreurs de paramètres de requête portent `VALIDATION_ERROR`, le `GlobalExceptionHandler` de MS7 complète l'annexe A5 avec trois cas (surcharges de `ResponseEntityExceptionHandler` ou `@ExceptionHandler`), tous en 400 `VALIDATION_ERROR` avec la propriété `errors` = liste `{field, message}` :

| Exception (Spring) | Cas déclencheur |
|---|---|
| `MethodArgumentTypeMismatchException` | valeur non convertible : `status=FOO`, `bloodGroup=X`, `lat=abc`, `{id}` non numérique |
| `MissingServletRequestParameterException` | paramètre obligatoire absent : `lat`, `lon` ou `bloodGroup` |
| `HandlerMethodValidationException` | contrainte violée sur un `@RequestParam` : `@DecimalMin`/`@DecimalMax` de `lat`, `lon`, `radiusKm`, `page` ≥ 0, `size` de 1 à 100 |

La borne `radiusKm ≤ max-radius-km` dépend de la configuration : elle est contrôlée dans le service et levée sous la forme d'une exception de validation dédiée, elle aussi traduite en 400 `VALIDATION_ERROR`.

## 6. Événements produits

**Aucun en v1.** Une alerte est une information consultée (`/geo/alerts/me`), pas un fait attendu par un autre service.

## 7. Événements consommés

Files déclarées par MS7, liées à l'exchange `damlink.events`, chacune avec sa `<file>.dlq` (`damlink.events.dlx`). Idempotence : `eventId` dans `processed_events`, **dans la même transaction** que le traitement ; un `eventId` déjà vu est acquitté sans effet. Échec : 3 tentatives (attentes de 1 s puis 2 s) puis DLQ. Un message non désérialisable (valeur d'enum inconnue, JSON invalide) finit aussi en DLQ.

| File | Événement | Effet | Idempotence |
|---|---|---|---|
| `geo-service.stock.level.critical` | `stock.level.critical` (MS4) | crée une alerte `OPEN` et ses destinataires, sauf si une alerte `OPEN` existe déjà pour (`centerId`, `bloodGroup`) | `processed_events` + index unique partiel |
| `geo-service.donor.registered` | `donor.registered` (MS1) | upsert de `DonorLocation` | `processed_events` + `lastEventAt` |
| `geo-service.donor.updated` | `donor.updated` (MS1) | upsert de `DonorLocation` | `processed_events` + `lastEventAt` |
| `geo-service.donor.eligibility.changed` | `donor.eligibility.changed` (MS1) | upsert de `DonorLocation` | `processed_events` + `lastEventAt` |

### 7.1 `stock.level.critical` — payload validé (producteur MS4)

```json
{ "centerId": 1, "centerName": "CNTS Tunis",
  "latitude": 36.8065, "longitude": 10.1815, "bloodGroup": "O_NEG",
  "availableUnits": 9, "threshold": 10, "detectedAt": "2026-12-09T10:00:00Z" }
```

Tous les champs sont obligatoires (absent → `INVALID_EVENT_PAYLOAD`) ; `productType`, s'il est ajouté par MS4, est ignoré ; tout autre champ inconnu est ignoré.

Effet :

1. Une alerte `OPEN` existe pour (`centerId`, `bloodGroup`) → **aucun nouvel effet**, log INFO (anti-doublon) ; l'événement est marqué traité.
2. Sinon : création d'une alerte `OPEN` avec `radiusKm` = `default-radius-km`, `compatibleGroups` = ligne §2.1, `centerLatitude`/`centerLongitude` = (`latitude`, `longitude`), `sourceEventId` = `eventId` ; recherche des donneurs (règle §2.2) autour du centre ; un `AlertRecipient` par donneur (`notifiedAt` = `createdAt`). L'alerte est créée **même avec 0 destinataire** (le gestionnaire voit qu'aucun donneur n'est disponible).
3. Deux événements traités en parallèle pour le même couple : le second viole l'index partiel, la transaction est annulée, la nouvelle tentative tombe dans le cas 1.

`detectedAt` n'est pas stocké en v1 (journalisé seulement) : `createdAt` date la création de l'alerte par MS7.

### 7.2 `donor.registered`, `donor.updated`, `donor.eligibility.changed` — payload validé (producteur MS1)

Payload défini par MS7, adopté tel quel et produit par MS1 depuis le lot B4 (vérifié de bout en bout : [B4-evenements-donneur.txt](../verification/integration/B4-evenements-donneur.txt)). Même payload pour les trois événements : l'**état courant** du donneur, ce qui rend chaque événement suffisant à lui seul.

```json
{ "donorId": 1, "keycloakUsername": "donor1", "bloodGroup": "O_NEG",
  "latitude": 36.8335, "longitude": 10.1815, "eligible": true,
  "nextEligibleDate": null, "occurredAt": "2026-12-09T09:00:00Z" }
```

| Champ | Type | Obligatoire | Remarque |
|---|---|---|---|
| `donorId` | entier | oui | identifiant MS1 |
| `keycloakUsername` | texte | non | `preferred_username` du compte du donneur ; null si le donneur n'a pas de compte |
| `bloodGroup` | `BloodGroup` | oui pour `registered`/`updated` | toujours émis par MS1 ; toléré absent dans `eligibility.changed` : la valeur connue est conservée |
| `latitude` | décimal | non | l'une des deux absente → `latitude` et `longitude` mises à null |
| `longitude` | décimal | non | comme `latitude` |
| `eligible` | booléen | oui | `false` pour un donneur désactivé dans MS1 |
| `nextEligibleDate` | date ISO | non | null sans contrainte connue, en cas d'ajournement permanent ou de désactivation |
| `occurredAt` | instant UTC | oui | moment du fait dans MS1 |

Effet :

- **upsert** de `DonorLocation` par `donorId` (création si inconnu, sinon remplacement des champs) ; `lastEventAt` = `occurredAt` ;
- `occurredAt` **antérieur** à `lastEventAt` → événement ignoré (désordre), log INFO, marqué traité ;
- `donor.eligibility.changed` pour un donneur **inconnu** et **sans** `bloodGroup` → log WARN, acquitté sans effet (le `donor.registered` suivant créera la ligne) ;
- champ obligatoire absent (`donorId`, `eligible`, `occurredAt`, ou `bloodGroup` dans `registered`/`updated`) → `INVALID_EVENT_PAYLOAD`, 3 tentatives puis DLQ ;
- **pas de recalcul** des alertes déjà créées : la liste des destinataires est une photographie au moment de l'alerte.

Le même payload est reporté dans [events.md](events.md) §4.1 et §4.2.

## 8. Appels Feign

**Aucun.** MS7 ne réagit qu'à des faits accomplis : tout ce dont il a besoin (position du centre, état du donneur) est dans les payloads (règle d'or 5).

## 9. Paramètres Config Server

Fichier `config-repo/geo-service.properties`, lu avec `@ConfigurationProperties(prefix = "damlink.geo")`. Les trois paramètres sont servis par le Config Server ; les **mêmes valeurs par défaut** restent dans le code.

| Propriété | Valeur par défaut | Rôle |
|---|---|---|
| `damlink.geo.default-radius-km` | `10` | rayon des alertes et de `/donors/nearby` sans `radiusKm` |
| `damlink.geo.max-radius-km` | `100` | borne haute de `radiusKm` (au-delà : 400 `VALIDATION_ERROR`) |
| `damlink.geo.max-recipients` | `50` | nombre maximal de donneurs retenus par recherche et par alerte |

## 10. Données de démonstration

`DataInitializer` (profil `dev`), qui n'insère que si `donor_locations` est vide. Centre de référence : centre 1 de MS4, Tunis (36.8065, 10.1815). **Aucune alerte initiale** : les alertes naissent d'un `stock.level.critical`.

| `donorId` | `keycloakUsername` | Groupe | Éligible | `nextEligibleDate` | Position | Distance au centre 1 |
|---|---|---|---|---|---|---|
| 1 | `donor1` | `O_NEG` | oui | null | (36.8335, 10.1815) | ≈ 3,0 km |
| 2 | `donor2` | `A_POS` | **non** (ajourné dans MS1) | aujourd'hui + 15 j | (36.8065, 10.2488) | ≈ 6,0 km |
| 9001 | null (sans compte Keycloak) | `O_NEG` | oui | null | Sfax (34.7406, 10.7603) | ≈ 230 km, hors rayon |
| 9002 | null | `O_NEG` | **non** | aujourd'hui + 30 j | (36.8200, 10.1700) | ≈ 1,8 km |

Les identifiants 9001 et 9002 n'existent que dans MS7 (donneurs de test des règles « hors rayon » et « non éligible ») ; la plage 9000+ est réservée à cet usage et n'est jamais attribuée par MS1 en démonstration.

Résultats attendus pour un `stock.level.critical` du centre 1 :

| Groupe recherché | Destinataires | Raison des exclusions |
|---|---|---|
| `O_NEG` | `donor1` seul | donor2 incompatible (A_POS), 9001 hors rayon, 9002 non éligible |
| `A_POS` | `donor1` (3,0 km) | donor2 et 9002 non éligibles, 9001 hors rayon |

**Scénario de démonstration retenu** (décision du 09/12) : pénurie `O_NEG` au centre 1 (CNTS Tunis) → l'alerte est vue par `donor1` (O_NEG, ≈ 3 km) dans `GET /geo/alerts/me`, et **pas** par `donor2` (A_POS, incompatible).

## 11. Historique des versions

| Date | Version | Auteur | Changement |
|---|---|---|---|
| 2026-12-09 | 1.0 | Amin | création du contrat (G-0), payloads `donor.*` proposés à MS1 |
| 2026-12-09 | 1.1 | Amin | relecture : COLLECTION_AGENT en lecture, ADMIN peut clôturer, limites v1, script de l'index partiel, scénario de démo O_NEG ; statut « relu » |
| 2026-12-10 | 1.2 | Amin | G-1, plan B : PostGIS remplacé par `cube`/`earthdistance` (§2.3) ; positions en colonnes `latitude`/`longitude` ; règle §2.2 et script d'index réécrits en conséquence ; API et événements inchangés |
| 2026-12-10 | 1.3 | Amin | G-2, relu : `@PreAuthorize` par rôle conforme au §4 et matrice réelle 401/403/200 ; `/me` filtré dans le service sur `preferred_username` (WARN si claim absent) ; écarts de G-1 reportés (§11.1) ; §9 : paramètres servis par le Config Server |
| 2026-12-14 | 1.3 | Amin | lot B4 (`f2027e7`) : payloads `donor.*` adoptés et produits par MS1, sans changement dans MS7 |
| 2026-12-18 | 1.3 | Amin | lot B7a (`bb1ca38`) : `donor2` non éligible dans les données de démonstration, comme dans MS1 ; Actuator réservé à `ADMIN` sauf `health` et `info` |
| 2026-12-18 | 1.4 | Amin | lot B7b : contrat validé et aligné sur le code : tableau des endpoints (chemins complets), `page` parmi les paramètres validés, attentes entre tentatives (1 s puis 2 s), payloads `donor.*` validés (§7.2), `cube`/`earthdistance` base retenue en v1 (§2.3), exemples alignés sur la démonstration, Actuator ; aucun changement d'API |

### 11.1 Écarts relevés et traitement (sans changement d'API)

| Sujet | Constat | Traitement |
|---|---|---|
| `GET /geo/alerts/{id}` avec `{id}` non numérique | 400 `VALIDATION_ERROR` (déjà prévu au §5) mais absent de la colonne Codes du §4 | §4 corrigé : 200, 400, 401, 403, 404 |
| Distances | `earthdistance` (sphère) donne 3,01 km pour donor1 et 6,00 km pour donor2 (§2.3) | exemples du §3 corrigés (v1.4) ; mesures dans `docs/verification/geo-service/` |
| Nom du centre | MS4 publie « CNTS Tunis » (demo-data §2) ; MS7 recopie `centerName` tel que reçu | exemples corrigés (v1.4) |
| Identifiants d'alerte | non contigus (séquence PostgreSQL : toute transaction annulée consomme un numéro, par exemple les tests IT du profil `it` qui tournent sur la même base, ou un doublon refusé par l'index partiel) | sans effet fonctionnel ; ne jamais coder un identifiant en dur (la collection Postman le lit dans la liste) |
| Profil de test | H2 `MODE=PostgreSQL` et `spring.sql.init.mode=never` au lieu de `MODE=MySQL` (guide §13.2) | écart au guide justifié par la base PostgreSQL ; requêtes spatiales testées sous le profil `it` |
| Payloads `donor.*` | proposés par MS7, d'abord vérifiés par publication manuelle | soldé au lot B4 : adoptés et produits par MS1 (§7.2) |

## 12. Limites et évolutions

Décisions de la relecture du 09/12 :

| Sujet | Décision v1 | Évolution possible |
|---|---|---|
| Rôles de lecture | STOCK_MANAGER, COLLECTION_AGENT (mobilise les donneurs), ADMIN | — |
| Clôture d'une alerte | STOCK_MANAGER et ADMIN, **manuelle** par `PATCH /geo/alerts/{id}/status` | fermeture automatique sur un événement MS4 `stock.level.restored` (à définir par MS4) |
| Réponse du donneur (« je viens ») | **hors v1** : aucun champ ni endpoint | champ de réponse sur `AlertRecipient` et `PATCH /geo/alerts/{id}/response` (DONOR) |
| Compatibilité | globules rouges uniquement (§2.1) | compatibilité plasma (inversée) selon le type de produit |
| Destinataires | photographie au moment de l'alerte, pas de recalcul | recalcul quand un donneur devient éligible ou se déplace |
| Base spatiale | `cube` + `earthdistance` (§2.3) | passage à PostGIS : changement du repository uniquement |
| `Place`, `/geo/sites/nearby`, carte des stocks | hors v1 (§1.1) | nécessiteraient des événements de MS2 et MS4 sur les sites et centres |
