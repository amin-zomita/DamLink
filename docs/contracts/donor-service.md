# Contrat — donor-service (MS1 · Donneurs)

> **Statut : validé**
> Responsable : à attribuer (guide §2.1) · Port : 8081 · Base : H2 fichier `./data/donor-service` · Nom Eureka : `DONOR-SERVICE`
> Version : 1.6 — 2026-12-19

On code contre ce contrat ; toute modification passe par une ligne dans l'historique (§11) et est annoncée à MS2, MS3 et MS7.

---

## 1. Rôle et limites

**Fait** : profils des donneurs (identité, groupe sanguin, position), ajournements, calcul de l'éligibilité au don, désactivation.
**Ne fait pas** : ni rendez-vous ni prélèvements (MS2), ni analyses (MS3), ni recherche géographique de donneurs (MS7). Il ne lit ni n'écrit dans la base d'un autre service.

Limites v1 :

- Après une réaction transfusionnelle, l'ajournement est saisi à la main par un agent (`POST /donors/{id}/deferrals`).
- Pas de réactivation d'un donneur désactivé (§2.3).

## 2. Entités

Enums : `BloodGroup` = `A_POS, A_NEG, B_POS, B_NEG, AB_POS, AB_NEG, O_POS, O_NEG` (guide §6.2) ; `DonorStatus` = `ELIGIBLE, NOT_ELIGIBLE, DEFERRED, INACTIVE`.

### `Donor` (table `donors`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | |
| `keycloakUserId` | `String` | unique, facultatif | claim `sub` ; non exposé (§2.1) |
| `keycloakUsername` | `String` | unique, facultatif | claim `preferred_username` ; non exposé (§2.1) |
| `fullName`, `city` | `String` | non nuls | |
| `email`, `cin` | `String` | non nuls, uniques | |
| `bloodGroup` | `BloodGroup` | non nul | |
| `latitude`, `longitude` | `Double` | facultatifs | WGS84 |
| `lastDonationDate` | `LocalDate` | facultatif | rempli par `donation.collected` |
| `nextEligibleDate` | `LocalDate` | facultatif | fin du délai entre dons **seul**, sans les ajournements (§2.2) |
| `status` | `DonorStatus` | non nul | |
| `publishedEligible`, `publishedNextEligibleDate` | `Boolean`, `LocalDate` | facultatifs | dernier état communiqué par événement ; non exposés |

### `Deferral` (table `deferrals`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | |
| `donor` | `Donor` | non nul | relation interne au service |
| `reason` | `String` | non nul | |
| `startDate` | `LocalDate` | non nul | |
| `endDate` | `LocalDate` | `null` si permanent | dernier jour d'ajournement, inclus |
| `permanent` | `boolean` | non nul | |

`ProcessedEvent` (table technique) conserve les `eventId` déjà traités (§7).

### 2.1 Identité du donneur courant

| Champ | Contenu | Rempli par |
|---|---|---|
| `keycloakUsername` | claim `preferred_username` (`donor1`…) | données de démo, `POST /donors` |
| `keycloakUserId` | claim `sub` (UUID), vide pour les données de démo | premier appel authentifié du donneur, `POST /donors` |

Résolution du donneur courant (`/me`, `/me/eligibility`, contrôles de propriété du rôle `DONOR`) :

1. recherche par `keycloakUsername` = `preferred_username` du jeton (à défaut, par `keycloakUserId` = `sub`) ;
2. aucun donneur → **404** `DONOR_NOT_FOUND` ;
3. `keycloakUserId` vide → le `sub` du jeton y est enregistré, une seule fois ; si ce `sub` appartient déjà à un autre profil → **409** `DONOR_IDENTITY_MISMATCH` ;
4. `keycloakUserId` renseigné et différent du `sub` du jeton → **409** `DONOR_IDENTITY_MISMATCH`.

