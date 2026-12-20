# Contrat — stock-service (MS4 · Stock)

> **Statut : validé**
> Responsable : Amin · Port : 8084 · Base : MySQL `damlink_stock` · Nom Eureka : `stock-service`
> Version : 1.2 — 2026-12-19

On code contre ce contrat ; toute modification passe par une ligne dans l'historique (§11) et est annoncée à MS3, MS5 et MS7.
La quarantaine se fait uniquement par `PATCH /units/{code}/status`.

---

## 1. Rôle et limites

**Fait** : inventaire des produits sanguins qualifiés par centre de stockage, contrôle des péremptions, commandes des hôpitaux, réservation FEFO, délivrance, quarantaine et destruction, journal des mouvements, alerte de stock critique vers MS7.
**Ne fait pas** : ni patients, ni compatibilité receveur, ni transfusions (MS5) ; ni analyses (MS3) ; ni recherche de donneurs (MS7). Aucune substitution de groupe sanguin : la compatibilité patient relève de MS5.

### 1.1 Enums (UPPER_SNAKE_CASE, `@Enumerated(EnumType.STRING)`)

| Enum | Valeurs |
|---|---|
| `BloodGroup` | `A_POS, A_NEG, B_POS, B_NEG, AB_POS, AB_NEG, O_POS, O_NEG` (guide §6.2, recopiée à l'identique) |
| `ProductType` | `RED_CELLS` (42 j), `PLASMA` (365 j), `PLATELETS` (5 j) — durée de conservation par défaut après `collectedAt`, propriété `damlink.stock.shelf-life-days.<TYPE>` |
| `Urgency` | `NORMAL, URGENT, VITAL` |
| `UnitStatus` | `AVAILABLE, RESERVED, DELIVERED, TRANSFUSED, QUARANTINED, EXPIRED, DESTROYED` |
| `OrderStatus` | `PENDING, RESERVED, DELIVERED, REJECTED, CANCELLED` |
| `MovementType` | `ENTRY, RESERVATION, RELEASE, DELIVERY, TRANSFUSION, QUARANTINE, QUARANTINE_LIFTED, EXPIRY, DESTRUCTION` |

**Périmée** : une unité est périmée si `expiryDate < aujourd'hui`, « aujourd'hui » étant la date du jour dans le fuseau `Africa/Tunis` (la péremption est une date civile locale, pas un instant UTC).

### 1.2 Automate des unités (`UnitStatus`)

Ligne = statut d'origine, colonne = destination ; chaque case autorisée donne son déclencheur et le `MovementType` journalisé. Toute case vide → **409 `INVALID_STATUS_TRANSITION`**.

| De \ Vers | AVAILABLE | RESERVED | DELIVERED | TRANSFUSED | QUARANTINED | EXPIRED | DESTROYED |
|---|---|---|---|---|---|---|---|
| *(aucun)* | `bag.qualified` · ENTRY | | | | | | |
| **AVAILABLE** | | réservation d'une commande (gestionnaire) · RESERVATION | | | manuel (PATCH unité) · QUARANTINE | tâche de péremption · EXPIRY | manuel (PATCH unité) · DESTRUCTION |
| **RESERVED** | annulation (hôpital), rejet ou libération (gestionnaire) · RELEASE | | délivrance (gestionnaire) · DELIVERY | | manuel (PATCH unité), ligne de commande **gardée** · QUARANTINE | tâche de péremption, ligne gardée · EXPIRY | |
| **DELIVERED** | | | | `transfusion.recorded` · TRANSFUSION | | | |
| **QUARANTINED** | levée manuelle si l'unité n'est dans aucune commande `RESERVED` · QUARANTINE_LIFTED | levée manuelle si l'unité est encore dans une commande `RESERVED` · QUARANTINE_LIFTED | | | | | manuel (PATCH unité) · DESTRUCTION |
| **EXPIRED** | | | | | | | manuel (PATCH unité) · DESTRUCTION |
| **TRANSFUSED** | *terminal* | | | | | | |
| **DESTROYED** | *terminal* | | | | | | |

Règles complémentaires :

- `PATCH /units/{code}/status` n'accepte que les cibles `QUARANTINED`, `AVAILABLE` (= levée de quarantaine, seulement depuis `QUARANTINED`) et `DESTROYED` ; toute autre cible → 409 `INVALID_STATUS_TRANSITION`. Le statut réel après une levée (`AVAILABLE` ou `RESERVED`) est calculé par le service, pas choisi par le client.
- Levée de quarantaine d'une unité périmée → 409 `UNIT_EXPIRED` (puis destruction). La tâche de péremption ne touche que `AVAILABLE` et `RESERVED` : une unité en quarantaine y reste jusqu'à décision manuelle.
- Unité `RESERVED` mise en quarantaine ou périmée : sa ligne de commande est gardée, la commande reste `RESERVED` et sa délivrance est **bloquée** (409 `UNIT_NOT_DELIVERABLE`) tant que le gestionnaire n'a pas levé la quarantaine ou libéré la commande (`RESERVED → PENDING`). À la libération, les lignes sont supprimées : les unités `RESERVED` repassent `AVAILABLE`, les unités `QUARANTINED`, `EXPIRED` ou `DESTROYED` gardent leur statut.
- Une unité reçue déjà périmée par `bag.qualified` est créée `AVAILABLE` puis passée `EXPIRED` par la tâche suivante ; elle n'entre jamais dans le niveau de stock (non périmée exigée).

### 1.3 Automate des commandes (`OrderStatus`)

| De → Vers | Qui | Motif (`reason`) | Effet sur les unités |
|---|---|---|---|
| *(création)* → PENDING | HOSPITAL (`POST /orders`) | — | aucun : contrôle de stock seulement |
| PENDING → RESERVED | STOCK_MANAGER | facultatif | réservation FEFO de `quantity` unités, tout ou rien |
| RESERVED → DELIVERED | STOCK_MANAGER | facultatif | unités `RESERVED → DELIVERED`, `deliveredToHospitalId` renseigné, lignes gardées |
| RESERVED → PENDING | STOCK_MANAGER | **obligatoire** | libération (lignes supprimées) pour re-préparer |
| PENDING → REJECTED, RESERVED → REJECTED | STOCK_MANAGER | **obligatoire** | libération si `RESERVED` |
| PENDING → CANCELLED, RESERVED → CANCELLED | HOSPITAL propriétaire **seulement** | facultatif | libération si `RESERVED` |

`DELIVERED`, `REJECTED`, `CANCELLED` sont terminaux. Toute autre transition (y compris vers le statut courant) → 409 `INVALID_STATUS_TRANSITION`. Un STOCK_MANAGER qui demande `CANCELLED` reçoit aussi 409 `INVALID_STATUS_TRANSITION` : il utilise `REJECTED` avec un motif. Le motif est stocké dans `statusReason` et dans les mouvements.

**Réservation FEFO** : unités `AVAILABLE`, non périmées, de même centre, même `bloodGroup`, même `productType`, triées par `expiryDate` croissante puis `id` croissant ; s'il y en a moins que `quantity` → 409 `INSUFFICIENT_STOCK`, commande laissée `PENDING`, rien n'est réservé (jamais de réservation partielle : un hôpital ne peut pas transfuser une demi-commande vitale sans le savoir).

## 2. Entités

Base MySQL propre au service. Aucune donnée d'un autre service en `@ManyToOne` : hôpitaux (MS5) et dons (MS2) par identifiant. Les `@ManyToOne` ci-dessous sont internes à MS4.

### `StorageCenter` (table `storage_center`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | |
| `code` | `String` | unique, non nul | `CNTS-TUNIS` |
| `name` | `String` | non nul | |
| `city` | `String` | non nul | |
| `latitude`, `longitude` | `double` | non nuls | obligatoires : publiés dans `stock.level.critical` |
| `active` | `boolean` | non nul, défaut `true` | un centre inactif n'accepte ni commande ni entrée |

### `BloodUnit` (table `blood_unit`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | |
| `code` | `String` | unique, non nul, `DL-AAAA-NNNNNN` | = `bagCode` de MS2/MS3 |
| `donationId` | `Long` | non nul | référence MS2, sans jointure |
| `bloodGroup` | `BloodGroup` | non nul | |
| `productType` | `ProductType` | non nul | |
| `collectedAt`, `qualifiedAt` | `Instant` | non nuls | |
| `expiryDate` | `LocalDate` | non nul | périmée si `< aujourd'hui` (§1.1) |
| `status` | `UnitStatus` | non nul | §1.2 |
| `center` | `StorageCenter` | `@ManyToOne`, non nul | interne au service |
| `deliveredToHospitalId` | `Long` | nul sauf après délivrance | référence MS5 ; sert au contrôle d'accès HOSPITAL |
| `createdAt`, `updatedAt` | `Instant` | non nuls | |
| `version` | `Long` | `@Version` | première barrière contre la double réservation |

Index : `(status, blood_group, product_type, expiry_date)` pour la réservation FEFO ; `(center_id, blood_group, status)` pour le niveau de stock.

### `HospitalOrder` (table `hospital_order`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | |
| `hospitalId` | `Long` | non nul | **claim `hospital_id`**, jamais le corps |
| `createdBy` | `String` | non nul | claim `sub` |
| `centerId` | `Long` | non nul | défaut `damlink.stock.default-center-id` ; identifiant interne (pas de `@ManyToOne` pour garder la commande légère) |
| `bloodGroup`, `productType` | enums | non nuls | |
| `quantity` | `int` | 1..50 | |
| `urgency` | `Urgency` | non nul | |
| `status` | `OrderStatus` | non nul | §1.3 |
| `statusReason` | `String` | ≤ 500 | dernier motif |
| `note` | `String` | ≤ 500, facultatif | texte libre de l'hôpital |
| `createdAt`, `updatedAt` | `Instant` | non nuls | |
| `reservedAt`, `deliveredAt` | `Instant` | nuls tant que non atteints | `reservedAt` remis à nul à la libération |
| `version` | `Long` | `@Version` | |

### `OrderLine` (table `order_line`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK | |
| `order` | `HospitalOrder` | `@ManyToOne`, non nul | |
| `unit` | `BloodUnit` | `@ManyToOne`, non nul, **UNIQUE `unit_id`** | seconde barrière contre la double réservation |
| `assignedAt` | `Instant` | non nul | |

Supprimée à la libération (annulation, rejet, `RESERVED → PENDING`), gardée à la délivrance (traçabilité unité ↔ hôpital). Une unité délivrée garde donc sa ligne pour toujours, ce qui rend l'unicité compatible avec l'historique.

### `StockMovement` (table `stock_movement`) — journal, jamais modifié ni supprimé

| Champ | Type | Remarque |
|---|---|---|
| `id` | `Long` | PK |
| `unitId`, `unitCode` | `Long`, `String` | code recopié pour une lecture sans jointure |
| `type` | `MovementType` | |
| `fromStatus`, `toStatus` | `UnitStatus` | `fromStatus` nul pour ENTRY |
| `orderId` | `Long` | nul hors commande |
| `reason` | `String` | motif saisi, ou nul |
| `actor` | `String` | `sub` de l'utilisateur, `system` (tâche, démarrage) ou `event:<type>` (consommateur) |
| `occurredAt` | `Instant` | |

### `StockLevelAlertState` (table `stock_level_alert_state`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK | |
| `centerId`, `bloodGroup` | `Long`, `BloodGroup` | **UNIQUE (center_id, blood_group)** | |
| `belowThreshold` | `boolean` | non nul | `true` = alerte déjà émise ou état initial sous le seuil |
| `lastNotifiedAt` | `Instant` | nul si jamais publié | |

### `ProcessedEvent` (table `processed_events`)

`eventId` (UUID, PK), `type`, `processedAt` — guide §8.

## 3. DTO

Records Java. Dates `LocalDate` (`2026-12-09`) et `Instant` UTC. Les listes paginées suivent le format Spring Data « via DTO » (`@EnableSpringDataWebSupport(pageSerializationMode = VIA_DTO)`), choisi parce qu'il est stable et documenté, contrairement à la sérialisation brute de `PageImpl` :

```json
{ "content": [ ... ], "page": { "size": 20, "number": 0, "totalElements": 37, "totalPages": 2 } }
```

### `UnitResponse`

```java
public record UnitResponse(Long id, String code, Long donationId, BloodGroup bloodGroup, ProductType productType,
                           Instant collectedAt, Instant qualifiedAt, LocalDate expiryDate, boolean expired,
                           UnitStatus status, Long centerId, String centerCode, Long deliveredToHospitalId,
                           Instant updatedAt) {}
```

```json
{ "id": 3, "code": "DL-2026-900003", "donationId": 9003, "bloodGroup": "O_POS", "productType": "RED_CELLS",
  "collectedAt": "2026-12-01T08:30:00Z", "qualifiedAt": "2026-12-02T10:00:00Z", "expiryDate": "2027-01-12",
  "expired": false, "status": "DELIVERED", "centerId": 1, "centerCode": "CNTS-TUNIS", "deliveredToHospitalId": 1,
  "updatedAt": "2026-12-08T14:00:00Z" }
```

`expired` est calculé (§1.1) pour que MS5 n'ait pas à refaire le calcul de fuseau.

### `UnitStatusUpdateRequest`

```java
public record UnitStatusUpdateRequest(@NotNull UnitStatus status, @NotBlank @Size(max = 500) String reason) {}
```

```json
{ "status": "QUARANTINED", "reason": "Hémolyse visible à l'inspection" }
```

Motif toujours obligatoire : ces trois actions sont manuelles et doivent être justifiées dans le journal.

### `StockLevelResponse`

```java
public record StockLevelResponse(Long centerId, String centerCode, BloodGroup bloodGroup,
                                 int available, int threshold, boolean critical) {}
```

```json
{ "centerId": 1, "centerCode": "CNTS-TUNIS", "bloodGroup": "O_NEG", "available": 11, "threshold": 10, "critical": false }
```

`available` = unités `AVAILABLE` non périmées du centre et du groupe, tous types de produit (même définition que §6) ; `critical` = `available < threshold`.

### `CenterResponse`

```java
public record CenterResponse(Long id, String code, String name, String city, double latitude, double longitude, boolean active) {}
```

```json
{ "id": 1, "code": "CNTS-TUNIS", "name": "CNTS Tunis", "city": "Tunis", "latitude": 36.8065, "longitude": 10.1815, "active": true }
```

### `CreateOrderRequest`

```java
public record CreateOrderRequest(@NotNull BloodGroup bloodGroup, @NotNull ProductType productType,
                                 @Min(1) @Max(50) int quantity, @NotNull Urgency urgency,
                                 Long centerId, @Size(max = 500) String note) {}
```

```json
{ "bloodGroup": "O_NEG", "productType": "RED_CELLS", "quantity": 2, "urgency": "VITAL", "centerId": 1, "note": "Bloc opératoire 3" }
```

Pas de `hospitalId` : il vient du claim. `centerId` absent → `damlink.stock.default-center-id`.

### `OrderResponse`

```java
public record OrderResponse(Long id, Long hospitalId, Long centerId, BloodGroup bloodGroup, ProductType productType,
                            int quantity, Urgency urgency, OrderStatus status, String statusReason, String note,
                            List<OrderLineResponse> lines, Instant createdAt, Instant reservedAt,
                            Instant deliveredAt, Instant updatedAt) {}
public record OrderLineResponse(String unitCode, LocalDate expiryDate) {}
```

```json
{ "id": 2, "hospitalId": 1, "centerId": 1, "bloodGroup": "O_NEG", "productType": "RED_CELLS", "quantity": 2,
  "urgency": "VITAL", "status": "RESERVED", "statusReason": null, "note": "Bloc opératoire 3",
  "lines": [ { "unitCode": "DL-2026-900010", "expiryDate": "2026-12-20" }, { "unitCode": "DL-2026-900011", "expiryDate": "2026-12-22" } ],
  "createdAt": "2026-12-09T09:15:00Z", "reservedAt": "2026-12-09T09:20:00Z", "deliveredAt": null, "updatedAt": "2026-12-09T09:20:00Z" }
```

### `OrderStatusUpdateRequest`

```java
public record OrderStatusUpdateRequest(@NotNull OrderStatus status, @Size(max = 500) String reason) {}
```

```json
{ "status": "REJECTED", "reason": "Commande en double" }
```

Le caractère obligatoire du motif dépend de la transition (§1.3) : contrôlé dans le service, absent → 400 `VALIDATION_ERROR` avec `errors: [{ "field": "reason", ... }]`.

### `MovementResponse`

```java
public record MovementResponse(Long id, String unitCode, MovementType type, UnitStatus fromStatus, UnitStatus toStatus,
                               Long orderId, String reason, String actor, Instant occurredAt) {}
```

```json
{ "id": 57, "unitCode": "DL-2026-900010", "type": "RESERVATION", "fromStatus": "AVAILABLE", "toStatus": "RESERVED",
  "orderId": 2, "reason": null, "actor": "5b1c0c9e-8d0a-4f7e-9a51-0c6f3e2a1b77", "occurredAt": "2026-12-09T09:20:00Z" }
```

## 4. Endpoints

Base : `http://localhost:8090` (via la Gateway). Tous les endpoints exigent un jeton.

| Méthode | Chemin | Rôles | Contrôle de propriété | Codes | Description |
|---|---|---|---|---|---|
| `GET` | `/api/v1/units` | `STOCK_MANAGER` | — | 200, 400, 401, 403 | filtres facultatifs `bloodGroup`, `status`, `productType`, `centerId` ; pagination `page`, `size`, `sort` → page de `UnitResponse` (20 par page, tri par défaut `expiryDate,asc`) |
| `GET` | `/api/v1/units/summary` | `STOCK_MANAGER` | — | 200, 400, 401, 403, 404 | `centerId` facultatif → `List<StockLevelResponse>` : 8 lignes par centre ; sans `centerId`, tous les centres actifs |
| `GET` | `/api/v1/units/{code}` | `STOCK_MANAGER`, `HOSPITAL` (appel MS5 avec jeton relayé) | HOSPITAL : `deliveredToHospitalId` = claim `hospital_id`, sinon 403 `FORBIDDEN` | 200, 401, 403, 404 | → `UnitResponse` |
| `GET` | `/api/v1/units/{code}/movements` | `STOCK_MANAGER` | — | 200, 401, 403, 404 | → `List<MovementResponse>` par `occurredAt` croissant (peu de lignes par unité : pas de pagination) |
| `PATCH` | `/api/v1/units/{code}/status` | `STOCK_MANAGER` | — | 200, 400, 401, 403, 404, 409 | `UnitStatusUpdateRequest` → `UnitResponse` ; cibles `QUARANTINED`, `AVAILABLE`, `DESTROYED` (§1.2) |
| `POST` | `/api/v1/orders` | `HOSPITAL` | `hospitalId` = claim `hospital_id` ; `createdBy` = `sub` | 201, 400, 401, 403, 409, 503 | `CreateOrderRequest` → `OrderResponse` + `Location: /api/v1/orders/{id}` ; vérification active (§8) : 401, 403 et autres 4xx de MS5 relayés, 503 si MS5 est indisponible |
| `GET` | `/api/v1/orders` | `HOSPITAL`, `STOCK_MANAGER` | HOSPITAL : ses commandes seulement, filtre `hospitalId` remplacé par son claim ; STOCK_MANAGER : toutes | 200, 400, 401, 403 | filtres facultatifs `status`, `hospitalId`, `bloodGroup`, `urgency` ; pagination `page`, `size`, `sort` → page de `OrderResponse` (20 par page, tri par défaut `createdAt,desc`) |
| `GET` | `/api/v1/orders/{id}` | `HOSPITAL`, `STOCK_MANAGER` | HOSPITAL : propriétaire seulement, sinon 403 `FORBIDDEN` | 200, 400, 401, 403, 404 | → `OrderResponse` |
| `PATCH` | `/api/v1/orders/{id}/status` | `STOCK_MANAGER`, `HOSPITAL` | HOSPITAL : propriétaire **et** cible `CANCELLED` seulement, sinon 403 `FORBIDDEN` | 200, 400, 401, 403, 404, 409 | `OrderStatusUpdateRequest` → `OrderResponse` (§1.3) ; STOCK_MANAGER vers `CANCELLED` : 409 `INVALID_STATUS_TRANSITION` |
| `GET` | `/api/v1/centers` | tout utilisateur authentifié | — | 200, 401 | → `List<CenterResponse>` (quelques centres : pas de pagination) |

Total : 10 endpoints.

Erreurs d'accès :

- **401** (jeton absent ou invalide) et **403 pour un rôle non autorisé** : produits par Spring Security, **sans corps** ;
- **403 de propriété** : Problem Details avec le code `FORBIDDEN`, ou `HOSPITAL_CLAIM_MISSING` pour un HOSPITAL sans claim `hospital_id`, sur tout endpoint qui en a besoin.

Toutes les autres erreurs sont au format Problem Details (guide §9). Un paramètre de requête ou de chemin mal typé (`status=INCONNU`, `/orders/abc`) donne 400 `VALIDATION_ERROR`.

**Tri** : `sort=<propriété>[,asc|desc]`, répétable, sur ces propriétés seulement : unités : `id`, `code`, `donationId`, `bloodGroup`, `productType`, `collectedAt`, `qualifiedAt`, `expiryDate`, `status`, `deliveredToHospitalId`, `updatedAt` ; commandes : `id`, `hospitalId`, `centerId`, `bloodGroup`, `productType`, `quantity`, `urgency`, `status`, `statusReason`, `note`, `createdAt`, `reservedAt`, `deliveredAt`, `updatedAt`. Toute autre propriété, ou l'option `ignorecase` → 400 `VALIDATION_ERROR`, `errors` = `[{"field": "sort", ...}]`.

**Actuator** : `/actuator/health` et `/actuator/info` publics ; tout autre endpoint exposé (`metrics`) exige le rôle `ADMIN`.

Choix :

- `GET /units/{code}` est ouvert à HOSPITAL (et non à un rôle technique) parce que MS5 relaie le jeton de l'hôpital (guide §10.4) ; le contrôle `deliveredToHospitalId` empêche un hôpital de lire une unité qui ne lui a pas été délivrée.
- Le filtre `hospitalId` d'un HOSPITAL est remplacé plutôt que refusé : le service ne fait jamais confiance au client pour son identité, et le résultat reste correct.
- `POST /orders` avec un `centerId` inconnu ou inactif → 400 `VALIDATION_ERROR` sur le champ `centerId` (donnée d'entrée invalide, pas une ressource de l'URI).
- `POST /orders` vérifie le stock à la création (§5) mais **ne réserve pas** : la réservation est un geste du gestionnaire, qui garde la main sur les priorités d'urgence.

## 5. Règles métier → code d'erreur stable

| `code` | HTTP | Cas |
|---|---|---|
| `INSUFFICIENT_STOCK` | 409 | **Création** : unités `AVAILABLE` non périmées, même groupe, même type, même centre < `quantity`. **Réservation** : FEFO ne trouve pas `quantity` unités ; la commande reste `PENDING`, rien n'est réservé. |
| `UNIT_NOT_DELIVERABLE` | 409 | Délivrance : au moins une unité de la commande est périmée, en quarantaine ou n'est plus `RESERVED` ; `detail` liste les codes concernés ; rien n'est modifié. |
| `UNIT_ALREADY_RESERVED` | 409 | Violation de l'unicité `order_line.unit_id` (réservation concurrente de la même unité). |
| `CONCURRENT_UPDATE` | 409 | Verrou optimiste (`@Version`) sur une unité ou une commande ; pas de réessai côté serveur : le client recommence. |
| `INVALID_STATUS_TRANSITION` | 409 | Transition absente des automates §1.2 et §1.3, ou cible non admise par `PATCH /units/{code}/status`. |
| `UNIT_EXPIRED` | 409 | Levée de quarantaine d'une unité périmée. |
| `HOSPITAL_NOT_FOUND` | 409 | MS5 répond 404 pour l'hôpital du claim. |
| `HOSPITAL_INACTIVE` | 409 | MS5 répond `active=false`. |
| `HOSPITAL_CLAIM_MISSING` | 403 | Jeton HOSPITAL sans claim `hospital_id`. |
| `FORBIDDEN` | 403 | Ressource d'un autre hôpital ; HOSPITAL qui demande une autre cible que `CANCELLED`. |
| `REMOTE_ACCESS_DENIED` | 401 / 403 | MS5 refuse le jeton relayé : statut relayé tel quel (guide A5, jamais 503). |
| `NOT_FOUND` | 404 | Unité, commande ou centre (`/units/summary?centerId=`) inexistant. |
| `REMOTE_REQUEST_REJECTED` | statut de MS5 | MS5 répond 400, 409 ou un autre 4xx sans `code` ; si un `code` est présent, il est relayé avec le même statut. |
| `REMOTE_UNAVAILABLE` | 503 | MS5 en panne, timeout ou circuit ouvert : commande refusée. |
| `VALIDATION_ERROR` | 400 | Bean Validation, motif obligatoire absent (§1.3, §3), `centerId` inconnu ou inactif, paramètre mal typé. |
| `MALFORMED_JSON` | 400 | Corps absent ou JSON illisible, y compris une valeur d'enum inconnue (guide §9). |
| `INTERNAL_ERROR` | 500 | Violation d'intégrité inattendue en base : défaut du service, journalisé. |

Codes **internes aux consommateurs** (§7), jamais renvoyés en HTTP ; le message finit en DLQ :

| `code` | Cas |
|---|---|
| `CENTER_INACTIVE` | `bag.qualified` : le centre de stockage est inactif. |
| `HOSPITAL_MISMATCH` | `transfusion.recorded` : `hospitalId` différent de `deliveredToHospitalId`. |

Aucune erreur métier n'est une 500. `INSUFFICIENT_STOCK` à la création est un contrôle indicatif (aucune réservation) : il évite d'enregistrer une commande impossible.

## 6. Événements produits

Enveloppe commune : voir [events.md](events.md). Publication **après commit** (`@TransactionalEventListener(AFTER_COMMIT)`).

| Clé de routage | Moment de publication | Consommateurs |
|---|---|---|
| `stock.level.critical` | franchissement **vers le bas** du seuil critique d'un groupe dans un centre | MS7 `geo-service` |

Payload **fixé le 09/12** (identique au contrat MS7 ; ni nom ni type ne changent sans `version: 2`) :

| Champ | Type | Description |
|---|---|---|
| `centerId` | long | centre de stockage |
| `centerName` | string | nom du centre |
| `latitude` | double | latitude du centre (WGS 84) |
| `longitude` | double | longitude du centre (WGS 84) |
| `bloodGroup` | string (`BloodGroup`) | groupe concerné |
| `availableUnits` | int | niveau constaté |
| `threshold` | int | seuil configuré |
| `detectedAt` | string (Instant UTC) | moment de la détection |

```json
{ "centerId": 1, "centerName": "CNTS Tunis", "latitude": 36.8065, "longitude": 10.1815, "bloodGroup": "O_NEG",
  "availableUnits": 9, "threshold": 10, "detectedAt": "2026-12-09T09:20:00Z" }
```

Règles :

- **Niveau** = unités `AVAILABLE` non périmées du centre et du groupe, **tous types de produit confondus** (le seuil par groupe du Config Server n'a pas de dimension « type » ; décision Q1 du 09/12). **Limite assumée** : du plasma ou des plaquettes peuvent masquer un manque de globules rouges du même groupe ; un seuil par type serait une évolution (`version: 2` du payload non nécessaire, seulement de nouveaux paramètres).
- Le niveau est réévalué, dans la transaction, après tout changement qui fait entrer ou sortir une unité de `AVAILABLE` (entrée, réservation, libération, quarantaine, levée, péremption, destruction).
- **Anti-doublon** par `StockLevelAlertState` : publication seulement si `available < threshold` **et** `belowThreshold = false` ; on passe alors `belowThreshold = true`, `lastNotifiedAt = detectedAt`. **Réarmement** quand `available ≥ threshold` (`belowThreshold = false`, sans publication).
- **État initial** : au démarrage, l'état de chaque couple (centre actif, groupe) est calculé et enregistré **sans publication** (sinon chaque redémarrage relancerait toutes les alertes).
- `occurredAt` de l'enveloppe = `detectedAt`.

## 7. Événements consommés

Files `stock-service.<événement>` + `.dlq` ; 3 tentatives (attentes de 1 s puis 2 s) puis DLQ ; idempotence par `eventId` dans `processed_events`, dans la même transaction que le traitement ; aucun appel à un autre service (règle d'or 5).
**Payloads validés** et émis tels quels par MS3 et MS5 ([events.md](events.md) §4.4 et §4.7 ; le producteur reste maître de son payload).

| File | Événement | Effet | Cas particuliers |
|---|---|---|---|
| `stock-service.bag.qualified` | `bag.qualified` (MS3) | crée l'unité `AVAILABLE` + mouvement `ENTRY` (acteur `event:bag.qualified`) ; réévalue le niveau (§6) | `bagCode` déjà connu → ignoré, journalisé en WARN, `eventId` enregistré ; champ obligatoire absent, centre inconnu ou inactif → exception → DLQ |
| `stock-service.transfusion.recorded` | `transfusion.recorded` (MS5) | unité `DELIVERED → TRANSFUSED` + mouvement `TRANSFUSION` (acteur `event:transfusion.recorded`) | déjà `TRANSFUSED` → sans effet ; `transfusionId`, `unitCode` ou `hospitalId` absent, unité inconnue, `hospitalId` ≠ `deliveredToHospitalId` ou autre statut → exception → DLQ |

Payload de `bag.qualified` :

| Champ | Type | Obligatoire | Si absent |
|---|---|---|---|
| `bagCode` | string `DL-AAAA-NNNNNN` | oui | |
| `donationId` | long | oui | |
| `bloodGroup` | string (`BloodGroup`) | oui | |
| `productType` | string (`ProductType`) | non | `RED_CELLS` |
| `collectedAt` | Instant UTC | oui | |
| `qualifiedAt` | Instant UTC | oui | |
| `expiryDate` | LocalDate | non | date de `collectedAt` (fuseau `Africa/Tunis`) + `shelf-life-days.<productType>` |
| `storageCenterId` | long | non (jamais émis par MS3 en v1) | `damlink.stock.default-center-id` |

```json
{ "bagCode": "DL-2026-000042", "donationId": 42, "bloodGroup": "O_NEG", "productType": "RED_CELLS",
  "collectedAt": "2026-12-08T09:10:00Z", "qualifiedAt": "2026-12-09T11:00:00Z", "expiryDate": "2027-01-19" }
```

Payload de `transfusion.recorded` :

| Champ | Type | Obligatoire | Remarque |
|---|---|---|---|
| `transfusionId` | long | oui | |
| `unitCode` | string | oui | |
| `hospitalId` | long | oui | |
| `transfusedAt` | Instant UTC | oui | toujours émis par MS5 ; son absence n'est pas contrôlée par MS4 |

```json
{ "transfusionId": 15, "unitCode": "DL-2026-900003", "hospitalId": 1, "transfusedAt": "2026-12-09T16:40:00Z" }
```

## 8. Appels Feign

| Service appelé (nom Eureka) | Endpoint | Pourquoi | Repli |
|---|---|---|---|
| `transfusion-service` | `GET /api/v1/hospitals/{id}` (`id` = claim `hospital_id`, jeton HOSPITAL relayé) | une commande n'est acceptée que pour un hôpital existant et actif | commande refusée, 503 `REMOTE_UNAVAILABLE` |

- Appel fait **avant** toute transaction (on ne garde pas une connexion MySQL ouverte pendant un appel réseau).
- DTO local `client/dto/HospitalDto(Long id, String name, boolean active)`.
- 404 → 409 `HOSPITAL_NOT_FOUND` ; `active=false` → 409 `HOSPITAL_INACTIVE` ; 401/403 → relayés (`REMOTE_ACCESS_DENIED`) ; 400, 409 et autres 4xx → statut et `code` de MS5 relayés (`REMOTE_REQUEST_REJECTED` sans `code`), jamais 503 ; 5xx, timeout (2 s / 3 s), circuit ouvert → 503 `REMOTE_UNAVAILABLE`.
- **Interrupteur** `damlink.stock.hospital-verification.enabled` : l'appel est implémenté et prouvé avec la valeur `true` (lot B2, [B2-transfusion-stock.txt](../verification/integration/B2-transfusion-stock.txt), étapes d0 à d3). **Activé (`true`) dans `config-repo` depuis le lot B8** (19/12/2026). À `false`, ou sans Config Server (valeur par défaut du code : `false`), la commande est acceptée sans vérification et un WARN est journalisé.

## 9. Paramètres Config Server

Fichier `config-repo/stock-service.properties`, lus avec `@ConfigurationProperties(prefix = "damlink.stock")`.

| Propriété | Valeur par défaut | Rôle |
|---|---|---|
| `damlink.stock.critical-threshold.<GROUPE>` | O_POS 20, O_NEG 10, A_POS 15, A_NEG 5, B_POS 10, B_NEG 3, AB_POS 5, AB_NEG 2 | seuil critique par groupe |
| `damlink.stock.expiry-check-cron` | `0 0 * * * *` | tâche de péremption, toutes les heures |
| `damlink.stock.default-center-id` | `1` | centre des commandes et des entrées sans centre |
| `damlink.stock.shelf-life-days.RED_CELLS` | `42` | conservation par défaut, en jours |
| `damlink.stock.shelf-life-days.PLASMA` | `365` | idem |
| `damlink.stock.shelf-life-days.PLATELETS` | `5` | idem |
| `damlink.stock.hospital-verification.enabled` | `true` dans `config-repo` (`false` dans le code, sans Config Server) | appel MS5 actif ou non (§8) |

## 10. Données de démonstration

`DataInitializer`, profil `dev`, insertion seulement si la table `storage_center` est vide. Les dates sont calculées **relativement au jour du démarrage** pour que la démo ne se périme pas. Identifiants repris dans [demo-data.md](demo-data.md).

**Centres** : 1 `CNTS-TUNIS` « CNTS Tunis », Tunis (36.8065, 10.1815) ; 2 `CRTS-SFAX` « CRTS Sfax », Sfax (34.7406, 10.7603), sans stock (tous ses groupes démarrent sous le seuil, sans publication).

**Unités** `DL-2026-900001` à `DL-2026-900039`, toutes au centre 1, mouvement `ENTRY` (acteur `system`) pour chacune :

| Codes | Groupe | Type | Statut | Commentaire |
|---|---|---|---|---|
| 900001 | O_NEG | RED_CELLS | QUARANTINED | + mouvement QUARANTINE |
| 900002 | A_POS | RED_CELLS | EXPIRED | `expiryDate` = J-2, + mouvement EXPIRY |
| 900003 | O_POS | RED_CELLS | DELIVERED | `deliveredToHospitalId = 1`, commande 1 `DELIVERED` |
| 900004–900014 | O_NEG | RED_CELLS | AVAILABLE | **11 = seuil + 1** : une commande O_NEG de 2 réservée fait passer à 9 → publication |
| 900015–900020 | A_NEG | RED_CELLS | AVAILABLE | 6 = seuil + 1 |
| 900021–900024 | B_NEG | RED_CELLS | AVAILABLE | 4 = seuil + 1 |
| 900025–900030 | AB_POS | 5 RED_CELLS + 1 PLASMA | AVAILABLE | 6 = seuil + 1 |
| 900031–900033 | AB_NEG | RED_CELLS | AVAILABLE | 3 = seuil + 1 |
| 900034–900035 | A_POS | RED_CELLS, PLASMA | AVAILABLE | sous le seuil au démarrage |
| 900036–900037 | B_POS | RED_CELLS, PLATELETS | AVAILABLE | sous le seuil au démarrage |
| 900038–900039 | O_POS | RED_CELLS | AVAILABLE | sous le seuil au démarrage |

Les péremptions des unités O_NEG sont échelonnées (J+5 à J+40) pour rendre l'ordre FEFO visible. `donationId` = 9000 + numéro (900003 → 9003).

**Commande 1** : hôpital 1 (`hospital1`), centre 1, O_POS, RED_CELLS, quantité 1, `NORMAL`, `DELIVERED`, ligne vers 900003, `createdBy = "demo"` (le `sub` n'est pas stable d'un poste à l'autre, demo-data.md §4) ; mouvements RESERVATION et DELIVERY (acteur `system`, `orderId = 1`).

**Hôpitaux** 1 et 2 = utilisateurs Keycloak `hospital1` et `hospital2` (claim `hospital_id`), propriétés de MS5.

## 11. Historique des versions

| Date | Version | Auteur | Changement |
|---|---|---|---|
| 2026-12-09 | 1.0 | Amin | création du contrat (S-0) ; MS6 retiré : pas de `order.delivered`, pas de `complaint.unit.reported`, `GET /orders/{id}` réservé à HOSPITAL propriétaire et STOCK_MANAGER. Relu le 09/12 : Q1 niveau tous types (limite documentée §6), Q2 `centerId` dans la commande, Q3 `RESERVED → PENDING` par STOCK_MANAGER avec motif, Q4 commande bloquée si unité en quarantaine, Q5 409 pour `HOSPITAL_NOT_FOUND` / `HOSPITAL_INACTIVE` |
| 2026-12-13 | 1.0 | Amin | lot B2 (`e5c4180`) : appel Feign vers MS5 implémenté derrière l'interrupteur `hospital-verification`, sans changement de contrat |
| 2026-12-17 | 1.0 | Amin | lot B6 (`f2e97ee`, `d70b5b9`) : `HOSPITAL_NOT_FOUND` et `HOSPITAL_INACTIVE` regroupés dans `ErrorCodes`, 4xx de MS5 ignorés par le circuit ; aucun changement de comportement de l'API |
| 2026-12-18 | 1.0 | Amin | lot B7a (`bb1ca38`) : 4xx de MS5 relayés (`REMOTE_REQUEST_REJECTED` sans `code`), jamais 503 ; Actuator réservé à `ADMIN` sauf `health` et `info` |
| 2026-12-18 | 1.1 | Amin | lot B7b : contrat validé et aligné sur le code : tableau des endpoints (chemins complets, 400 et 401 ajoutés), 401 et 403 de rôle sans corps, STOCK_MANAGER vers `CANCELLED` en 409, codes `INTERNAL_ERROR`, `CENTER_INACTIVE` et `HOSPITAL_MISMATCH`, attentes entre tentatives (1 s puis 2 s), payloads consommés validés, Actuator |
| 2026-12-19 | 1.2 | Amin | lot B8 : vérification de l'hôpital auprès de MS5 activée (`hospital-verification.enabled=true`) ; tri limité aux propriétés listées, sinon 400 `VALIDATION_ERROR` sur `sort` (500 auparavant) |
