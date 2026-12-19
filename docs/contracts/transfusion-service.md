# Contrat — transfusion-service (MS5 · Transfusion)

> **Statut : validé**
> Responsable : à attribuer (guide §2.1) · Port : 8085 · Base : MySQL `damlink_transfusion` · Nom Eureka : `TRANSFUSION-SERVICE`
> Version : 1.4 — 2026-12-18

On code contre ce contrat ; toute modification passe par une ligne dans l'historique (§11) et est annoncée à MS3 et MS4.

---

## 1. Rôle et limites

**Fait** : hôpitaux, patients anonymisés, transfusions (contrôle de l'unité et de la compatibilité ABO/Rhésus), réactions indésirables, traçabilité d'une unité.
**Ne fait pas** : ni stock ni commandes (MS4), ni analyses (MS3). Il ne connaît pas le donneur d'une unité.

Limites connues :

- Contraintes de la base : un doublon écrit en même temps par une autre requête donne 409 `UNIQUE_CONSTRAINT_VIOLATION` ; une valeur trop longue donne 400 `VALIDATION_ERROR` (`errors[0].field` = `corps`, sans le nom du champ).
- La borne haute de `birthYear` (2026) est écrite en dur dans le DTO : une année de naissance postérieure est refusée.
- Aucun endpoint ne modifie ni ne désactive un hôpital.

## 2. Entités

| Enum | Valeurs |
|---|---|
| `BloodGroup` | `A_POS, A_NEG, B_POS, B_NEG, AB_POS, AB_NEG, O_POS, O_NEG` (guide §6.2) |
| `ReactionType` | `FEBRILE, ALLERGIC, HEMOLYTIC, TACO, TRALI, OTHER` |
| `ReactionSeverity` | `MILD, MODERATE, SEVERE, LIFE_THREATENING` |

### `Hospital` (table `hospitals`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | valeur du claim `hospital_id` |
| `name` | `String` | unique, non nul | comparaison sans tenir compte de la casse |
| `city`, `address`, `phone` | `String` | non nuls | |
| `active` | `boolean` | non nul | `true` à la création |
| `createdAt` | `Instant` | non nul | |

### `Patient` (table `patients`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | |
| `anonymousCode` | `String` | unique, non nul | unique entre tous les hôpitaux ; aucune donnée nominative |
| `bloodGroup` | `BloodGroup` | non nul | |
| `birthYear` | `Integer` | non nul | |
| `hospitalId` | `Long` | non nul | claim `hospital_id` du créateur |
| `createdAt` | `Instant` | non nul | |

### `Transfusion` (table `transfusions`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | |
| `patient` | `Patient` | non nul | |
| `unitCode` | `String` | unique, non nul | référence MS4, sans jointure |
| `hospitalId` | `Long` | non nul | |
| `nurseName` | `String` | non nul | |
| `notes` | `String` | facultatif | |
| `transfusedAt` | `Instant` | non nul | instant de l'enregistrement |
| `reactions` | liste de `AdverseReaction` | | |

### `AdverseReaction` (table `adverse_reactions`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | |
| `transfusion` | `Transfusion` | non nul | plusieurs réactions possibles par transfusion |
| `reactionType`, `severity` | `ReactionType`, `ReactionSeverity` | non nuls | |
| `description` | `String` | non nul, 1000 | |
| `reportedAt` | `Instant` | non nul | |

## 3. DTO

### `HospitalRequest` → `HospitalResponse`

```java
public record HospitalRequest(@NotBlank String name, @NotBlank String city, @NotBlank String address,
        @NotBlank String phone) {}
public record HospitalResponse(Long id, String name, String city, String address, String phone, boolean active,
        Instant createdAt) {}
```

```json
{ "name": "CHU Charles Nicolle", "city": "Tunis", "address": "Boulevard du 9 Avril", "phone": "+21671578000" }
```

```json
{ "id": 3, "name": "CHU Charles Nicolle", "city": "Tunis", "address": "Boulevard du 9 Avril",
  "phone": "+21671578000", "active": true, "createdAt": "2026-12-18T09:00:00Z" }
```

MS4 ne lit que `id`, `name` et `active`.

### `PatientRequest` → `PatientResponse`

```java
public record PatientRequest(@NotBlank String anonymousCode, @NotNull BloodGroup bloodGroup,
        @NotNull @Min(1900) @Max(2026) Integer birthYear) {}
public record PatientResponse(Long id, String anonymousCode, BloodGroup bloodGroup, Integer birthYear,
        Long hospitalId, Instant createdAt) {}
```

```json
{ "anonymousCode": "PAT-2026-001", "bloodGroup": "A_POS", "birthYear": 1985 }
```

```json
{ "id": 1, "anonymousCode": "PAT-2026-001", "bloodGroup": "A_POS", "birthYear": 1985, "hospitalId": 1,
  "createdAt": "2026-12-18T09:05:00Z" }
```

### `TransfusionRequest` → `TransfusionResponse`

```java
public record TransfusionRequest(@NotNull Long patientId, @NotBlank String unitCode, @NotBlank String nurseName,
        String notes) {}
public record TransfusionResponse(Long id, Long patientId, String patientAnonymousCode,
        BloodGroup patientBloodGroup, String unitCode, Long hospitalId, String nurseName, String notes,
        Instant transfusedAt, List<ReactionResponse> reactions) {}
```

```json
{ "patientId": 1, "unitCode": "DL-2026-900003", "nurseName": "Amira Ben Ali", "notes": "RAS" }
```

```json
{ "id": 10, "patientId": 1, "patientAnonymousCode": "PAT-2026-001", "patientBloodGroup": "A_POS",
  "unitCode": "DL-2026-900003", "hospitalId": 1, "nurseName": "Amira Ben Ali", "notes": "RAS",
  "transfusedAt": "2026-12-09T16:40:00Z", "reactions": [] }
```

### `ReactionRequest` → `ReactionResponse`

```java
public record ReactionRequest(@NotNull ReactionType reactionType, @NotNull ReactionSeverity severity,
        @NotBlank String description) {}
public record ReactionResponse(Long id, Long transfusionId, ReactionType reactionType, ReactionSeverity severity,
        String description, Instant reportedAt) {}
```

```json
{ "reactionType": "FEBRILE", "severity": "MODERATE", "description": "Fièvre 38.5 °C 20 min après le début" }
```

```json
{ "id": 7, "transfusionId": 10, "reactionType": "FEBRILE", "severity": "MODERATE",
  "description": "Fièvre 38.5 °C 20 min après le début", "reportedAt": "2026-12-09T17:05:00Z" }
```

### `UnitTraceResponse`

```java
public record UnitTraceResponse(String unitCode, Long transfusionId, Instant transfusedAt, String nurseName,
        String notes, HospitalResponse hospital, String patientAnonymousCode, BloodGroup patientBloodGroup,
        List<ReactionResponse> reactions) {}
```

```json
{ "unitCode": "DL-2026-900003", "transfusionId": 10, "transfusedAt": "2026-12-09T16:40:00Z",
  "nurseName": "Amira Ben Ali", "notes": "RAS",
  "hospital": { "id": 1, "name": "CHU démo Tunis", "city": "Tunis", "address": "Boulevard du 9 Avril, Tunis",
    "phone": "+21671000001", "active": true, "createdAt": "2026-12-09T08:00:00Z" },
  "patientAnonymousCode": "PAT-2026-001", "patientBloodGroup": "A_POS", "reactions": [] }
```

`hospital` vaut `null` si l'hôpital de la transfusion n'existe pas dans la base.

## 4. Endpoints

Base : `http://localhost:8090` (via la Gateway). « rôle » désigne le refus de rôle, sans corps (§4.1). Aucune création ne renvoie d'en-tête `Location`. Les listes ne sont pas paginées.

| Méthode | Chemin | Rôles | Propriété | Succès | Erreurs |
|---|---|---|---|---|---|
| `POST` | `/api/v1/hospitals` | `ADMIN` | — | 201 `HospitalResponse` | 400 `VALIDATION_ERROR`, `MALFORMED_JSON` ; 401 ; 403 rôle ; 409 `HOSPITAL_ALREADY_EXISTS` |
| `GET` | `/api/v1/hospitals/{id}` | `HOSPITAL`, `STOCK_MANAGER`, `ADMIN` | un `HOSPITAL` : son `hospital_id` seulement | 200 `HospitalResponse` | 400 `VALIDATION_ERROR` ; 401 ; 403 rôle ; 403 `HOSPITAL_CLAIM_MISSING`, `FORBIDDEN` ; 404 `HOSPITAL_NOT_FOUND` |
| `POST` | `/api/v1/patients` | `HOSPITAL` | patient rattaché au `hospital_id` du jeton | 201 `PatientResponse` | 400 `VALIDATION_ERROR`, `MALFORMED_JSON` ; 401 ; 403 rôle ; 403 `HOSPITAL_CLAIM_MISSING` ; 409 `PATIENT_CODE_EXISTS` |
| `GET` | `/api/v1/patients/{id}/transfusions` | `HOSPITAL` | patient de son hôpital | 200 liste de `TransfusionResponse`, de la plus récente à la plus ancienne | 400 `VALIDATION_ERROR` ; 401 ; 403 rôle ; 403 `HOSPITAL_CLAIM_MISSING`, `FORBIDDEN` ; 404 `PATIENT_NOT_FOUND` |
| `POST` | `/api/v1/transfusions` | `HOSPITAL` | patient de son hôpital ; unité délivrée à son hôpital | 201 `TransfusionResponse` | 400 `VALIDATION_ERROR`, `MALFORMED_JSON` ; 401 ; 403 rôle ; 403 `HOSPITAL_CLAIM_MISSING`, `FORBIDDEN` ; 404 `PATIENT_NOT_FOUND`, `UNIT_NOT_FOUND` ; 409 `UNIT_ALREADY_TRANSFUSED`, `UNIT_NOT_AVAILABLE_FOR_HOSPITAL`, `UNIT_EXPIRED`, `INCOMPATIBLE_BLOOD_GROUP` ; 503 `STOCK_SERVICE_UNAVAILABLE` ; réponses de MS4 relayées (§5.1) : 401 ou 403 `REMOTE_ACCESS_DENIED`, autre 4xx `REMOTE_REQUEST_REJECTED` |
| `POST` | `/api/v1/transfusions/{id}/reactions` | `HOSPITAL` | transfusion de son hôpital | 201 `ReactionResponse` | 400 `VALIDATION_ERROR`, `MALFORMED_JSON` ; 401 ; 403 rôle ; 403 `HOSPITAL_CLAIM_MISSING`, `FORBIDDEN` ; 404 `TRANSFUSION_NOT_FOUND` |
| `GET` | `/api/v1/transfusions/units/{code}/trace` | `ADMIN`, `QUALITY_AGENT` | — | 200 `UnitTraceResponse` | 401 ; 403 rôle ; 404 `UNIT_TRACE_NOT_FOUND` (aucune transfusion pour cette unité) |

- `GET /hospitals/{id}` : pour un `HOSPITAL`, la propriété est contrôlée **avant** l'existence (403 avant 404), afin de ne pas révéler l'existence d'un autre hôpital. Pour les patients et les transfusions, l'existence est contrôlée d'abord (404 avant 403). `GET /hospitals/{id}` est aussi appelé par MS4 lors d'une commande, avec le jeton `HOSPITAL` relayé.
- La traçabilité est sous `/transfusions/**` car le préfixe `/api/v1/units/**` appartient à MS4 dans la Gateway. Le rôle `QUALITY_AGENT` est conservé pour cet endpoint (décision du 18/12/2026).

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
| Jeton sans claim `hospital_id` exploitable (même code que MS4) | 403 | `HOSPITAL_CLAIM_MISSING` |
| Ressource d'un autre hôpital | 403 | `FORBIDDEN` |
| Hôpital inexistant | 404 | `HOSPITAL_NOT_FOUND` |
| Patient inexistant | 404 | `PATIENT_NOT_FOUND` |
| Transfusion inexistante | 404 | `TRANSFUSION_NOT_FOUND` |
| Unité inconnue de MS4 | 404 | `UNIT_NOT_FOUND` |
| Aucune transfusion enregistrée pour l'unité | 404 | `UNIT_TRACE_NOT_FOUND` |
| Nom d'hôpital déjà utilisé | 409 | `HOSPITAL_ALREADY_EXISTS` |
| Code anonyme déjà utilisé | 409 | `PATIENT_CODE_EXISTS` |
| Unité déjà transfusée | 409 | `UNIT_ALREADY_TRANSFUSED` |
| Unité non `DELIVERED`, ou `deliveredToHospitalId` différent de `hospital_id` | 409 | `UNIT_NOT_AVAILABLE_FOR_HOSPITAL` |
| Unité périmée (`expired` = `true` ou `expiryDate` passée) | 409 | `UNIT_EXPIRED` |
| Incompatibilité ABO/Rhésus | 409 | `INCOMPATIBLE_BLOOD_GROUP` |
| MS4 refuse l'accès à l'unité (401 ou 403) | 401, 403 | `REMOTE_ACCESS_DENIED` |
| MS4 refuse la requête (autre 4xx), sans `code` dans sa réponse | statut de MS4 | `REMOTE_REQUEST_REJECTED` |
| MS4 injoignable | 503 | `STOCK_SERVICE_UNAVAILABLE` |
| Contrainte unique violée en base (écritures simultanées) | 409 | `UNIQUE_CONSTRAINT_VIOLATION` |
| Valeur trop longue pour la base | 400 | `VALIDATION_ERROR` |
| Autre violation d'intégrité : défaut du service, journalisé | 500 | `INTERNAL_ERROR` |

### 5.1 Enregistrement d'une transfusion (`POST /transfusions`)

Ordre des contrôles :

1. claim `hospital_id` (403 `HOSPITAL_CLAIM_MISSING`) ;
2. patient existant (404 `PATIENT_NOT_FOUND`) ;
3. patient de l'hôpital (403 `FORBIDDEN`) ;
4. unité pas encore transfusée, dans la base de MS5 (409 `UNIT_ALREADY_TRANSFUSED`), **avant** tout appel à MS4 ;
5. lecture de l'unité dans MS4 (tableau ci-dessous) ;
6. unité délivrée à l'hôpital (409 `UNIT_NOT_AVAILABLE_FOR_HOSPITAL`) ;
7. péremption (409 `UNIT_EXPIRED`) ;
8. compatibilité (409 `INCOMPATIBLE_BLOOD_GROUP`).

| Réponse de MS4 | Résultat |
|---|---|
| 200 | suite des contrôles |
| 404 | **404** `UNIT_NOT_FOUND` |
| 401 / 403 | même statut, `REMOTE_ACCESS_DENIED`, jamais 503. Cas typique : unité délivrée à un autre hôpital |
| 400, 409 ou autre 4xx | même statut, `code` de MS4 (`REMOTE_REQUEST_REJECTED` par défaut), jamais 503 |
| injoignable, délai dépassé, erreur 5xx, circuit ouvert | **503** `STOCK_SERVICE_UNAVAILABLE` |

Groupes compatibles :

| Patient | Unités acceptées |
|---|---|
| `O_NEG` | `O_NEG` |
| `O_POS` | `O_NEG`, `O_POS` |
| `A_NEG` | `O_NEG`, `A_NEG` |
| `A_POS` | `O_NEG`, `O_POS`, `A_NEG`, `A_POS` |
| `B_NEG` | `O_NEG`, `B_NEG` |
| `B_POS` | `O_NEG`, `O_POS`, `B_NEG`, `B_POS` |
| `AB_NEG` | `O_NEG`, `A_NEG`, `B_NEG`, `AB_NEG` |
| `AB_POS` | tous |

## 6. Événements produits

Enveloppe et détail : [events.md](events.md) §1, §4.7 et §4.8. Publication **après commit** ; dates au format ISO-8601 UTC.

| Clé de routage | Moment de publication | Consommateurs |
|---|---|---|
| `transfusion.recorded` | `POST /transfusions` | MS4 (`stock-service.transfusion.recorded` : unité `DELIVERED` → `TRANSFUSED`) |
| `transfusion.reaction.reported` | `POST /transfusions/{id}/reactions` | MS3 seul (`lab-service.transfusion.reaction.reported` : analyse à réexaminer) |

```json
{ "transfusionId": 10, "unitCode": "DL-2026-900003", "hospitalId": 1, "transfusedAt": "2026-12-09T16:40:00Z" }
```

```json
{ "reactionId": 7, "transfusionId": 10, "unitCode": "DL-2026-900003", "hospitalId": 1,
  "severity": "MODERATE", "reactionType": "FEBRILE" }
```

Pas d'Outbox : si RabbitMQ est arrêté au moment de l'envoi, l'échec est journalisé et l'événement est perdu ; la donnée reste enregistrée.

## 7. Événements consommés

Aucun.

## 8. Appels Feign

| Service appelé (nom Eureka) | Endpoint | Pourquoi | Repli |
|---|---|---|---|
| `stock-service` | `GET /api/v1/units/{code}` | vérifier l'unité avant la transfusion, jeton `HOSPITAL` relayé | 4xx relayés ; panne → 503 `STOCK_SERVICE_UNAVAILABLE` (§5.1) |

Champs lus, aux noms du contrat [stock-service.md](stock-service.md) §3 : `code`, `bloodGroup`, `productType`, `status`, `expiryDate`, `expired`, `deliveredToHospitalId`.

## 9. Paramètres Config Server

Aucun paramètre `damlink.transfusion.*`. Les valeurs communes (Eureka, Keycloak, RabbitMQ, Feign) viennent de `config-repo/application.properties`.

## 10. Données de démonstration

Voir [demo-data.md](demo-data.md) §2. Chargées hors profil `test`, seulement si la table `hospitals` est vide. Aucun patient ni aucune transfusion de démonstration.

| Hôpital | Nom | Ville | Compte |
|---|---|---|---|
| 1 | CHU démo Tunis | Tunis | `hospital1` (claim `hospital_id` = 1) |
| 2 | Hôpital démo Sfax | Sfax | `hospital2` (claim `hospital_id` = 2) |

Si la base attribue d'autres identifiants que 1 et 2, le service l'écrit en ERROR dans son journal : vider la table `hospitals` et réinitialiser son `AUTO_INCREMENT`.

## 11. Historique des versions

Les versions antérieures à la 1.4 ont été numérotées rétroactivement.

| Date | Version | Auteur | Changement |
|---|---|---|---|
| 2026-12-13 | 1.1 | Amin | Lot B2 : rôles de `GET /hospitals/{id}` (HOSPITAL propriétaire, STOCK_MANAGER, ADMIN), champ `active`, hôpitaux de démo 1 et 2 ; règles de `POST /transfusions` alignées sur `UnitResponse` de MS4, 404 `UNIT_NOT_FOUND`, 401/403 relayés, 503 seulement en cas de panne ; dates ISO dans les événements |
| 2026-12-14 | 1.2 | Amin | Lot B3 : traçabilité déplacée de `/api/v1/units/{code}/trace` vers `/api/v1/transfusions/units/{code}/trace` (routage Gateway) |
| 2026-12-18 | 1.3 | Amin | Lot B7a : 4xx de MS4 relayés (jamais 503), `HOSPITAL_CLAIM_MISSING` (remplace `MISSING_HOSPITAL_ID` et `INVALID_HOSPITAL_ID`), erreurs 400 |
| 2026-12-18 | 1.4 | Amin | Lot B7b : structure du modèle de contrat, codes d'erreur de chaque endpoint, ordre réel des contrôles de `POST /transfusions`, DTO de réponse, MS3 seul consommateur de la réaction, limites connues ; comportement changé sur un seul point : violation de contrainte de la base en 409 `UNIQUE_CONSTRAINT_VIOLATION` ou 400 `VALIDATION_ERROR` au lieu de 500 (§5). Renvois présents dans le code : ancien §1.1 (hôpitaux de démo) → §10, §1.5 → §4.1 |