**Décision (13/12/2026, Amin)** : ce 409 est conservé ; après une recréation du realm Keycloak (tous les `sub` changent), on réinitialise la base H2 de démo de MS1 ([demo-data.md](demo-data.md) §4).

Login modifié dans Keycloak : si le donneur est retrouvé par `sub` avec un `preferred_username` différent de `keycloakUsername`, MS1 met à jour `keycloakUsername` et publie `donor.updated` (§6).

### 2.2 Éligibilité

`reason` prend la **première** valeur applicable, dans cet ordre :

| Priorité | `reason` | `eligible` | `nextEligibleDate` |
|---|---|---|---|
| 1 | `INACTIVE` : donneur désactivé (§2.3) | `false` | `null` |
| 2 | `PERMANENT_DEFERRAL` : ajournement permanent | `false` | `null` |
| 3 | `ACTIVE_DEFERRAL` : ajournement en cours | `false` | le plus tardif entre la fin du délai entre dons et la fin de l'ajournement + 1 jour |
| 4 | `MIN_DELAY_NOT_ELAPSED` : délai entre dons non écoulé | `false` | fin du délai entre dons |
| 5 | `OK` | `true` | fin du délai entre dons, même passée ; `null` si aucun don connu |

`nextEligibleDate` est le premier jour où le donneur peut redonner.

**Limite connue** : le champ `nextEligibleDate` du profil (`DonorResponse` : `GET /donors/me`, `GET /donors`) ne porte que la fin du délai entre dons. Il peut différer de celui de `GET /donors/me/eligibility`, qui tient compte des ajournements.

### 2.3 Désactivation d'un donneur

`DELETE /donors/{id}` ne supprime aucune ligne : le donneur passe au statut `INACTIVE`, son profil, ses dons et ses ajournements sont conservés (décision du 17/12/2026).

- Réponse **204**, y compris si le donneur est déjà `INACTIVE` (aucun nouvel effet, aucun nouvel événement).
- `donor.eligibility.changed` est toujours publié avec `eligible` = `false` et `nextEligibleDate` = `null` : MS7 retire le donneur de ses recherches.
- L'éligibilité vaut `eligible` = `false`, `reason` = `INACTIVE` : MS2 refuse tout nouveau rendez-vous en 409 `DONOR_NOT_ELIGIBLE`.
- Un don, un ajournement ou un rejet de poche reçu ensuite est enregistré, sans changer le statut.
- Limites v1 : pas de réactivation ; une nouvelle inscription du même compte reste refusée (409 `DONOR_ALREADY_REGISTERED`) ; un rendez-vous déjà pris dans MS2 n'est pas annulé.

## 3. DTO

### `CreateDonorRequest` (`POST /donors`, `PUT /donors/me`, `PUT /donors/{id}`)

```java
public record CreateDonorRequest(@NotBlank @Size(max = 255) String fullName, @NotBlank @Size(max = 255) @Email String email, @NotBlank @Size(max = 255) String cin,
        @NotNull BloodGroup bloodGroup, @NotBlank @Size(max = 255) String city,
        @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
        @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude) {}
```

```json
{ "fullName": "Youssef Ben Ali", "email": "donor1@damlink.local", "cin": "87654321", "bloodGroup": "O_NEG",
  "city": "Tunis", "latitude": 36.8335, "longitude": 10.1815 }
```

À la modification, **tous** les champs sont remplacés : une position omise est effacée.

### `DonorResponse`

```java
public record DonorResponse(Long id, String fullName, String email, String cin, BloodGroup bloodGroup, String city,
        Double latitude, Double longitude, LocalDate lastDonationDate, LocalDate nextEligibleDate,
        DonorStatus status) {}
```

```json
{ "id": 1, "fullName": "Youssef Ben Ali", "email": "donor1@damlink.local", "cin": "87654321", "bloodGroup": "O_NEG",
  "city": "Tunis", "latitude": 36.8335, "longitude": 10.1815, "lastDonationDate": null, "nextEligibleDate": null,
  "status": "ELIGIBLE" }
```

