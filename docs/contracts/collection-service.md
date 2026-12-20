# Contrat — collection-service (MS2 · Collectes)

> **Statut : validé**
> Responsable : Nidhal Gouader · Port : 8082 · Base : H2 fichier `./data/collection-service` · Nom Eureka : `COLLECTION-SERVICE`
> Version : 1.6 — 2026-12-18

On code contre ce contrat ; toute modification passe par une ligne dans l'historique (§11) et est annoncée à MS1 et MS3.

---

## 1. Rôle et limites

**Fait** : campagnes de don, sites de collecte, créneaux horaires (avec capacité), rendez-vous des donneurs, enregistrement des prélèvements et génération du code de poche.
**Ne fait pas** : ni le profil ni l'éligibilité du donneur (MS1), ni les analyses biologiques (MS3).

Limites connues :

- Un rendez-vous `PENDING_VERIFICATION` n'est pas re-vérifié automatiquement auprès de MS1 (§5.1).
- Contraintes de la base : un doublon écrit en même temps par une autre requête donne 409 `UNIQUE_CONSTRAINT_VIOLATION` ; une valeur trop longue donne 400 `VALIDATION_ERROR` (`errors[0].field` = `corps`, sans le nom du champ).
- Réinitialiser la base H2 de MS2 sans celles de MS3 et MS4 fait repartir la numérotation des poches à `001000`. MS3 ignore alors les codes qu'il connaît déjà (WARN dans le journal) et aucune analyse n'est créée pour ces prélèvements. Réinitialiser les trois bases ensemble.

## 2. Entités

| Enum | Valeurs |
|---|---|
| `AppointmentStatus` | `PENDING_VERIFICATION, CONFIRMED, CANCELLED, NO_SHOW, COMPLETED` |
| `CampaignStatus` | `PLANNED, ACTIVE, CLOSED` |
| `BloodGroup` | `A_POS, A_NEG, B_POS, B_NEG, AB_POS, AB_NEG, O_POS, O_NEG` (guide §6.2) |

### `Campaign` (table `campaigns`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | |
| `title` | `String` | non nul | |
| `description` | `String` | 1000 caractères au plus | facultatif |
| `startDate`, `endDate` | `LocalDate` | non nuls | `endDate` >= `startDate` |
| `status` | `CampaignStatus` | non nul | fixé à la création : `PLANNED` si `startDate` est future, sinon `ACTIVE` ; il n'évolue pas ensuite et `CLOSED` n'est jamais affecté |
| `createdAt` | `Instant` | non nul | |

### `CollectionSite` (table `collection_sites`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | |
| `name`, `address`, `city` | `String` | non nuls | |
| `latitude`, `longitude` | `Double` | facultatifs | bornes non contrôlées |
| `campaign` | `Campaign` | facultatif | |
| `active` | `boolean` | non nul | toujours `true` à la création |

### `Slot` (table `slots`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | |
| `site` | `CollectionSite` | non nul | |
| `campaign` | `Campaign` | facultatif | celle de la requête, sinon celle du site |
| `slotDate` | `LocalDate` | non nul | |
| `startTime`, `endTime` | `LocalTime` | non nuls | `endTime` > `startTime` |
| `capacity`, `bookedCount` | `Integer` | non nuls | `bookedCount` = 0 à la création |
| `version` | `Long` | `@Version` | verrou optimiste |

### `Appointment` (table `appointments`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | |
| `donorId` | `Long` | facultatif | identifiant MS1 ; `null` en `PENDING_VERIFICATION` |
| `donorSubject` | `String` | non nul, 64 | claim `sub` du donneur ; non exposé |
| `slot` | `Slot` | non nul | |
| `status` | `AppointmentStatus` | non nul | §5.2 |
| `statusReason` | `String` | 500 caractères au plus | facultatif |
| `createdAt`, `updatedAt` | `Instant` | | |
| `version` | `Long` | `@Version` | verrou optimiste |

