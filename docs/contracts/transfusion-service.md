# Contrat d'API — transfusion-service (MS5)

- **Port :** `8085`
- **Nom Eureka :** `TRANSFUSION-SERVICE`
- **Base de données :** `damlink_transfusion` (MySQL)
- **Préfixes Gateway :** `/api/v1/hospitals/**`, `/api/v1/patients/**`, `/api/v1/transfusions/**`

## 1. Endpoints REST

### 1.1 Hôpitaux
* **`POST /api/v1/hospitals`** — Rôle : `ADMIN`
    * **Request Body :** `{ "name": "CHU Charles Nicolle", "city": "Tunis", "address": "Boulevard du 9 Avril", "phone": "+21671578000" }`
    * **Réponses :** `201 Created` | `409 Conflict` (`HOSPITAL_ALREADY_EXISTS`)
* **`GET /api/v1/hospitals/{id}`** — Rôles : `HOSPITAL` (son propre `hospital_id` seulement, sinon `403 FORBIDDEN`), `STOCK_MANAGER`, `ADMIN`. Appel interne de `stock-service` (MS4) avec le jeton HOSPITAL relayé lors d'une commande.
    * **Réponse (`HospitalResponse`) :** `{ "id": 1, "name": "CHU démo Tunis", "city": "Tunis", "address": "…", "phone": "…", "active": true, "createdAt": "…" }` ; MS4 ne lit que `id`, `name`, `active`.
    * **Réponses :** `200 OK` | `401` | `403 Forbidden` | `404 Not Found` (`HOSPITAL_NOT_FOUND`)
    * **Données de démo** (profil hors `test`, table vide seulement) : hôpital **1** « CHU démo Tunis » et hôpital **2** « Hôpital démo Sfax », actifs, alignés sur les claims `hospital_id` de `hospital1` et `hospital2` (demo-data.md §2).

### 1.2 Patients
* **`POST /api/v1/patients`** — Rôle : `HOSPITAL`
    * **Request Body :** `{ "anonymousCode": "PAT-2026-001", "bloodGroup": "A_POS", "birthYear": 1985 }`
    * **Réponses :** `201 Created` | `400 Bad Request` | `409 Conflict` (`PATIENT_CODE_EXISTS`)