### `EligibilityResponse`

```java
public record EligibilityResponse(Long donorId, boolean eligible, String reason, LocalDate nextEligibleDate) {}
```

```json
{ "donorId": 1, "eligible": true, "reason": "OK", "nextEligibleDate": null }
```

### `CreateDeferralRequest`

```java
public record CreateDeferralRequest(@NotBlank @Size(max = 255) String reason, LocalDate startDate, LocalDate endDate,
        boolean permanent) {}
```

```json
{ "reason": "Traitement médical temporaire", "startDate": "2026-12-18", "endDate": "2027-01-15", "permanent": false }
```

- `startDate` absente : date du jour (`Africa/Tunis`).
- `permanent` absent : `false`. `endDate` est alors obligatoire et ne peut pas précéder `startDate`.
- `permanent` = `true` : `endDate` est ignorée et enregistrée à `null`.

### `DeferralResponse`

```java
public record DeferralResponse(Long id, Long donorId, String reason, LocalDate startDate, LocalDate endDate,
        boolean permanent) {}
```

```json
{ "id": 3, "donorId": 1, "reason": "Traitement médical temporaire", "startDate": "2026-12-18",
  "endDate": "2027-01-15", "permanent": false }
```

### Page de `GET /donors`

`Page<DonorResponse>` est sérialisée telle quelle (`PageImpl` de Spring Data). Cette forme **diffère** de celle de MS3, MS4 et MS7, qui renvoient `{ "content": […], "page": {…} }`. Champs utiles :

```json
{ "content": [], "totalElements": 0, "totalPages": 0, "size": 20, "number": 0, "first": true, "last": true, "empty": true }
```

## 4. Endpoints

Base : `http://localhost:8090` (via la Gateway). « rôle » désigne le refus de rôle, sans corps (§4.1).

| Méthode | Chemin | Rôles | Propriété | Succès | Erreurs |
|---|---|---|---|---|---|
| `POST` | `/api/v1/donors` | `DONOR` | profil créé pour le compte du jeton | 201 `DonorResponse` + `Location` | 400 `VALIDATION_ERROR`, `MALFORMED_JSON` ; 401 ; 403 rôle ; 409 `DONOR_ALREADY_REGISTERED`, `CIN_ALREADY_EXISTS`, `EMAIL_ALREADY_EXISTS`, `UNIQUE_CONSTRAINT_VIOLATION` |
| `GET` | `/api/v1/donors/me` | `DONOR` | donneur du jeton | 200 `DonorResponse` | 401 ; 403 rôle ; 404 `DONOR_NOT_FOUND` ; 409 `DONOR_IDENTITY_MISMATCH` |
| `PUT` | `/api/v1/donors/me` | `DONOR` | donneur du jeton | 200 `DonorResponse` | 400 `VALIDATION_ERROR`, `MALFORMED_JSON` ; 401 ; 403 rôle ; 404 `DONOR_NOT_FOUND` ; 409 `DONOR_IDENTITY_MISMATCH`, `CIN_ALREADY_EXISTS`, `EMAIL_ALREADY_EXISTS`, `UNIQUE_CONSTRAINT_VIOLATION` |
| `GET` | `/api/v1/donors/me/eligibility` | `DONOR` | donneur du jeton | 200 `EligibilityResponse` | 401 ; 403 rôle ; 404 `DONOR_NOT_FOUND` ; 409 `DONOR_IDENTITY_MISMATCH` |
| `GET` | `/api/v1/donors` | `COLLECTION_AGENT`, `ADMIN` | — | 200 page de `DonorResponse` | 400 `VALIDATION_ERROR` ; 401 ; 403 rôle |
| `GET` | `/api/v1/donors/{id}/eligibility` | `DONOR`, `COLLECTION_AGENT`, `ADMIN` | un `DONOR` : lui-même seulement | 200 `EligibilityResponse` | 400 `VALIDATION_ERROR` ; 401 ; 403 rôle ; 403 `DONOR_NOT_OWNED` ; 404 `DONOR_NOT_FOUND` ; 409 `DONOR_IDENTITY_MISMATCH` |
| `POST` | `/api/v1/donors/{id}/deferrals` | `COLLECTION_AGENT` | — | 201 `DeferralResponse`, sans `Location` | 400 `VALIDATION_ERROR`, `MALFORMED_JSON`, `DEFERRAL_END_DATE_REQUIRED`, `DEFERRAL_END_DATE_INVALID` ; 401 ; 403 rôle ; 404 `DONOR_NOT_FOUND` ; 409 `UNIQUE_CONSTRAINT_VIOLATION` (motif trop long, §1) |
| `PUT` | `/api/v1/donors/{id}` | `DONOR`, `COLLECTION_AGENT`, `ADMIN` | un `DONOR` : lui-même seulement | 200 `DonorResponse` | 400 `VALIDATION_ERROR`, `MALFORMED_JSON` ; 401 ; 403 rôle ; 403 `DONOR_NOT_OWNED` ; 404 `DONOR_NOT_FOUND` ; 409 `DONOR_IDENTITY_MISMATCH`, `CIN_ALREADY_EXISTS`, `EMAIL_ALREADY_EXISTS`, `UNIQUE_CONSTRAINT_VIOLATION` |
| `DELETE` | `/api/v1/donors/{id}` | `DONOR`, `COLLECTION_AGENT`, `ADMIN` | un `DONOR` : lui-même seulement | 204 (désactivation, §2.3) | 400 `VALIDATION_ERROR` ; 401 ; 403 rôle ; 403 `DONOR_NOT_OWNED` ; 404 `DONOR_NOT_FOUND` ; 409 `DONOR_IDENTITY_MISMATCH` |