### `Donation` (table `donations`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | |
| `bagCode` | `String` | unique, non nul, 20 | §2.2 |
| `appointment` | `Appointment` | unique, non nul | un prélèvement par rendez-vous |
| `donorId`, `siteId` | `Long` | non nuls | repris du rendez-vous et du créneau |
| `campaignId` | `Long` | facultatif | |
| `bloodGroup` | `BloodGroup` | non nul | |
| `volumeMl` | `Integer` | non nul | |
| `collectedAt` | `Instant` | non nul | instant de l'enregistrement |

`BagCodeNumber` (table technique) porte la séquence des codes de poche.

### 2.1 Identité du donneur

- MS2 ne calcule **jamais** le `donorId` à partir du jeton : il enregistre celui que MS1 renvoie à la prise de rendez-vous (§5.1).
- Le rendez-vous enregistre aussi le `sub` du jeton (`donorSubject`) : `GET /appointments/me`, le contrôle de propriété et la règle « un seul rendez-vous actif » se font par `sub`, sans appel à MS1.

### 2.2 Code de poche (`bagCode`)

MS2 génère le code au prélèvement (`POST /donations`) ; MS3, MS4 et MS5 le reprennent tel quel. Format : `DL-AAAA-NNNNNN`.

- `AAAA` : année du prélèvement (fuseau `Africa/Tunis`).
- `NNNNNN` : numéro issu de la séquence de base `bag_code_seq`, de `001000` à `899999`. Il ne repart pas à zéro au changement d'année (décision confirmée par Amin le 14/12/2026) ; des trous sont possibles après un rollback.
- Au-delà de `899999` : **409** `BAG_CODE_RANGE_EXHAUSTED`, aucun prélèvement enregistré.

Les plages réservées sont décrites dans [demo-data.md](demo-data.md) §3.

## 3. DTO

### `CreateCampaignRequest` → `CampaignResponse`

```java
public record CreateCampaignRequest(@NotBlank String title, String description,
        @NotNull LocalDate startDate, @NotNull LocalDate endDate) {}
public record CampaignResponse(Long id, String title, String description, LocalDate startDate, LocalDate endDate,
        CampaignStatus status, Instant createdAt) {}
```

```json
{ "title": "Campagne universitaire", "description": "Collecte mobile sur le campus",
  "startDate": "2027-01-10", "endDate": "2027-01-20" }
```

```json
{ "id": 1, "title": "Campagne universitaire", "description": "Collecte mobile sur le campus",
  "startDate": "2027-01-10", "endDate": "2027-01-20", "status": "PLANNED", "createdAt": "2026-12-18T09:00:00Z" }
```

### `CreateSiteRequest` → `SiteResponse`

```java
public record CreateSiteRequest(@NotBlank String name, @NotBlank String address, @NotBlank String city,
        Double latitude, Double longitude, Long campaignId) {}
public record SiteResponse(Long id, String name, String address, String city, Double latitude, Double longitude,
        Long campaignId, boolean active) {}
```

```json
{ "name": "Campus El Manar", "address": "Rue de l'Université", "city": "Tunis",
  "latitude": 36.84, "longitude": 10.15, "campaignId": 1 }
```

```json
{ "id": 1, "name": "Campus El Manar", "address": "Rue de l'Université", "city": "Tunis",
  "latitude": 36.84, "longitude": 10.15, "campaignId": 1, "active": true }
```

### `CreateSlotRequest` → `SlotResponse`

```java
public record CreateSlotRequest(@NotNull Long siteId, Long campaignId, @NotNull LocalDate slotDate,
        @NotNull LocalTime startTime, @NotNull LocalTime endTime, @NotNull @Positive Integer capacity) {}
public record SlotResponse(Long id, Long siteId, String siteName, Long campaignId, LocalDate slotDate,
        LocalTime startTime, LocalTime endTime, Integer capacity, Integer bookedCount,
        Integer remainingCapacity) {}
```

```json
{ "siteId": 1, "campaignId": null, "slotDate": "2027-01-12", "startTime": "09:00:00", "endTime": "10:00:00", "capacity": 10 }
```

```json
{ "id": 1, "siteId": 1, "siteName": "Campus El Manar", "campaignId": 1, "slotDate": "2027-01-12",
  "startTime": "09:00:00", "endTime": "10:00:00", "capacity": 10, "bookedCount": 0, "remainingCapacity": 10 }
```

