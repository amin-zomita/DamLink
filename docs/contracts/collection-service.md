# Contrat — collection-service (MS2 · Collectes)

> **Statut : brouillon**
> Responsable : Nidhal Gouader · Port : 8082 · Base : H2 · Nom Eureka : COLLECTION-SERVICE
> Version : 1.0 — 2026-12-09

## 1. Rôle et limites
**Fait** : Gestion des campagnes, sites fixes/mobiles, créneaux horaires, rendez-vous (vérification d'éligibilité auprès de MS1) et prélèvements (code poche `DL-AAAA-NNNNNN`, événement `donation.collected`).
**Ne fait pas** : Profil donneur (MS1), analyses biologiques (MS3), stock et délivrance (MS4).

## 2. Entités
- `Campaign` : `id`, `title`, `description`, `startDate`, `endDate`, `status` (`PLANNED`,`ACTIVE`,`COMPLETED`,`CANCELLED`), `createdAt`.
- `CollectionSite` : `id`, `name`, `address`, `city`, `type` (`FIXED`,`MOBILE`), `campaignId` (nullable), `active`.
- `Slot` : `id`, `siteId`, `startTime`, `endTime`, `capacity`, `bookedCount`, `version` (`@Version`).
- `Appointment` : `id`, `donorId` (ref MS1), `slotId`, `status` (`CONFIRMED`,`PENDING_VERIFICATION`,`CANCELLED`,`COMPLETED`,`NO_SHOW`), `createdAt`, `updatedAt`.
- `Donation` : `id`, `bagCode` (`DL-AAAA-NNNNNN`), `appointmentId`, `donorId`, `siteId`, `campaignId`, `bloodGroup`, `volumeMl` (450), `collectedBy`, `collectedAt`.

## 3. DTO (Records Java)
- `CreateCampaignRequest(title, description, startDate, endDate)` -> `CampaignResponse(id, title, description, startDate, endDate, status)`
- `SlotResponse(id, siteId, startTime, endTime, capacity, bookedCount, availablePlaces)`
- `CreateAppointmentRequest(donorId, slotId)` -> `AppointmentResponse(id, donorId, slotId, siteId, slotStartTime, status, createdAt)`
- `UpdateAppointmentStatusRequest(status)`
- `CreateDonationRequest(appointmentId, bloodGroup, volumeMl)` -> `DonationResponse(id, bagCode, appointmentId, donorId, siteId, campaignId, bloodGroup, volumeMl, collectedAt)`

## 4. Endpoints (Base : `http://localhost:8090/api/v1`)
|Méthode|URI|Rôles|Codes|Corps|
|---|---|---|---|---|
|POST|`/campaigns`|ADMIN|201,400,401,403|`CreateCampaignRequest` -> `CampaignResponse`|
|GET|`/sites/{id}/slots?date=`|Tous|200,400,401,404|`List<SlotResponse>`|
|POST|`/appointments`|DONOR|201,400,401,403,409|`CreateAppointmentRequest` -> `AppointmentResponse`|
|GET|`/appointments/{id}`|DONOR, COLLECTION_AGENT, interne|200,401,403,404|`AppointmentResponse`|
|PATCH|`/appointments/{id}/status`|DONOR, COLLECTION_AGENT|200,400,401,403,404,409|`UpdateAppointmentStatusRequest` -> `AppointmentResponse`|
|POST|`/donations`|COLLECTION_AGENT|201,400,401,403,404,409|`CreateDonationRequest` -> `DonationResponse`|

## 5. Règles métier -> codes d'erreur
- Créneau complet : 409 `SLOT_FULL`
- Un seul RDV actif par donneur : 409 `ACTIVE_APPOINTMENT_EXISTS`
- Donneur non éligible (MS1) : 409 `DONOR_NOT_ELIGIBLE`
- Prélèvement sur RDV non confirmé : 409 `APPOINTMENT_NOT_CONFIRMED`
- Transition de statut interdite : 409 `INVALID_STATUS_TRANSITION`
- Ressource d'un autre utilisateur : 403 `FORBIDDEN`

## 6. Événements produits (après commit)
`donation.collected` (après `POST /donations` -> MS3, MS1, MS6) :
```json
{"donationId":42,"bagCode":"DL-2026-000042","donorId":7,"siteId":3,"campaignId":2,"bloodGroup":"O_NEG","volumeMl":450,"collectedAt":"2026-12-08T09:10:00Z"}
### Cadre 6 / 8
```bash
cat << 'EOF' >> docs/contracts/collection-service.md

## 7. Événements consommés
Aucun.

## 8. Appels Feign
- `donor-service` (`GET /api/v1/donors/{id}/eligibility`) : repli = RDV en `PENDING_VERIFICATION` (201), revérifié avant prélèvement.

## 9. Config Server (`config-repo/collection-service.properties`)
- `damlink.collection.default-volume-ml=450`
- `damlink.collection.bag-code-prefix=DL`

## 10. Données de démo (`demo-data.md`)
Campagne 1 (*Collecte Universitaire Automne 2026*), Site 1 fixe (*CRTS Tunis*), Site 2 mobile (*Campus El Manar*).

## 11. Historique
|Date|Version|Auteur|Changement|
|---|---|---|---|
|2026-12-09|1.0|Nidhal Gouader|création contrat phase 0 (MS2)|