- `GET /donors` accepte les paramètres facultatifs `bloodGroup`, `city` (égalité, sans tenir compte de la casse), `page`, `size` (20 par défaut) et `sort`.
- **Tri** : `sort=<propriété>[,asc|desc]`, répétable, sur ces propriétés seulement : `id`, `fullName`, `email`, `cin`, `bloodGroup`, `city`, `latitude`, `longitude`, `lastDonationDate`, `nextEligibleDate`, `status`. Toute autre propriété, ou l'option `ignorecase` → 400 `VALIDATION_ERROR`, `errors` = `[{"field": "sort", ...}]`.
- Propriété : l'existence du donneur est vérifiée **avant** la propriété (404 avant 403). Un compte `DONOR` sans profil reçoit 403 `DONOR_NOT_OWNED` sur l'identifiant d'un donneur existant.
- `GET /donors/me/eligibility` est l'endpoint appelé par MS2 (Feign, jeton relayé) à la prise de rendez-vous ; MS2 enregistre le `donorId` renvoyé.

### 4.1 Règles d'erreur communes

Format Problem Details (guide §9) avec un `code` stable, sauf mention contraire.

- **400** `VALIDATION_ERROR` : champ ou paramètre invalide, y compris un `{id}` non numérique, un paramètre mal typé, un tri inconnu ou un texte de plus de 255 caractères (nom, e-mail, CIN, ville, motif d'ajournement) ; `errors` = liste de `{field, message}`.
- **400** `MALFORMED_JSON` : corps absent, JSON illisible ou valeur d'énumération inconnue.
- **401** (jeton absent ou invalide) et **403** de rôle : **sans corps**.
- **403** de propriété : Problem Details avec `code`.
- Mauvais rôle **et** corps invalide : **400**, car la validation précède `@PreAuthorize`.
- **405** et **415** : Problem Details sans `code`.

## 5. Règles métier → code d'erreur stable

| Règle | HTTP | `code` |
|---|---|---|
| Compte (`sub` ou `preferred_username`) déjà inscrit | 409 | `DONOR_ALREADY_REGISTERED` |
| CIN déjà utilisé | 409 | `CIN_ALREADY_EXISTS` |
| E-mail déjà utilisé | 409 | `EMAIL_ALREADY_EXISTS` |
| Contrainte de base violée : deux écritures simultanées sur la même valeur unique | 409 | `UNIQUE_CONSTRAINT_VIOLATION` |
| Compte Keycloak différent de celui rattaché au profil (§2.1) | 409 | `DONOR_IDENTITY_MISMATCH` |
| Donneur inexistant, ou aucun profil pour le compte | 404 | `DONOR_NOT_FOUND` |
| Un `DONOR` agit sur le profil d'un autre | 403 | `DONOR_NOT_OWNED` |
| Ajournement non permanent sans date de fin | 400 | `DEFERRAL_END_DATE_REQUIRED` |
| Date de fin antérieure à la date de début | 400 | `DEFERRAL_END_DATE_INVALID` |

## 6. Événements produits

Enveloppe, payload et exemples : [events.md](events.md) §1, §4.1 et §4.2. Publication **après commit** sur `damlink.events`. Les trois portent le même payload : l'état complet du donneur.

| Clé de routage | Moment de publication | Consommateurs |
|---|---|---|
| `donor.registered` | `POST /donors` | MS7 |
| `donor.updated` | changement de `bloodGroup`, `latitude`, `longitude` ou `keycloakUsername` ; un changement de ville, de nom, d'e-mail ou de CIN seul ne publie rien | MS7 |
| `donor.eligibility.changed` | changement de `eligible` ou de `nextEligibleDate` : don, ajournement saisi, poche rejetée, désactivation (§2.3), fin de délai ou d'ajournement (contrôle périodique, §9) | MS7 |

```json
{ "donorId": 1, "keycloakUsername": "donor1", "bloodGroup": "O_NEG", "latitude": 36.8335, "longitude": 10.1815,
  "eligible": true, "nextEligibleDate": null, "occurredAt": "2026-12-09T09:00:00Z" }
```

`occurredAt` est l'instant du changement dans MS1 (précision milliseconde), identique dans l'enveloppe et le payload. `nextEligibleDate` suit §2.2 (ajournements compris).

Pas d'Outbox : si RabbitMQ est arrêté au moment de l'envoi, l'échec est journalisé et l'événement est perdu ; la donnée reste enregistrée.

## 7. Événements consommés

| File (+ `.dlq`) | Événement | Champs exigés | Effet |
|---|---|---|---|
| `donor-service.donation.collected` | `donation.collected` (MS2) | `eventId`, `donorId`, `bagCode`, `collectedAt` | `lastDonationDate` = date de `collectedAt` (`Africa/Tunis`) ; fin du délai = cette date + `min-days-between-donations` ; jamais de recul si un don plus ancien arrive en retard ; puis `donor.eligibility.changed` |
| `donor-service.bag.rejected` | `bag.rejected` (MS3) | `eventId`, `donorId`, `bagCode`, `reason`, `rejectedAt` | selon `reasonCategory` (ci-dessous) |

`reasonCategory` de `bag.rejected` :

| Valeur | Effet |
|---|---|
| `MEDICAL` | ajournement de précaution non permanent de `rejection-deferral-days` jours à partir de la date de `rejectedAt` (`Africa/Tunis`) : le donneur peut redonner à cette date + `rejection-deferral-days` ; puis `donor.eligibility.changed` |
| `TECHNICAL` | aucun ajournement, aucun événement |
| absente ou inconnue | traitée comme `MEDICAL`, avec un WARN |

- Idempotence : `eventId` enregistré dans `processed_events`, dans la même transaction que le traitement ; un `eventId` déjà vu est ignoré.
- Erreurs : 3 tentatives, puis DLQ. Un champ exigé absent mène à la DLQ.
- Donneur inconnu : WARN et acquittement.
- Le `bloodGroup` de `donation.collected` n'est pas recopié sur le profil (WARN s'il est différent).
- `bag.rejected` ne porte aucun marqueur médical : MS1 ne connaît que la catégorie et le motif en texte libre.