### 1.3 Transfusions
* **`POST /api/v1/transfusions`** — Rôle : `HOSPITAL`
    * **Request Body :** `{ "patientId": 1, "unitCode": "DL-2026-900003", "nurseName": "Amira Ben Ali", "notes": "RAS" }`
    * **Règles métier :**
        1. Appel synchrone `GET /api/v1/units/{code}` vers `stock-service` (Feign, jeton HOSPITAL relayé, **un seul** circuit breaker : celui d'OpenFeign). Réponse lue avec les noms du contrat stock-service §3 (`UnitResponse` : `code`, `bloodGroup`, `productType`, `status`, `expiryDate`, `expired`, `deliveredToHospitalId`).
            * MS4 répond 404 → `404 Not Found` (`UNIT_NOT_FOUND`) ;
            * MS4 répond 401 / 403 → statut **relayé tel quel** (`REMOTE_ACCESS_DENIED`), jamais 503. Cas typique : un hôpital demande une unité délivrée à un autre hôpital (MS4 refuse en 403) ;
            * MS4 répond 400, 409 ou un autre 4xx → même statut, `code` de MS4 relayé (`REMOTE_REQUEST_REJECTED` s'il est absent), jamais 503 ;
            * panne, délai dépassé, 5xx, circuit ouvert → `503 Service Unavailable` (`STOCK_SERVICE_UNAVAILABLE`).
        2. Vérification que l'unité est livrée (`status = DELIVERED`) et que `deliveredToHospitalId` = `hospital_id` du JWT → sinon `409 Conflict` (`UNIT_NOT_AVAILABLE_FOR_HOSPITAL`) ; unité périmée (`expired = true` ou `expiryDate` passée) → `409 Conflict` (`UNIT_EXPIRED`).
        3. Vérification compatibilité ABO/Rhésus entre l'unité et le patient → sinon `409 Conflict` (`INCOMPATIBLE_BLOOD_GROUP`).
        4. Vérification que l'unité n'a pas déjà été transfusée → sinon `409 Conflict` (`UNIT_ALREADY_TRANSFUSED`).
        5. Après commit : publication de `transfusion.recorded`.
    * **Réponses :** `201 Created` | `401` | `403 Forbidden` | `404 Not Found` | `409 Conflict` | `503 Service Unavailable`
* **`GET /api/v1/patients/{id}/transfusions`** — Rôle : `HOSPITAL`
    * **Réponses :** `200 OK` | `403 Forbidden` | `404 Not Found`

### 1.4 Réactions indésirables & Traçabilité
* **`POST /api/v1/transfusions/{id}/reactions`** — Rôle : `HOSPITAL`
    * **Request Body :** `{ "reactionType": "FEBRILE", "severity": "MODERATE", "description": "Fièvre 38.5°C 20 min après début" }`
    * **Réponses :** `201 Created` | `404 Not Found`
* **`GET /api/v1/transfusions/units/{code}/trace`** — Rôles : `ADMIN`, `QUALITY_AGENT`
    * Sous `/transfusions/**` car le préfixe `/api/v1/units/**` appartient à MS4 dans la Gateway (ancien chemin `/api/v1/units/{code}/trace` supprimé).
    * **Réponses :** `200 OK` | `401` | `403` | `404 Not Found` (`UNIT_TRACE_NOT_FOUND` : aucune transfusion pour cette unité)

### 1.5 Erreurs communes
* `400` `VALIDATION_ERROR` avec `errors` = liste `{field, message}` (champ ou paramètre invalide) ; `400` `MALFORMED_JSON` (corps absent ou illisible).
* `403` `HOSPITAL_CLAIM_MISSING` : jeton `HOSPITAL` sans claim `hospital_id` exploitable (même code que MS4). `403` `FORBIDDEN` : ressource d'un autre hôpital. Un refus de rôle donne un `403` sans corps.

## 2. Événements RabbitMQ (Exchange : `damlink.events`)

* **Publié :** `transfusion.recorded` (Routing key : `transfusion.recorded`)
    * Enveloppe standard : `eventId`, `type`, `version`, `occurredAt`, `source`, `payload` (voir [`events.md`](events.md)).
    * Payload : `{ "transfusionId": 10, "unitCode": "DL-2026-900003", "hospitalId": 1, "transfusedAt": "2026-12-09T16:40:00Z" }`.
    * Publié **après commit** ; dates (`occurredAt`, `transfusedAt`) au format ISO-8601 UTC (sérialisation avec l'`ObjectMapper` de Spring Boot). Consommé par MS4 (`stock-service.transfusion.recorded` : unité `DELIVERED → TRANSFUSED`).
* **Publié :** `transfusion.reaction.reported` (Routing key : `transfusion.reaction.reported`)
    * Même enveloppe standard.
    * Payload : `{ "reactionId": 7, "transfusionId": 10, "unitCode": "DL-2026-900003", "hospitalId": 1, "severity": "MODERATE", "reactionType": "FEBRILE" }`.

## 3. Historique des versions

| Date | Changement |
|---|---|
| 18/12/2026 | Lot B7a : 4xx de MS4 relayés (jamais 503), `HOSPITAL_CLAIM_MISSING` (remplace `MISSING_HOSPITAL_ID` et `INVALID_HOSPITAL_ID`), erreurs 400 (§1.5) |
| 14/12/2026 | Lot B3 : traçabilité déplacée de `/api/v1/units/{code}/trace` vers `/api/v1/transfusions/units/{code}/trace` (routage Gateway) |
| 13/12/2026 | Lot B2 : rôles de `GET /hospitals/{id}` (HOSPITAL propriétaire, STOCK_MANAGER, ADMIN), champ `active`, hôpitaux de démo 1 et 2 ; règles de `POST /transfusions` alignées sur `UnitResponse` de MS4, 404 `UNIT_NOT_FOUND`, 401/403 relayés, 503 seulement en cas de panne ; dates ISO dans les événements |