### `CreateAppointmentRequest`, `UpdateAppointmentStatusRequest` → `AppointmentResponse`

```java
public record CreateAppointmentRequest(@NotNull Long slotId) {}
public record UpdateAppointmentStatusRequest(@NotNull AppointmentStatus status, String statusReason) {}
public record AppointmentResponse(Long id, Long donorId, Long slotId, Long siteId, String siteName,
        LocalDate slotDate, LocalTime startTime, LocalTime endTime, AppointmentStatus status, String statusReason,
        Instant createdAt, Instant updatedAt) {}
```

```json
{ "slotId": 1 }
```

```json
{ "status": "CANCELLED", "statusReason": "Empêchement" }
```

```json
{ "id": 1, "donorId": 1, "slotId": 1, "siteId": 1, "siteName": "Campus El Manar", "slotDate": "2027-01-12",
  "startTime": "09:00:00", "endTime": "10:00:00", "status": "CANCELLED", "statusReason": "Empêchement",
  "createdAt": "2026-12-18T09:05:00Z", "updatedAt": "2026-12-18T09:20:00Z" }
```

`statusReason` est facultatif ; absent ou vide, le motif existant est conservé.

### `CreateDonationRequest` → `DonationResponse`

```java
public record CreateDonationRequest(@NotNull Long appointmentId, @NotNull BloodGroup bloodGroup,
        @NotNull @Positive Integer volumeMl) {}
public record DonationResponse(Long id, String bagCode, Long appointmentId, Long donorId, Long siteId,
        Long campaignId, BloodGroup bloodGroup, Integer volumeMl, Instant collectedAt) {}
```

```json
{ "appointmentId": 1, "bloodGroup": "O_NEG", "volumeMl": 450 }
```

```json
{ "id": 1, "bagCode": "DL-2026-001000", "appointmentId": 1, "donorId": 1, "siteId": 1, "campaignId": null,
  "bloodGroup": "O_NEG", "volumeMl": 450, "collectedAt": "2026-12-14T09:10:00Z" }
```

`campaignId` vaut `null` si le créneau n'est rattaché à aucune campagne.

## 4. Endpoints

Base : `http://localhost:8090` (via la Gateway). « rôle » désigne le refus de rôle, sans corps (§4.1). Aucune création ne renvoie d'en-tête `Location`. Les listes ne sont pas paginées.