MS1 **ne consomme pas** `transfusion.reaction.reported` : un consommateur n'appelle aucun service et MS5 ne connaît pas le donneur. MS3 en est le seul consommateur.

## 8. Appels Feign

Aucun. MS1 est appelé par MS2 (`GET /api/v1/donors/me/eligibility`).

## 9. Paramètres

| Propriété | Valeur par défaut | Fichier | Rôle |
|---|---|---|---|
| `damlink.donor.min-days-between-donations` | `56` | `config-repo/donor-service.properties` | délai minimal entre deux dons, en jours |
| `damlink.donor.rejection-deferral-days` | `180` | `config-repo/donor-service.properties` | ajournement de précaution après un rejet `MEDICAL`, en jours |
| `damlink.donor.eligibility-refresh.initial-delay` | `PT1M` | `application.properties` du service | délai avant le premier contrôle périodique de l'éligibilité (ISO-8601) |
| `damlink.donor.eligibility-refresh.fixed-delay` | `PT1H` | `application.properties` du service | délai entre deux contrôles (ISO-8601) |

## 10. Données de démonstration

Voir [demo-data.md](demo-data.md). Chargées hors profil `test`, seulement si la table `donors` est vide ; elles ne publient aucun événement.

| Donneur | Compte | Groupe | Ville (position) | État |
|---|---|---|---|---|
| 1 | `donor1` | `O_NEG` | Tunis (36.8335, 10.1815) | `ELIGIBLE` |
| 2 | `donor2` | `A_POS` | Tunis (36.8065, 10.2488) | `DEFERRED`, ajournement jusqu'au premier démarrage + 14 jours |

