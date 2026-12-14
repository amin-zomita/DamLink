# Catalogue des événements DamLink

> **Statut : brouillon**
> Responsable du catalogue : chef d'équipe (relecture). Chaque producteur définit le payload de ses événements pendant sa phase 0, **avant** que les consommateurs commencent.
> Références : guide §12, conception §5.

---

## 1. Enveloppe commune

Tous les messages publiés sur le bus ont la même enveloppe (guide §12.2, record `EventEnvelope<T>`, annexe A7).

| Champ | Type | Obligatoire | Description |
|---|---|---|---|
| `eventId` | UUID (texte) | oui | Identifiant unique de l'événement ; sert à l'idempotence des consommateurs |
| `type` | texte | oui | Type de l'événement, identique à la clé de routage (`donation.collected`) |
| `version` | entier | oui | Version du payload, `1` au départ |
| `occurredAt` | instant ISO-8601 UTC | oui | Moment du fait métier (`2026-12-08T09:15:00Z`) |
| `source` | texte | oui | Nom Spring du producteur (`collection-service`) |
| `payload` | objet JSON | oui | Données propres à l'événement, définies plus bas par le producteur |

```json
{
  "eventId": "8f0c3c1e-3e0b-4a5e-9f43-2a7d3f0f9a11",
  "type": "donation.collected",
  "version": 1,
  "occurredAt": "2026-12-08T09:15:00Z",
  "source": "collection-service",
  "payload": { "donationId": 42, "bagCode": "DL-2026-000042", "donorId": 7, "bloodGroup": "O_NEG", "collectedAt": "2026-12-08T09:10:00Z" }
}
```

Le payload transporte **toutes** les données dont les consommateurs ont besoin : un consommateur n'appelle jamais un autre service (règle d'or 5).

## 2. Règles

- **Exchange** : un seul exchange **topic** durable, `damlink.events`, déclaré par tous les services (producteurs et consommateurs).
- **Clé de routage** = `type` de l'événement (`bag.qualified`).
- **Files** : une file durable par couple (service consommateur, événement), nommée `<service>.<événement>` et déclarée par le consommateur (`stock-service.bag.qualified`).
- **Erreurs** : exchange `damlink.events.dlx` (direct) et file `<file>.dlq` par file (`stock-service.bag.qualified.dlq`) ; 3 tentatives (1 s, 2 s, 4 s), puis DLQ.
- **Publication après commit** : `@TransactionalEventListener(phase = AFTER_COMMIT)` ; on ne publie jamais un fait non enregistré.
- **Idempotence** : chaque consommateur enregistre l'`eventId` dans `processed_events` dans la même transaction que son traitement, et ignore un `eventId` déjà vu.
- **Format** : JSON (`Jackson2JsonMessageConverter`), dates ISO-8601, groupes sanguins selon l'enum `BloodGroup` du guide §6.2.

## 3. Vue d'ensemble : 8 événements, 11 files

`donor.registered` et `donor.updated` comptent pour un seul événement dans la conception (même effet, même consommateur), mais ont chacun leur clé et leur file.

| # | Événement (clé de routage) | Producteur | Consommateurs | Files |
|---|---|---|---|---|
| 1 | `donor.registered`, `donor.updated` | MS1 `donor-service` | MS7 | `geo-service.donor.registered`, `geo-service.donor.updated` |
| 2 | `donor.eligibility.changed` | MS1 `donor-service` | MS7 | `geo-service.donor.eligibility.changed` |
| 3 | `donation.collected` | MS2 `collection-service` | MS3, MS1 | `lab-service.donation.collected`, `donor-service.donation.collected` |
| 4 | `bag.qualified` | MS3 `lab-service` | MS4 | `stock-service.bag.qualified` |
| 5 | `bag.rejected` | MS3 `lab-service` | MS1 | `donor-service.bag.rejected` |
| 6 | `stock.level.critical` | MS4 `stock-service` | MS7 | `geo-service.stock.level.critical` |
| 7 | `transfusion.recorded` | MS5 `transfusion-service` | MS4 | `stock-service.transfusion.recorded` |
| 8 | `transfusion.reaction.reported` | MS5 `transfusion-service` | MS3, MS1 | `lab-service.transfusion.reaction.reported`, `donor-service.transfusion.reaction.reported` |

Liste exhaustive des 11 files (chacune avec sa `.dlq`) :