| Méthode | Chemin | Rôles | Propriété | Succès | Erreurs |
|---|---|---|---|---|---|
| `POST` | `/api/v1/campaigns` | `ADMIN` | — | 201 `CampaignResponse` | 400 `VALIDATION_ERROR`, `MALFORMED_JSON`, `BAD_REQUEST` (fin avant début) ; 401 ; 403 rôle |
| `GET` | `/api/v1/campaigns` | tout utilisateur authentifié | — | 200 liste de `CampaignResponse` | 401 |
| `POST` | `/api/v1/sites` | `ADMIN` | — | 201 `SiteResponse` | 400 `VALIDATION_ERROR`, `MALFORMED_JSON` ; 401 ; 403 rôle ; 404 `RESOURCE_NOT_FOUND` (campagne) |
| `GET` | `/api/v1/sites` | tout utilisateur authentifié | — | 200 liste de `SiteResponse` | 401 |
| `POST` | `/api/v1/slots` | `COLLECTION_AGENT`, `ADMIN` | — | 201 `SlotResponse` | 400 `VALIDATION_ERROR`, `MALFORMED_JSON`, `BAD_REQUEST` (fin avant ou égale au début) ; 401 ; 403 rôle ; 404 `RESOURCE_NOT_FOUND` (site ou campagne) |
| `GET` | `/api/v1/sites/{id}/slots` | tout utilisateur authentifié | — | 200 liste de `SlotResponse` | 400 `VALIDATION_ERROR` ; 401 ; 404 `RESOURCE_NOT_FOUND` (site) |
| `POST` | `/api/v1/appointments` | `DONOR` | rendez-vous créé pour le `sub` du jeton | 201 `AppointmentResponse` | 400 `VALIDATION_ERROR`, `MALFORMED_JSON` ; 401 ; 403 rôle ; 404 `RESOURCE_NOT_FOUND` (créneau), `DONOR_NOT_FOUND` ; 409 `SLOT_FULL`, `ACTIVE_APPOINTMENT_EXISTS`, `DONOR_NOT_ELIGIBLE`, `CONCURRENT_UPDATE` ; réponses de MS1 relayées (§5.1) : 401 `UNAUTHORIZED`, 403 `FORBIDDEN`, 409 `DONOR_IDENTITY_MISMATCH`, autre 4xx `REMOTE_REQUEST_REJECTED` |
| `GET` | `/api/v1/appointments/me` | `DONOR` | filtré par le `sub` du jeton | 200 liste de `AppointmentResponse`, du plus récent au plus ancien | 401 ; 403 rôle |
| `GET` | `/api/v1/appointments/{id}` | `DONOR`, `COLLECTION_AGENT`, `QUALITY_AGENT` | un `DONOR` : le sien seulement | 200 `AppointmentResponse` | 400 `VALIDATION_ERROR` ; 401 ; 403 rôle ; 403 `FORBIDDEN` ; 404 `RESOURCE_NOT_FOUND` |
| `PATCH` | `/api/v1/appointments/{id}/status` | `DONOR`, `COLLECTION_AGENT` | un `DONOR` : annulation du sien seulement | 200 `AppointmentResponse` | 400 `VALIDATION_ERROR`, `MALFORMED_JSON`, `BAD_REQUEST` (statut cible interdit) ; 401 ; 403 rôle ; 403 `FORBIDDEN` ; 404 `RESOURCE_NOT_FOUND` ; 409 `INVALID_STATUS_TRANSITION`, `DONOR_ID_UNRESOLVED`, `CONCURRENT_UPDATE` |
| `POST` | `/api/v1/donations` | `COLLECTION_AGENT` | — | 201 `DonationResponse` | 400 `VALIDATION_ERROR`, `MALFORMED_JSON` ; 401 ; 403 rôle ; 404 `RESOURCE_NOT_FOUND` (rendez-vous) ; 409 `APPOINTMENT_NOT_CONFIRMED`, `DONATION_ALREADY_RECORDED`, `BAG_CODE_RANGE_EXHAUSTED`, `CONCURRENT_UPDATE` |

- `GET /sites/{id}/slots` exige le paramètre `date` (`AAAA-MM-JJ`) ; absent ou mal formé : 400 `VALIDATION_ERROR`. La liste, triée par heure de début, contient **aussi** les créneaux complets (`remainingCapacity` = 0).

### 4.1 Règles d'erreur communes

Format Problem Details (guide §9) avec un `code` stable, sauf mention contraire.

- **400** `VALIDATION_ERROR` : champ ou paramètre invalide, y compris un `{id}` non numérique ou un paramètre mal typé ; `errors` = liste de `{field, message}`.
- **400** `MALFORMED_JSON` : corps absent, JSON illisible ou valeur d'énumération inconnue.
- **401** (jeton absent ou invalide) et **403** de rôle : **sans corps**.
- **403** de propriété : Problem Details avec `code`.
- Mauvais rôle **et** corps invalide : **400**, car la validation précède `@PreAuthorize`.
- **405** et **415** : Problem Details sans `code`.

## 5. Règles métier → code d'erreur stable