## 11. Historique des versions

Les versions antérieures à la 1.5 ont été numérotées rétroactivement.

| Date | Version | Auteur | Changement |
|---|---|---|---|
| 2026-12-13 | 1.1 | Amin | Lot B1 : rattachement par `preferred_username` puis `sub`, `GET /donors/me/eligibility`, 409 `DONOR_IDENTITY_MISMATCH`, `/{id}/eligibility` réservé au propriétaire pour `DONOR` |
| 2026-12-13 | 1.2 | Amin | Lot B2 (étape 0) : 409 `DONOR_IDENTITY_MISMATCH` confirmé, réinitialisation de la base de démo après recréation du realm |
| 2026-12-14 | 1.3 | Amin | Lot B4 : `PUT /donors/me`, bornes de position, mise à jour de `keycloakUsername`, règle de `nextEligibleDate`, événements produits et consommés, paramètre `damlink.donor.rejected-bag-deferral-days` |
| 2026-12-18 | 1.4 | Amin | Lot B7a : `DELETE` devient une désactivation (`INACTIVE`), `reasonCategory` de `bag.rejected`, paramètre renommé `damlink.donor.rejection-deferral-days`, erreurs 400 |
| 2026-12-18 | 1.5 | Amin | Lot B7b : structure du modèle de contrat, codes d'erreur de chaque endpoint, DTO d'ajournement, priorité des `reason`, forme de la page, paramètres `eligibility-refresh.*`, limites connues ; aucun changement de comportement. Renvois présents dans le code : ancien §4.1 → §6, §4.2 → §7, §5 → §9 ; §2.1 à §2.3 inchangés |
| 2026-12-19 | 1.6 | Amin | Lot B8 : texte de plus de 255 caractères → 400 `VALIDATION_ERROR` (et non 409) ; tri limité aux propriétés listées, sinon 400 sur `sort` (500 auparavant) |
