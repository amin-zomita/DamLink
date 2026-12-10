# Contrat de service — MS2 · collection-service (Collectes)

- **Responsable** : Nidhal
- **Nom Eureka** : `COLLECTION-SERVICE` (`spring.application.name=collection-service`)
- **Port** : `8082`
- **Base de données** : H2 fichier (`jdbc:h2:file:./data/collection-service`)
- **Préfixes Gateway** : `/api/v1/campaigns/**`, `/api/v1/sites/**`, `/api/v1/appointments/**`, `/api/v1/donations/**`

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
| `POST` | `/appointments` | `DONOR` | `201`, `400`, `401`, `403`, `404`, `409` | Prendre un rendez-vous sur un créneau |
| `GET` | `/appointments/me` | `DONOR` | `200`, `401`, `403` | Consulter mes rendez-vous |
| `GET` | `/appointments/{id}` | `DONOR` (propriétaire), `COLLECTION_AGENT`, `QUALITY_AGENT` | `200`, `401`, `403`, `404` | Consulter le détail d'un rendez-vous (inclut appel interne MS6) |
| `PATCH` | `/appointments/{id}/status` | `DONOR` (annulation du sien), `COLLECTION_AGENT` | `200`, `400`, `401`, `403`, `404`, `409` | Changer l'état (`CONFIRMED`, `CANCELLED`, `NO_SHOW`) |
| `POST` | `/donations` | `COLLECTION_AGENT` | `201`, `400`, `401`, `403`, `404`, `409` | Enregistrer le prélèvement d'un rendez-vous `CONFIRMED` |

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