| Règle | HTTP | `code` |
|---|---|---|
| Dates ou heures incohérentes, statut cible interdit | 400 | `BAD_REQUEST` |
| Campagne, site, créneau ou rendez-vous inexistant | 404 | `RESOURCE_NOT_FOUND` |
| Rendez-vous d'un autre donneur, ou donneur demandant autre chose qu'une annulation | 403 | `FORBIDDEN` |
| Créneau complet | 409 | `SLOT_FULL` |
| Le donneur a déjà un rendez-vous `PENDING_VERIFICATION` ou `CONFIRMED` | 409 | `ACTIVE_APPOINTMENT_EXISTS` |
| Donneur inéligible selon MS1 (détail = `reason` de MS1) | 409 | `DONOR_NOT_ELIGIBLE` |
| Rendez-vous au statut terminal | 409 | `INVALID_STATUS_TRANSITION` |
| Confirmation d'un rendez-vous sans `donorId` | 409 | `DONOR_ID_UNRESOLVED` |
| Prélèvement sur un rendez-vous qui n'est pas `CONFIRMED` | 409 | `APPOINTMENT_NOT_CONFIRMED` |
| Prélèvement déjà enregistré ; atteint seulement en cas de concurrence, car le rendez-vous passe à `COMPLETED` (sinon `APPOINTMENT_NOT_CONFIRMED`) | 409 | `DONATION_ALREADY_RECORDED` |
| Plage des codes de poche épuisée (§2.2) | 409 | `BAG_CODE_RANGE_EXHAUSTED` |
| Créneau ou rendez-vous modifié en même temps par une autre requête | 409 | `CONCURRENT_UPDATE` |
| Contrainte unique violée en base (écritures simultanées) | 409 | `UNIQUE_CONSTRAINT_VIOLATION` |
| Valeur trop longue pour la base | 400 | `VALIDATION_ERROR` |
| Autre violation d'intégrité : défaut du service, journalisé | 500 | `INTERNAL_ERROR` |

Le code `DONOR_SERVICE_UNAVAILABLE` (503) existe dans le gestionnaire d'erreurs, en filet de sécurité, mais n'est jamais renvoyé : l'indisponibilité de MS1 donne un rendez-vous `PENDING_VERIFICATION`.

### 5.1 Prise de rendez-vous (`POST /appointments`)

Ordre des contrôles : créneau (404), `SLOT_FULL`, `ACTIVE_APPOINTMENT_EXISTS`, puis appel à MS1 `GET /donors/me/eligibility`.