```text
geo-service.donor.registered
geo-service.donor.updated
geo-service.donor.eligibility.changed
lab-service.donation.collected
donor-service.donation.collected
stock-service.bag.qualified
donor-service.bag.rejected
geo-service.stock.level.critical
stock-service.transfusion.recorded
lab-service.transfusion.reaction.reported
donor-service.transfusion.reaction.reported
```

MS6 `quality-service` est retiré du périmètre (décision du 09/12) : il ne produit ni ne consomme plus aucun événement.

---

## 4. Événements

### 4.1 `donor.registered` et `donor.updated`

- **Statut** : brouillon
- **Producteur** : MS1 `donor-service`
- **Déclencheur** : inscription d'un donneur (`donor.registered`) ; modification de son profil, notamment groupe sanguin, ville ou position (`donor.updated`).
- **Consommateurs et effet** :
  - MS7 `geo-service` — files `geo-service.donor.registered`, `geo-service.donor.updated` (et leurs `.dlq`) : création ou mise à jour de la copie de localisation du donneur (`DonorLocation`).
- **Payload** : **proposition du consommateur MS7, à confirmer par MS1** (contrat [geo-service.md](geo-service.md) §7.2). État courant du donneur ; même payload pour `donor.registered`, `donor.updated` et `donor.eligibility.changed`.
- **État côté MS7** (G-1, G-2) : consommateurs implémentés exactement sur ce payload, idempotents, vérifiés par publication manuelle ; la proposition reste **à confirmer par MS1** (aucun changement depuis la v1 du contrat MS7).

| Champ | Type | Obligatoire | Remarque |
|---|---|---|---|
| `donorId` | entier | oui | identifiant MS1 |
| `keycloakUsername` | texte | non | `preferred_username` du compte du donneur (demo-data §4) ; null sans compte |
| `bloodGroup` | `BloodGroup` | oui | |
| `latitude`, `longitude` | décimal (WGS84) | non | l'une des deux absente → le donneur n'a pas de position et n'apparaît dans aucune recherche |
| `eligible` | booléen | oui | |
| `nextEligibleDate` | date ISO | non | |
| `occurredAt` | instant UTC | oui | moment du fait ; MS7 ignore un événement plus ancien que le dernier appliqué |

```json
{ "donorId": 1, "keycloakUsername": "donor1", "bloodGroup": "O_NEG",
  "latitude": 36.8335, "longitude": 10.1815, "eligible": true,
  "nextEligibleDate": null, "occurredAt": "2026-12-09T09:00:00Z" }
```

### 4.2 `donor.eligibility.changed`

- **Statut** : brouillon
- **Producteur** : MS1 `donor-service`
- **Déclencheur** : changement d'éligibilité du donneur (don enregistré, ajournement, fin de délai ou d'ajournement).
- **Consommateurs et effet** :
  - MS7 `geo-service` — file `geo-service.donor.eligibility.changed` (et sa `.dlq`) : le donneur entre dans les recherches d'urgence ou en sort.
