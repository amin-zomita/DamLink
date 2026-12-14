# Contrat de service — MS2 · collection-service (Collectes)

- **Responsable** : Nidhal
- **Nom Eureka** : `COLLECTION-SERVICE` (`spring.application.name=collection-service`)
- **Port** : `8082`
- **Base de données** : H2 fichier (`jdbc:h2:file:./data/collection-service`)
- **Préfixes Gateway** : `/api/v1/campaigns/**`, `/api/v1/sites/**`, `/api/v1/slots/**`, `/api/v1/appointments/**`, `/api/v1/donations/**`

---

## 1. Périmètre et responsabilités
- **Gère** : les campagnes de don, les sites de collecte, les créneaux horaires (avec capacité), les rendez-vous des donneurs et l'enregistrement des actes de prélèvement.
- **Ne gère pas** : le profil ni l'éligibilité médicale du donneur (délégué à `donor-service` MS1), ni les analyses biologiques (délégué à `lab-service` MS3).

---

## 2. Endpoints REST (via Gateway `http://localhost:8090/api/v1`)

| Méthode | URI | Rôles autorisés | Codes HTTP | Description |
|---|---|---|---|---|
| `POST` | `/campaigns` | `ADMIN` | `201`, `400`, `401`, `403` | Créer une campagne de collecte |
| `GET` | `/campaigns` | Authentifié | `200`, `401` | Lister les campagnes |
| `POST` | `/sites` | `ADMIN` | `201`, `400`, `401`, `403` | Créer un site de collecte |
| `GET` | `/sites` | Authentifié | `200`, `401` | Lister les sites de collecte |
| `POST` | `/slots` | `COLLECTION_AGENT`, `ADMIN` | `201`, `400`, `401`, `403`, `404` | Créer un créneau horaire sur un site |
| `GET` | `/sites/{id}/slots?date=YYYY-MM-DD` | Authentifié | `200`, `400`, `401`, `404` | Consulter les créneaux disponibles d'un site à une date |
| `POST` | `/appointments` | `DONOR` | `201`, `400`, `401`, `403`, `404`, `409` | Prendre un rendez-vous sur un créneau (éligibilité demandée à MS1, §2.1) |
| `GET` | `/appointments/me` | `DONOR` | `200`, `401`, `403` | Consulter mes rendez-vous (filtrés par le `sub` du jeton) |
| `GET` | `/appointments/{id}` | `DONOR` (propriétaire), `COLLECTION_AGENT`, `QUALITY_AGENT` | `200`, `401`, `403`, `404` | Consulter le détail d'un rendez-vous (inclut appel interne MS6) |
| `PATCH` | `/appointments/{id}/status` | `DONOR` (annulation du sien), `COLLECTION_AGENT` | `200`, `400`, `401`, `403`, `404`, `409` | Changer l'état (`CONFIRMED`, `CANCELLED`, `NO_SHOW`) |
| `POST` | `/donations` | `COLLECTION_AGENT` | `201`, `400`, `401`, `403`, `404`, `409` | Enregistrer le prélèvement d'un rendez-vous `CONFIRMED` |

### 2.1 Prise de rendez-vous et identité du donneur (décision du 13/12/2026, lot B1)

- MS2 ne calcule **jamais** le `donorId` à partir du jeton. À `POST /appointments`, il appelle MS1 `GET /api/v1/donors/me/eligibility` (Feign par nom Eureka `donor-service`, jeton relayé, un seul circuit breaker) et enregistre le `donorId` renvoyé.
- Le rendez-vous enregistre aussi le `sub` du jeton (`donorSubject`, non exposé) : `GET /appointments/me`, le contrôle de propriété (`GET /appointments/{id}`, annulation) et la règle « un seul rendez-vous actif » se font par `sub`, sans appel à MS1.

| Réponse de MS1 | Résultat de `POST /appointments` |
|---|---|
| 200, `eligible=true` | **201**, statut `CONFIRMED`, `donorId` réel |
| 200, `eligible=false` | **409** `DONOR_NOT_ELIGIBLE` (détail = `reason` de MS1), aucun rendez-vous créé |
| 404 | **404** `DONOR_NOT_FOUND` (le compte n'a pas de profil donneur) |
| 409 | **409** `DONOR_IDENTITY_MISMATCH` relayé |
| 401 / 403 | **401** / **403** relayés (jamais 503) |
| injoignable, délai dépassé, erreur 5xx, circuit ouvert | **201**, statut `PENDING_VERIFICATION`, `donorId` = `null`, `statusReason` explicite |

Un rendez-vous `PENDING_VERIFICATION` sans `donorId` ne peut pas passer à `CONFIRMED` par l'agent : 409 `DONOR_ID_UNRESOLVED` (le donneur annule et reprend rendez-vous quand MS1 répond). `POST /donations` exige un rendez-vous `CONFIRMED` (409 `APPOINTMENT_NOT_CONFIRMED`).

**Décisions validées (13/12/2026, Amin)** :
- Donneur inéligible : **409 `DONOR_NOT_ELIGIBLE`**, aucun rendez-vous créé. Il n'y a **pas** de statut `REFUSED` dans `AppointmentStatus`.
- **Limite v1** : un rendez-vous `PENDING_VERIFICATION` sans `donorId` n'est pas re-vérifié automatiquement ; le donneur annule et reprend rendez-vous quand MS1 répond. Évolution envisagée (hors v1) : re-vérification auprès de MS1 au prochain appel authentifié du donneur.

Un autre donneur reçoit **403** sur `GET /appointments/{id}` d'un rendez-vous qui n'est pas le sien, et ne le voit pas dans `GET /appointments/me`.

---

## 3. DTOs & Exemples JSON

### `POST /api/v1/campaigns`
**Requête (`CreateCampaignRequest`) :**
```json
{
  "title": "Campagne Universitaire Printemps",
  "description": "Collecte mobile sur le campus",
  "startDate": "2026-12-10",
  "endDate": "2026-12-20"
}

---

## Historique des versions

| Date | Changement |
|---|---|
| 13/12/2026 | Lot B2 (étape 0) : décisions B1 validées (pas de `REFUSED`, limite v1 de `PENDING_VERIFICATION`) |
| 13/12/2026 | Lot B1 : `donorId` obtenu via MS1 `/donors/me/eligibility` (plus de hash du `sub`), suppression de `serviceAvailable`, tableau des résultats, propriété par `sub`, `DONOR_ID_UNRESOLVED` |