| Réponse de MS1 | Résultat |
|---|---|
| 200, `eligible` = `true` | **201**, statut `CONFIRMED`, `donorId` réel |
| 200, `eligible` = `false` | **409** `DONOR_NOT_ELIGIBLE` (détail = `reason` de MS1, dont `INACTIVE` pour un donneur désactivé) |
| 404 | **404** `DONOR_NOT_FOUND` (le compte n'a pas de profil donneur) |
| 409 | **409** relayé avec le `code` de MS1 (`DONOR_IDENTITY_MISMATCH` par défaut) |
| 401 / 403 | **401** `UNAUTHORIZED` / **403** `FORBIDDEN`, en Problem Details (jamais 503) |
| 400 ou autre 4xx | même statut, `code` de MS1 (`REMOTE_REQUEST_REJECTED` par défaut) |
| injoignable, délai dépassé, erreur 5xx, circuit ouvert | **201**, statut `PENDING_VERIFICATION`, `donorId` = `null`, `statusReason` explicite |

Toute réponse 4xx de MS1 est une réponse, pas une panne : aucun rendez-vous n'est alors créé.

**Décisions (13/12/2026, Amin)** :

- Il n'y a **pas** de statut `REFUSED` : un donneur inéligible n'a pas de rendez-vous.
- **Limite v1** : un rendez-vous `PENDING_VERIFICATION` n'est pas re-vérifié automatiquement ; le donneur annule et reprend rendez-vous quand MS1 répond. Évolution envisagée (hors v1) : re-vérification auprès de MS1 au prochain appel authentifié du donneur.

### 5.2 Transitions du statut d'un rendez-vous

| De | Vers | Par | Résultat |
|---|---|---|---|
| `CONFIRMED`, `PENDING_VERIFICATION` | `CANCELLED` | donneur propriétaire, agent | accepté ; la place est libérée |
| `CONFIRMED`, `PENDING_VERIFICATION` | `NO_SHOW` | agent | accepté ; la place n'est **pas** libérée |
| `CONFIRMED` | `CONFIRMED` | agent | accepté, sans effet sur le statut |
| `PENDING_VERIFICATION` | `CONFIRMED` | agent | toujours refusé : 409 `DONOR_ID_UNRESOLVED` |
| `CONFIRMED` | `COMPLETED` | agent, uniquement par `POST /donations` | accepté |
| `CANCELLED`, `NO_SHOW`, `COMPLETED` (terminaux) | tout statut cible autorisé | — | 409 `INVALID_STATUS_TRANSITION` |

- Statuts cibles autorisés par `PATCH` : `CONFIRMED`, `CANCELLED`, `NO_SHOW` ; `PENDING_VERIFICATION` et `COMPLETED` donnent 400 `BAD_REQUEST`.
- Ordre des contrôles : existence (404), statut cible (400), statut terminal (409), propriété (403), `donorId` (409). Un rendez-vous terminal donne donc 409 **avant** le 403 de propriété.

## 6. Événements produits

Enveloppe et détail : [events.md](events.md) §1 et §4.3. Publication **après commit**.

| Clé de routage | Moment de publication | Consommateurs |
|---|---|---|
| `donation.collected` | `POST /donations` | MS3 (création de l'analyse), MS1 (dates de don et d'éligibilité) |

| Champ du payload | Type |
|---|---|
| `donationId` | long |
| `bagCode` | string `DL-AAAA-NNNNNN` |
| `donorId` | long |
| `bloodGroup` | string (`BloodGroup`) |
| `collectedAt` | Instant UTC |

```json
{ "donationId": 42, "bagCode": "DL-2026-001041", "donorId": 7, "bloodGroup": "O_NEG", "collectedAt": "2026-12-08T09:10:00Z" }
```

`siteId` et `campaignId` ne sont pas émis. Pas d'Outbox : si RabbitMQ est arrêté au moment de l'envoi, l'échec est journalisé et l'événement est perdu ; le prélèvement reste enregistré.

## 7. Événements consommés

Aucun.

## 8. Appels Feign

| Service appelé (nom Eureka) | Endpoint | Pourquoi | Repli |
|---|---|---|---|
| `donor-service` | `GET /api/v1/donors/me/eligibility` | éligibilité et `donorId` du donneur connecté, jeton relayé | 4xx relayés ; panne → rendez-vous `PENDING_VERIFICATION` (§5.1) |

## 9. Paramètres Config Server

Aucun paramètre `damlink.collection.*` : `config-repo/collection-service.properties` ne contient que des commentaires. Les valeurs communes (Eureka, Keycloak, RabbitMQ, Feign) viennent de `config-repo/application.properties`.

## 10. Données de démonstration

Aucune donnée de démonstration n'est chargée : campagnes, sites et créneaux se créent par l'API. Comptes et plages de codes : [demo-data.md](demo-data.md).

## 11. Historique des versions

Les versions antérieures à la 1.6 ont été numérotées rétroactivement.

| Date | Version | Auteur | Changement |
|---|---|---|---|
| 2026-12-13 | 1.1 | Amin | Lot B1 : `donorId` obtenu via MS1 `/donors/me/eligibility` (plus de hash du `sub`), suppression de `serviceAvailable`, tableau des résultats, propriété par `sub`, `DONOR_ID_UNRESOLVED` |
| 2026-12-13 | 1.2 | Amin | Lot B2 (étape 0) : décisions B1 validées (pas de `REFUSED`, limite v1 de `PENDING_VERIFICATION`) |
| 2026-12-14 | 1.3 | Amin | Lot B5 : code de poche `DL-AAAA-NNNNNN` généré par MS2 (§2.2), exemple de `POST /donations`, événement `donation.collected` |
| 2026-12-14 | 1.4 | Amin | Lot B4 : plage des codes de poche et absence de remise à zéro annuelle confirmées (§2.2), sans changement de comportement |
| 2026-12-18 | 1.5 | Amin | Lot B7a : 400 et autres 4xx de MS1 relayés (plus de `PENDING_VERIFICATION`), `errors` en liste, 403 sans corps pour un refus de rôle |
| 2026-12-18 | 1.6 | Amin | Lot B7b : structure du modèle de contrat, codes d'erreur de chaque endpoint, tous les DTO, tableau des transitions (§5.2), limites connues, mention de MS6 retirée ; comportement changé sur un seul point : violation de contrainte de la base en 409 `UNIQUE_CONSTRAINT_VIOLATION` ou 400 `VALIDATION_ERROR` au lieu de 500 (§5) |