- **Payload** : **proposition du consommateur MS7, à confirmer par MS1** : même payload que §4.1 (état courant du donneur). Seule différence : `bloodGroup` est toléré absent (MS7 garde la valeur connue ; pour un donneur encore inconnu de MS7, l'événement est acquitté sans effet).

```json
{ "donorId": 1, "keycloakUsername": "donor1", "bloodGroup": "O_NEG",
  "latitude": 36.8335, "longitude": 10.1815, "eligible": false,
  "nextEligibleDate": "2027-02-03", "occurredAt": "2026-12-09T11:30:00Z" }
```

### 4.3 `donation.collected`

- **Statut** : implémenté par MS2 et consommé par MS3 (MS1 est intégré côté API, mais son consommateur RabbitMQ reste à implémenter).
- **Producteur** : MS2 `collection-service`
- **Déclencheur** : enregistrement d'un prélèvement (`POST /donations`) sur un rendez-vous confirmé.
- **Consommateurs et effet** :
  - MS3 `lab-service` — file `lab-service.donation.collected` : création de l'analyse de la poche ;
  - MS1 `donor-service` — file `donor-service.donation.collected` : mise à jour du dernier don et calcul de la prochaine date d'éligibilité.
- **Enveloppe** : format commun de §1 (`eventId`, `type`, `version`, `occurredAt`, `source`, `payload`). Publication après commit par MS2.
- **Payload** : `donationId` (long), `bagCode` (string `DL-AAAA-NNNNNN`, généré par MS2, [collection-service.md](collection-service.md) §2.2), `donorId` (long), `bloodGroup` (enum `BloodGroup`), `collectedAt` (Instant UTC). MS2 n'émet aucun autre champ ; champs inconnus ignorés par les consommateurs.
- **Contrôle côté MS3** : les cinq champs et l'`eventId` sont obligatoires ; s'il en manque un, le message est refusé et finit en DLQ. Un `bagCode` déjà connu est ignoré (WARN).

```json
{"eventId":"8f0c3c1e-3e0b-4a5e-9f43-2a7d3f0f9a11","type":"donation.collected","version":1,"occurredAt":"2026-12-08T09:15:00Z","source":"collection-service","payload":{"donationId":42,"bagCode":"DL-2026-000042","donorId":7,"bloodGroup":"O_NEG","collectedAt":"2026-12-08T09:10:00Z"}}
```

### 4.4 `bag.qualified`

- **Statut** : produit par MS3 et consommé par MS4.
- **Producteur** : MS3 `lab-service`
- **Déclencheur** : décision « qualifiée » sur l'analyse d'une poche (`PATCH /analyses/{id}/decision`).
- **Consommateurs et effet** :
  - MS4 `stock-service` — file `stock-service.bag.qualified` : l'unité entre en stock avec sa date de péremption.
- **Payload** : MS3 émet exactement `bagCode`, `donationId`, `bloodGroup` (groupe confirmé par le laboratoire), `productType` (toujours `RED_CELLS` en v1), `collectedAt`, `qualifiedAt` et `expiryDate`. Il n'émet pas `storageCenterId` : MS4 applique son centre par défaut.
- **Péremption** : `expiryDate` = date de prélèvement (`Africa/Tunis`) + `damlink.lab.red-cells-shelf-life-days` (42 par défaut), qui doit rester égal à `damlink.stock.shelf-life-days.RED_CELLS` (MS4).
- **Champs retirés (lot B5)** : `analysisId` et `donorId` ne sont plus émis. Ils ne figuraient pas dans le tableau ci-dessous et MS4, seul consommateur, les ignorait : la version reste `1`.

| Champ | Type | Obligatoire | Si absent (côté MS4) |
|---|---|---|---|
| `bagCode` | string `DL-AAAA-NNNNNN` | oui | |
| `donationId` | long | oui | |
| `bloodGroup` | string (`BloodGroup`) | oui | |
| `productType` | string (`RED_CELLS`, `PLASMA`, `PLATELETS`) | non | `RED_CELLS` |
| `collectedAt` | Instant UTC | oui | |
| `qualifiedAt` | Instant UTC | oui | |
| `expiryDate` | LocalDate | non | date de collecte + durée de conservation du type (`damlink.stock.shelf-life-days.*`) |
| `storageCenterId` | long | non | `damlink.stock.default-center-id` |

```json
{ "bagCode": "DL-2026-000042", "donationId": 42, "bloodGroup": "O_NEG", "productType": "RED_CELLS",
  "collectedAt": "2026-12-08T09:10:00Z", "qualifiedAt": "2026-12-09T11:00:00Z", "expiryDate": "2027-01-19" }
```

### 4.5 `bag.rejected`

- **Statut** : brouillon
- **Producteur** : MS3 `lab-service`
- **Déclencheur** : décision « rejetée » sur l'analyse d'une poche, avec motif.
- **Consommateurs et effet** :
  - MS1 `donor-service` — file `donor-service.bag.rejected` : ajournement du donneur si le motif l'exige.
- **Payload** : à définir par le producteur (phase 0).

### 4.6 `stock.level.critical`

- **Statut** : brouillon
- **Producteur** : MS4 `stock-service`
- **Déclencheur** : le stock disponible d'un groupe sanguin dans un centre passe sous le seuil critique (paramètre `damlink.stock.critical-threshold.*`).
- **Consommateurs et effet** :
  - MS7 `geo-service` — file `geo-service.stock.level.critical` : recherche des donneurs compatibles et éligibles proches du centre et création d'une alerte (une seule active par centre et par groupe).
- **Règle de publication** : niveau = unités `AVAILABLE` non périmées du centre et du groupe, tous types de produit confondus ; publié au **franchissement vers le bas** (une seule fois jusqu'au réarmement, quand le niveau repasse ≥ seuil) ; aucune publication au démarrage. Détail : [stock-service.md](stock-service.md) §6.
- **Payload** (fixé le 09/12, version 1) :

| Champ | Type | Description |
|---|---|---|
| `centerId` | long | centre de stockage |
| `centerName` | string | nom du centre |
| `latitude` | double | latitude du centre (WGS 84) |
| `longitude` | double | longitude du centre (WGS 84) |
| `bloodGroup` | string (`BloodGroup`) | groupe concerné |
| `availableUnits` | int | niveau constaté |
| `threshold` | int | seuil critique configuré |
| `detectedAt` | Instant UTC | moment de la détection |

```json
{
  "eventId": "3d6f1c52-7b8e-4f0a-a2c4-91e5d7b0c3aa",
  "type": "stock.level.critical",
  "version": 1,
  "occurredAt": "2026-12-09T09:20:00Z",
  "source": "stock-service",
  "payload": { "centerId": 1, "centerName": "CNTS Tunis", "latitude": 36.8065, "longitude": 10.1815, "bloodGroup": "O_NEG", "availableUnits": 9, "threshold": 10, "detectedAt": "2026-12-09T09:20:00Z" }
}
```

### 4.7 `transfusion.recorded`

- **Statut** : implémenté par MS5 et consommé par MS4.
- **Producteur** : MS5 `transfusion-service`
- **Déclencheur** : enregistrement d'une transfusion (`POST /transfusions`) après contrôle de l'unité auprès de MS4.
- **Consommateurs et effet** :
  - MS4 `stock-service` — file `stock-service.transfusion.recorded` : l'unité passe au statut « transfusée ».
- **Enveloppe** : format commun de §1 (`eventId`, `type`, `version`, `occurredAt`, `source`, `payload`), publiée après commit par MS5.
- **Payload** : MS5 émet `transfusionId`, `unitCode`, `hospitalId` et `transfusedAt`; MS4 exige les trois premiers champs et utilise l'identifiant pour la traçabilité.

| Champ | Type | Obligatoire |
|---|---|---|
| `transfusionId` | long | oui |
| `unitCode` | string | oui |
| `hospitalId` | long | oui |
| `transfusedAt` | Instant UTC | oui |

```json
{
  "eventId": "d65bd83f-b693-4594-bbf5-661a7bb2d2ea",
  "type": "transfusion.recorded",
  "version": 1,
  "occurredAt": "2026-12-09T16:40:00Z",
  "source": "transfusion-service",
  "payload": { "transfusionId": 15, "unitCode": "DL-2026-900003", "hospitalId": 1, "transfusedAt": "2026-12-09T16:40:00Z" }
}
```

### 4.8 `transfusion.reaction.reported`

- **Statut** : produit par MS5 et consommé par MS3 (MS1 est intégré côté API, mais son consommateur RabbitMQ reste à implémenter).
- **Producteur** : MS5 `transfusion-service`
- **Déclencheur** : déclaration d'une réaction indésirable (`POST /transfusions/{id}/reactions`).
- **Consommateurs et effet** :
  - MS3 `lab-service` — file `lab-service.transfusion.reaction.reported` : réexamen de l'analyse de l'unité ;
  - MS1 `donor-service` — file `donor-service.transfusion.reaction.reported` : évaluation d'un ajournement du donneur.
- **Enveloppe** : format commun de §1, publiée après commit par MS5.
- **Payload** : `reactionId`, `transfusionId`, `unitCode`, `hospitalId`, `severity`, `reactionType`. MS3 utilise `unitCode`, `severity` et `reactionType` pour cibler l'analyse à réexaminer.

---

## 5. Règle d'évolution

- On peut **ajouter** des champs au payload sans changer de version : les consommateurs ignorent les champs inconnus.
- **Retirer ou renommer** un champ, ou en changer le type, impose `version: 2`, avec une période de transition pendant laquelle les consommateurs acceptent les deux versions ; le producteur n'arrête la version 1 qu'une fois tous les consommateurs migrés.
- Toute modification est annoncée aux consommateurs et tracée dans l'historique ci-dessous.

## 6. Historique des versions

| Date | Version | Auteur | Changement |
|---|---|---|---|
| 2026-12-09 | 0.1 | Amin | création du catalogue (I-0), payloads à définir par les producteurs |
| 2026-12-09 | 0.2 | Amin | 09/12 : order.delivered et complaint.unit.reported supprimés (MS6 retiré du périmètre), 8 événements ; consommateur MS6 de `donation.collected` retiré (11 files) ; payload de `stock.level.critical` (S-0 MS4) ; propositions MS4 pour `bag.qualified` et `transfusion.recorded` |
| 2026-12-14 | 0.3 | Amin | 14/12, lot B5 : `donation.collected` (§1, §4.3) sans `siteId` ni `campaignId`, champs obligatoires côté MS3 ; `bag.qualified` (§4.4) : `productType` et `expiryDate` émis, `analysisId` et `donorId` retirés, `storageCenterId` non émis ; payloads en version 1 |
