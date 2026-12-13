# Contrat d'API — transfusion-service (MS5)

- **Port :** `8085`
- **Nom Eureka :** `TRANSFUSION-SERVICE`
- **Base de données :** `damlink_transfusion` (MySQL)
- **Préfixe des routes :** `/api/v1`

## 1. Endpoints REST

### 1.1 Hôpitaux
* **`POST /api/v1/hospitals`** — Rôle : `ADMIN`
    * **Request Body :** `{ "name": "CHU Charles Nicolle", "city": "Tunis", "address": "Boulevard du 9 Avril", "phone": "+21671578000" }`
    * **Réponses :** `201 Created` | `409 Conflict` (`HOSPITAL_ALREADY_EXISTS`)
* **`GET /api/v1/hospitals/{id}`** — Rôle : Tout utilisateur authentifié (appel interne `stock-service`)
    * **Réponses :** `200 OK` | `404 Not Found` (`HOSPITAL_NOT_FOUND`)

### 1.2 Patients
* **`POST /api/v1/patients`** — Rôle : `HOSPITAL`
    * **Request Body :** `{ "anonymousCode": "PAT-2026-001", "bloodGroup": "A_POS", "birthYear": 1985 }`
    * **Réponses :** `201 Created` | `400 Bad Request` | `409 Conflict` (`PATIENT_CODE_EXISTS`)

### 1.3 Transfusions
* **`POST /api/v1/transfusions`** — Rôle : `HOSPITAL`
    * **Request Body :** `{ "patientId": 1, "unitCode": "DL-2026-900003", "nurseName": "Amira Ben Ali", "notes": "RAS" }`
    * **Règles métier :**
        1. Appel synchrone `GET /api/v1/units/{code}` vers `stock-service` (avec relais JWT). Si indisponible → `503 Service Unavailable` (`STOCK_SERVICE_UNAVAILABLE`).
        2. Vérification compatibilité ABO/Rhésus entre l'unité et le patient → sinon `409 Conflict` (`INCOMPATIBLE_BLOOD_GROUP`).
        3. Vérification que l'unité est livrée (`DELIVERED`) et affectée au `hospitalId` du JWT → sinon `409 Conflict` (`UNIT_NOT_AVAILABLE_FOR_HOSPITAL`).
        4. Vérification que l'unité n'a pas déjà été transfusée → sinon `409 Conflict` (`UNIT_ALREADY_TRANSFUSED`).
    * **Réponses :** `201 Created` | `404 Not Found` | `409 Conflict` | `503 Service Unavailable`
* **`GET /api/v1/patients/{id}/transfusions`** — Rôle : `HOSPITAL`
    * **Réponses :** `200 OK` | `403 Forbidden` | `404 Not Found`

### 1.4 Réactions indésirables & Traçabilité
* **`POST /api/v1/transfusions/{id}/reactions`** — Rôle : `HOSPITAL`
    * **Request Body :** `{ "reactionType": "FEBRILE", "severity": "MODERATE", "description": "Fièvre 38.5°C 20 min après début" }`
    * **Réponses :** `201 Created` | `404 Not Found`
* **`GET /api/v1/units/{code}/trace`** — Rôles : `ADMIN`, `QUALITY_AGENT`
    * **Réponses :** `200 OK` | `404 Not Found`

## 2. Événements RabbitMQ (Exchange : `damlink.events`)

* **Publié :** `transfusion.recorded` (Routing key : `transfusion.recorded`)
    * Enveloppe standard : `eventId`, `type`, `version`, `occurredAt`, `source`, `payload` (voir [`events.md`](events.md)).
    * Payload : `{ "transfusionId": 10, "unitCode": "DL-2026-900003", "hospitalId": 1, "transfusedAt": "2026-12-09T16:40:00Z" }`.
* **Publié :** `transfusion.reaction.reported` (Routing key : `transfusion.reaction.reported`)
    * Même enveloppe standard.
    * Payload : `{ "reactionId": 7, "transfusionId": 10, "unitCode": "DL-2026-900003", "hospitalId": 1, "severity": "MODERATE", "reactionType": "FEBRILE" }`.
