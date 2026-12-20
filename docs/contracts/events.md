# Catalogue des événements DamLink

> **Statut : validé**
> Version : 1.0 — 2026-12-18
> Responsable du catalogue : chef d'équipe. Le producteur est maître du payload de ses événements ; toute évolution suit la règle du §5.
> Références : guide §12, conception §5.

---

## 1. Enveloppe commune

Tous les messages publiés sur le bus ont la même enveloppe (guide §12.2, record `EventEnvelope<T>`, annexe A7).

| Champ | Type | Obligatoire | Description |
|---|---|---|---|
| `eventId` | UUID (texte) | oui | Identifiant unique de l'événement ; sert à l'idempotence des consommateurs |
| `type` | texte | oui | Type de l'événement, identique à la clé de routage (`donation.collected`) |
| `version` | entier | oui | Version du payload ; `1` pour tous les événements actuels |
| `occurredAt` | instant ISO-8601 UTC | oui | Moment du fait métier, selon le producteur (tableau ci-dessous) |
| `source` | texte | oui | Nom Spring du producteur (`collection-service`) |
| `payload` | objet JSON | oui | Données propres à l'événement, définies au §4 |

Valeur réelle de `occurredAt` :

| Producteur | Valeur |
|---|---|
| MS1 `donor-service` | instant du changement, précision milliseconde (même valeur que `occurredAt` du payload) |
| MS2 `collection-service` | `collectedAt` du don |
| MS3 `lab-service` | instant de création de l'enveloppe, juste après la décision |
| MS4 `stock-service` | `detectedAt` |
| MS5 `transfusion-service` | instant de création de l'enveloppe, juste après l'enregistrement |

```json
{
  "eventId": "8f0c3c1e-3e0b-4a5e-9f43-2a7d3f0f9a11",
  "type": "donation.collected",
  "version": 1,
  "occurredAt": "2026-12-08T09:10:00Z",
  "source": "collection-service",
  "payload": { "donationId": 42, "bagCode": "DL-2026-000042", "donorId": 7, "bloodGroup": "O_NEG", "collectedAt": "2026-12-08T09:10:00Z" }
}
```

Le payload transporte **toutes** les données dont les consommateurs ont besoin : un consommateur n'appelle jamais un autre service (règle d'or 5).

## 2. Règles

- **Exchange** : un seul exchange **topic** durable, `damlink.events`, déclaré par tous les services (producteurs et consommateurs).
- **Clé de routage** = `type` de l'événement (`bag.qualified`).
- **Files** : une file durable par couple (service consommateur, événement), nommée `<service>.<événement>` et déclarée par le consommateur (`stock-service.bag.qualified`).
- **Erreurs** : exchange `damlink.events.dlx` (direct) et file `<file>.dlq` par file (`stock-service.bag.qualified.dlq`) ; **3 tentatives** au total, avec une attente de 1 s puis de 2 s, puis DLQ. Ces réglages viennent du Config Server (`spring.rabbitmq.listener.simple.*`) : il doit être démarré avant les services.
- **Publication après commit** : `@TransactionalEventListener(phase = AFTER_COMMIT)` ; on ne publie jamais un fait non enregistré. **Limite** : si RabbitMQ est arrêté, l'échec est journalisé (ERROR), la donnée reste enregistrée et l'événement est perdu (pas de pattern Outbox, guide §12.4).
- **Idempotence** : chaque consommateur enregistre l'`eventId` dans `processed_events` dans la même transaction que son traitement, et ignore un `eventId` déjà vu. Un message sans `eventId` finit en DLQ.
- **Format** : JSON (`Jackson2JsonMessageConverter`), dates ISO-8601, groupes sanguins selon l'enum `BloodGroup` du guide §6.2. Les champs inconnus sont ignorés.

## 3. Vue d'ensemble : 8 événements, 9 clés de routage, 10 files

`donor.registered` et `donor.updated` comptent pour un seul événement (même effet, même consommateur), mais ont chacun leur clé et leur file. `donation.collected` a deux consommateurs, donc deux files.

| # | Événement (clé de routage) | Producteur | Consommateurs | Files | Statut |
|---|---|---|---|---|---|
| 1 | `donor.registered`, `donor.updated` | MS1 `donor-service` | MS7 | `geo-service.donor.registered`, `geo-service.donor.updated` | validé |
| 2 | `donor.eligibility.changed` | MS1 `donor-service` | MS7 | `geo-service.donor.eligibility.changed` | validé |
| 3 | `donation.collected` | MS2 `collection-service` | MS3, MS1 | `lab-service.donation.collected`, `donor-service.donation.collected` | validé |
| 4 | `bag.qualified` | MS3 `lab-service` | MS4 | `stock-service.bag.qualified` | validé |
| 5 | `bag.rejected` | MS3 `lab-service` | MS1 | `donor-service.bag.rejected` | validé |
| 6 | `stock.level.critical` | MS4 `stock-service` | MS7 | `geo-service.stock.level.critical` | validé |
| 7 | `transfusion.recorded` | MS5 `transfusion-service` | MS4 | `stock-service.transfusion.recorded` | validé |
| 8 | `transfusion.reaction.reported` | MS5 `transfusion-service` | MS3 | `lab-service.transfusion.reaction.reported` | validé |

Liste exhaustive des 10 files (chacune avec sa `.dlq`) :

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
```

### 3.1 Décisions

| Date | Décision | Détail |
|---|---|---|
| 14/12/2026 | MS1 ne consomme pas `transfusion.reaction.reported` : MS3 est le seul consommateur, d'où 10 files | §4.8 |
| 14/12/2026 | `analysisId` et `donorId` (`bag.qualified`), `siteId` et `campaignId` (`donation.collected`) retirés **sans changement de version** : ils n'ont jamais été contractuels | §4.3, §4.4, §5 |
| 17/12/2026 | `reasonCategory` ajouté à `bag.rejected` : champ additif, la version reste `1` | §4.5, §5 |
| 17/12/2026 | La désactivation d'un donneur publie `donor.eligibility.changed` avec `eligible` = `false` | §4.2 |

---

## 4. Événements

### 4.1 `donor.registered` et `donor.updated`

- **Statut** : **validé**.
- **Producteur** : MS1 `donor-service`
- **Déclencheurs** :
  - `donor.registered` : inscription d'un donneur (`POST /donors`). Il porte déjà l'éligibilité : il n'est pas suivi d'un `donor.eligibility.changed` ;
  - `donor.updated` : changement de `bloodGroup`, `latitude`, `longitude` ou `keycloakUsername`. Un changement de ville, de nom, d'e-mail ou de CIN seul ne publie rien.
- **Consommateurs et effet** :
  - MS7 `geo-service` — files `geo-service.donor.registered`, `geo-service.donor.updated` (et leurs `.dlq`) : création ou mise à jour de la copie de localisation du donneur (`DonorLocation`).
- **Payload** : état courant et **complet** du donneur, `bloodGroup` compris ; même payload pour `donor.registered`, `donor.updated` et `donor.eligibility.changed` (contrat [geo-service.md](geo-service.md) §7.2).

| Champ | Type | Obligatoire | Remarque |
|---|---|---|---|
| `donorId` | long | oui | identifiant MS1 |
| `keycloakUsername` | string | non | `preferred_username` du compte du donneur ([demo-data.md](demo-data.md) §4) ; null sans compte |
| `bloodGroup` | string (`BloodGroup`) | oui | |
| `latitude` | double (WGS 84) | non | l'une des deux coordonnées absente → le donneur n'a pas de position et n'apparaît dans aucune recherche |
| `longitude` | double (WGS 84) | non | comme `latitude` |
| `eligible` | booléen | oui | |
| `nextEligibleDate` | LocalDate | non | voir ci-dessous |
| `occurredAt` | Instant UTC | oui | moment du changement dans MS1, identique à celui de l'enveloppe ; ce n'est jamais le `collectedAt` d'un don |

- **`nextEligibleDate`** : premier jour où le donneur peut redonner = le plus tardif entre la date issue du délai entre dons et la fin de l'ajournement en cours + 1 jour. `null` si aucune contrainte n'est connue, en cas d'ajournement permanent ou pour un donneur désactivé (`INACTIVE`) ; dans ces deux derniers cas `eligible` = `false`.
- **Désordre** : MS7 ignore un événement dont l'`occurredAt` est antérieur au dernier appliqué (INFO, acquitté).
- **DLQ** : `donorId`, `bloodGroup`, `eligible` ou `occurredAt` absent.
- **Preuve** : vérifié de bout en bout de MS1 à MS7 ([B4-evenements-donneur.txt](../verification/integration/B4-evenements-donneur.txt)).
- **Limite v1** : les données de démonstration de MS1 ne publient rien.

```json
{
  "eventId": "1b6a2f0d-58c4-4f0e-8d27-6c1e0a9b7f31",
  "type": "donor.registered",
  "version": 1,
  "occurredAt": "2026-12-09T09:00:00.125Z",
  "source": "donor-service",
  "payload": { "donorId": 1, "keycloakUsername": "donor1", "bloodGroup": "O_NEG", "latitude": 36.8335, "longitude": 10.1815, "eligible": true, "nextEligibleDate": null, "occurredAt": "2026-12-09T09:00:00.125Z" }
}
```

### 4.2 `donor.eligibility.changed`

- **Statut** : **validé**.
- **Producteur** : MS1 `donor-service`
- **Déclencheur** : changement de `eligible` ou de `nextEligibleDate`, quelle qu'en soit la cause : don enregistré, ajournement saisi, poche rejetée, donneur désactivé, fin de délai ou d'ajournement.
  - La désactivation (`DELETE /donors/{id}`) publie toujours, même si le donneur était déjà non éligible : `eligible` = `false`, `nextEligibleDate` = `null`.
  - Les fins de délai et d'ajournement sont détectées par un contrôle périodique de MS1 (1 minute après le démarrage, puis toutes les heures).
- **Consommateurs et effet** :
  - MS7 `geo-service` — file `geo-service.donor.eligibility.changed` (et sa `.dlq`) : le donneur entre dans les recherches d'urgence ou en sort.
- **Payload** : même payload et mêmes règles que §4.1.

| Champ | Type | Obligatoire | Remarque |
|---|---|---|---|
| `donorId` | long | oui | identifiant MS1 |
| `keycloakUsername` | string | non | null sans compte |
| `bloodGroup` | string (`BloodGroup`) | oui | toujours émis par MS1 ; MS7 tolère son absence |
| `latitude` | double (WGS 84) | non | |
| `longitude` | double (WGS 84) | non | |
| `eligible` | booléen | oui | |
| `nextEligibleDate` | LocalDate | non | règle du §4.1 ; null pour un ajournement permanent ou un donneur `INACTIVE` |
| `occurredAt` | Instant UTC | oui | identique à celui de l'enveloppe |

- **`bloodGroup` absent** : MS7 garde la valeur connue ; pour un donneur encore inconnu de MS7, l'événement est acquitté sans effet (WARN).
- **DLQ** : `donorId`, `eligible` ou `occurredAt` absent.
- **Preuve** : vérifié de bout en bout ([B4-evenements-donneur.txt](../verification/integration/B4-evenements-donneur.txt)).

```json
{
  "eventId": "c2f7d1a4-0b3e-4c69-9a58-7e4d2b61f0c5",
  "type": "donor.eligibility.changed",
  "version": 1,
  "occurredAt": "2026-12-09T11:30:00.480Z",
  "source": "donor-service",
  "payload": { "donorId": 1, "keycloakUsername": "donor1", "bloodGroup": "O_NEG", "latitude": 36.8335, "longitude": 10.1815, "eligible": false, "nextEligibleDate": "2027-02-03", "occurredAt": "2026-12-09T11:30:00.480Z" }
}
```

### 4.3 `donation.collected`

- **Statut** : **validé**.
- **Producteur** : MS2 `collection-service`
- **Déclencheur** : enregistrement d'un prélèvement (`POST /donations`) sur un rendez-vous confirmé.
- **Consommateurs et effet** :
  - MS3 `lab-service` — file `lab-service.donation.collected` (et sa `.dlq`) : création de l'analyse de la poche ;
  - MS1 `donor-service` — file `donor-service.donation.collected` (et sa `.dlq`) : `lastDonationDate` = date de `collectedAt` (`Africa/Tunis`) et date issue du délai entre dons = cette date + `damlink.donor.min-days-between-donations`, puis `donor.eligibility.changed` (§4.2). Un don plus ancien arrivé en retard ne fait jamais reculer ces dates.
- **Payload** : MS2 émet exactement les cinq champs ci-dessous ; `siteId` et `campaignId` ne sont pas émis.

| Champ | Type | Obligatoire | Remarque |
|---|---|---|---|
| `donationId` | long | oui | don MS2 |
| `bagCode` | string `DL-AAAA-NNNNNN` | oui | généré par MS2 ([collection-service.md](collection-service.md) §2.2) |
| `donorId` | long | oui | donneur MS1 |
| `bloodGroup` | string (`BloodGroup`) | oui | |
| `collectedAt` | Instant UTC | oui | moment du prélèvement, égal à `occurredAt` de l'enveloppe |

- **Contrôle côté MS3** : les cinq champs sont exigés, sinon DLQ. Un `bagCode` déjà connu est ignoré (WARN, acquitté).
- **Contrôle côté MS1** : `donorId`, `bagCode` et `collectedAt` sont exigés, sinon DLQ. Donneur inconnu : WARN et acquittement. Le `bloodGroup` de l'événement n'est pas recopié sur le profil (WARN s'il est différent).

```json
{
  "eventId": "8f0c3c1e-3e0b-4a5e-9f43-2a7d3f0f9a11",
  "type": "donation.collected",
  "version": 1,
  "occurredAt": "2026-12-08T09:10:00Z",
  "source": "collection-service",
  "payload": { "donationId": 42, "bagCode": "DL-2026-000042", "donorId": 7, "bloodGroup": "O_NEG", "collectedAt": "2026-12-08T09:10:00Z" }
}
```

### 4.4 `bag.qualified`

- **Statut** : **validé**.
- **Producteur** : MS3 `lab-service`
- **Déclencheur** : décision `QUALIFIED` sur l'analyse d'une poche (`PATCH /analyses/{id}/decision`).
- **Consommateurs et effet** :
  - MS4 `stock-service` — file `stock-service.bag.qualified` (et sa `.dlq`) : l'unité entre en stock (`AVAILABLE`) avec sa date de péremption, puis le niveau du groupe est réévalué.
- **Payload** : MS3 émet tous les champs ci-dessous, **sauf `storageCenterId`**, jamais émis (absent du JSON) : MS4 applique son centre par défaut.

| Champ | Type | Obligatoire | Remarque |
|---|---|---|---|
| `bagCode` | string `DL-AAAA-NNNNNN` | oui | devient le code de l'unité |
| `donationId` | long | oui | don MS2 |
| `bloodGroup` | string (`BloodGroup`) | oui | groupe confirmé par le laboratoire |
| `productType` | string (`RED_CELLS`, `PLASMA`, `PLATELETS`) | non | toujours `RED_CELLS` en v1 ; absent → `RED_CELLS` |
| `collectedAt` | Instant UTC | oui | |
| `qualifiedAt` | Instant UTC | oui | moment de la décision |
| `expiryDate` | LocalDate | non | absente → date de collecte + durée de conservation du type (`damlink.stock.shelf-life-days.*`) |
| `storageCenterId` | long | non | jamais émis en v1 ; absent → `damlink.stock.default-center-id` |

- **Péremption** : `expiryDate` = date de prélèvement (`Africa/Tunis`) + `damlink.lab.red-cells-shelf-life-days` (42 par défaut), qui doit rester égal à `damlink.stock.shelf-life-days.RED_CELLS` (MS4).
- **Poche déjà connue de MS4** : WARN et acquittement, sans effet.
- **DLQ** : champ obligatoire absent, centre inconnu ou inactif.

```json
{
  "eventId": "28cb95b9-bd20-41b3-938c-c9bdabaa1f4d",
  "type": "bag.qualified",
  "version": 1,
  "occurredAt": "2026-12-09T11:00:00.006Z",
  "source": "lab-service",
  "payload": { "bagCode": "DL-2026-000042", "donationId": 42, "bloodGroup": "O_NEG", "productType": "RED_CELLS", "collectedAt": "2026-12-08T09:10:00Z", "qualifiedAt": "2026-12-09T11:00:00Z", "expiryDate": "2027-01-19" }
}
```

### 4.5 `bag.rejected`

- **Statut** : **validé**.
- **Producteur** : MS3 `lab-service`
- **Déclencheur** : décision `REJECTED` sur l'analyse d'une poche, uniquement par `PATCH /analyses/{id}/decision`.
- **Consommateurs et effet** :
  - MS1 `donor-service` — file `donor-service.bag.rejected` (et sa `.dlq`), selon `reasonCategory` :
    - `MEDICAL` → ajournement de précaution **non permanent** de `damlink.donor.rejection-deferral-days` jours (180 par défaut) à partir de la date de `rejectedAt` (`Africa/Tunis`), puis `donor.eligibility.changed` (§4.2) ;
    - `TECHNICAL` → aucun ajournement ;
    - absente ou inconnue → traitée comme `MEDICAL`, avec un WARN.
- **Payload** :

| Champ | Type | Obligatoire | Remarque |
|---|---|---|---|
| `analysisId` | long | oui | analyse MS3 ; non contrôlé par MS1 |
| `bagCode` | string `DL-AAAA-NNNNNN` | oui | |
| `donationId` | long | oui | don MS2 ; non contrôlé par MS1 |
| `donorId` | long | oui | donneur MS1 |
| `reason` | string | oui | motif en texte libre, 500 caractères au plus |
| `reasonCategory` | string | non | `MEDICAL` (motif lié au donneur) ou `TECHNICAL` (poche abîmée, problème technique) ; toujours émis par MS3 |
| `rejectedAt` | Instant UTC | oui | moment de la décision |

- **`reasonCategory`** : champ additif, la version reste `1` (§5). MS3 applique `MEDICAL` si la décision n'en donne pas, et refuse en amont `TECHNICAL` quand un test est positif (409 `MEDICAL_REASON_REQUIRED`, rien n'est publié).
- **Donneur inconnu de MS1** : WARN et acquittement.
- **DLQ** : `donorId`, `bagCode`, `reason` ou `rejectedAt` absent.

```json
{
  "eventId": "6eb68b31-e642-4aa5-beba-589632c343d8",
  "type": "bag.rejected",
  "version": 1,
  "occurredAt": "2026-12-14T11:00:00.005Z",
  "source": "lab-service",
  "payload": { "analysisId": 12, "bagCode": "DL-2026-001000", "donationId": 5, "donorId": 1, "reason": "Test VHB positif", "reasonCategory": "MEDICAL", "rejectedAt": "2026-12-14T11:00:00Z" }
}
```

### 4.6 `stock.level.critical`

- **Statut** : **validé**.
- **Producteur** : MS4 `stock-service`
- **Déclencheur** : le stock disponible d'un groupe sanguin dans un centre passe sous le seuil critique (paramètre `damlink.stock.critical-threshold.*`).
- **Consommateurs et effet** :
  - MS7 `geo-service` — file `geo-service.stock.level.critical` (et sa `.dlq`) : recherche des donneurs compatibles et éligibles proches du centre et création d'une alerte (une seule ouverte par centre et par groupe ; sinon événement acquitté sans effet).
- **Règle de publication** : niveau = unités `AVAILABLE` non périmées du centre et du groupe, tous types de produit confondus ; publié au **franchissement vers le bas** (une seule fois jusqu'au réarmement, quand le niveau repasse ≥ seuil) ; aucune publication au démarrage. Détail : [stock-service.md](stock-service.md) §6.
- **Payload** :

| Champ | Type | Obligatoire | Remarque |
|---|---|---|---|
| `centerId` | long | oui | centre de stockage |
| `centerName` | string | oui | nom du centre |
| `latitude` | double | oui | latitude du centre (WGS 84) |
| `longitude` | double | oui | longitude du centre (WGS 84) |
| `bloodGroup` | string (`BloodGroup`) | oui | groupe concerné |
| `availableUnits` | int | oui | niveau constaté |
| `threshold` | int | oui | seuil critique configuré |
| `detectedAt` | Instant UTC | oui | moment de la détection, égal à `occurredAt` de l'enveloppe |

- **DLQ** : un des huit champs absent.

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

- **Statut** : **validé**.
- **Producteur** : MS5 `transfusion-service`
- **Déclencheur** : enregistrement d'une transfusion (`POST /transfusions`) après contrôle de l'unité auprès de MS4.
- **Consommateurs et effet** :
  - MS4 `stock-service` — file `stock-service.transfusion.recorded` (et sa `.dlq`) : l'unité passe de `DELIVERED` à `TRANSFUSED`.
- **Payload** :

| Champ | Type | Obligatoire | Remarque |
|---|---|---|---|
| `transfusionId` | long | oui | repris dans le motif du mouvement MS4 |
| `unitCode` | string `DL-AAAA-NNNNNN` | oui | |
| `hospitalId` | long | oui | doit être l'hôpital auquel l'unité a été délivrée |
| `transfusedAt` | Instant UTC | oui | toujours émis ; son absence n'est pas contrôlée par MS4 |

- **Unité déjà `TRANSFUSED`** : sans effet, acquitté.
- **DLQ** : `transfusionId`, `unitCode` ou `hospitalId` absent ; unité inconnue ; autre statut que `DELIVERED` ; unité délivrée à un autre hôpital.

```json
{
  "eventId": "d65bd83f-b693-4594-bbf5-661a7bb2d2ea",
  "type": "transfusion.recorded",
  "version": 1,
  "occurredAt": "2026-12-09T16:40:00.012Z",
  "source": "transfusion-service",
  "payload": { "transfusionId": 15, "unitCode": "DL-2026-900003", "hospitalId": 1, "transfusedAt": "2026-12-09T16:40:00Z" }
}
```

### 4.8 `transfusion.reaction.reported`

- **Statut** : **validé**.
- **Producteur** : MS5 `transfusion-service`
- **Déclencheur** : déclaration d'une réaction indésirable (`POST /transfusions/{id}/reactions`).
- **Consommateurs et effet** :
  - MS3 `lab-service`, **seul consommateur** — file `lab-service.transfusion.reaction.reported` (et sa `.dlq`) : l'analyse de la poche est marquée à réexaminer. MS3 la retrouve par `unitCode` et reprend `severity` dans le motif.
- **MS1 n'est pas consommateur** (décision du 14/12/2026) : un consommateur n'appelle aucun service et MS5 ne connaît pas le donneur ; l'événement ne permet donc pas à MS1 de retrouver la personne concernée.
- **Limite v1** : l'ajournement du donneur après une réaction est saisi à la main par un agent (`POST /donors/{id}/deferrals`).
- **Payload** : MS5 émet exactement ces six champs ; `reportedAt` n'est jamais émis.

| Champ | Type | Obligatoire | Remarque |
|---|---|---|---|
| `reactionId` | long | oui | |
| `transfusionId` | long | oui | |
| `unitCode` | string `DL-AAAA-NNNNNN` | oui | |
| `hospitalId` | long | oui | |
| `severity` | string | oui | `MILD`, `MODERATE`, `SEVERE`, `LIFE_THREATENING` |
| `reactionType` | string | oui | `FEBRILE`, `ALLERGIC`, `HEMOLYTIC`, `TACO`, `TRALI`, `OTHER` |

- **Poche inconnue de MS3 ou `unitCode` absent** : WARN et acquittement, sans effet. MS3 ne contrôle pas la présence des autres champs.
- **DLQ** : enveloppe sans `eventId` ou sans `payload`.

```json
{
  "eventId": "a94c7e15-2d60-4b8f-b1c3-50f8e6d7a924",
  "type": "transfusion.reaction.reported",
  "version": 1,
  "occurredAt": "2026-12-09T18:05:00.020Z",
  "source": "transfusion-service",
  "payload": { "reactionId": 7, "transfusionId": 15, "unitCode": "DL-2026-900003", "hospitalId": 1, "severity": "MODERATE", "reactionType": "FEBRILE" }
}
```

---

## 5. Règle d'évolution

- On peut **ajouter** des champs au payload sans changer de version : les consommateurs ignorent les champs inconnus. Exemple : `reasonCategory` dans `bag.rejected`.
- **Retirer ou renommer** un champ, ou en changer le type, impose `version: 2`, avec une période de transition pendant laquelle les consommateurs acceptent les deux versions ; le producteur n'arrête la version 1 qu'une fois tous les consommateurs migrés.
- **Exception** : un champ émis par le code mais qui n'a **jamais été contractuel** (absent de ce catalogue, ignoré des consommateurs) peut être retiré sans changement de version. Cas appliqués : `analysisId` et `donorId` de `bag.qualified`, `siteId` et `campaignId` de `donation.collected`.
- Toute modification est annoncée aux consommateurs et tracée dans l'historique ci-dessous.

## 6. Historique des versions

| Date | Version | Auteur | Changement |
|---|---|---|---|
| 2026-12-09 | 0.1 | Amin | création du catalogue (I-0), payloads à définir par les producteurs |
| 2026-12-09 | 0.2 | Amin | 09/12 : order.delivered et complaint.unit.reported supprimés (MS6 retiré du périmètre), 8 événements ; consommateur MS6 de `donation.collected` retiré (11 files) ; payload de `stock.level.critical` (S-0 MS4) ; propositions MS4 pour `bag.qualified` et `transfusion.recorded` |
| 2026-12-14 | 0.3 | Amin | 14/12, lot B5 : `donation.collected` (§1, §4.3) sans `siteId` ni `campaignId`, champs obligatoires côté MS3 ; `bag.qualified` (§4.4) : `productType` et `expiryDate` émis, `analysisId` et `donorId` retirés, `storageCenterId` non émis ; payloads en version 1 |
| 2026-12-14 | 0.4 | Amin | 14/12, lot B4 : payloads `donor.*` de MS7 adoptés, déclencheurs, `occurredAt` et `nextEligibleDate` définis (§4.1, §4.2) ; effets et contrôles de MS1 (§4.3, §4.5) ; payloads typés de `bag.rejected` et `transfusion.reaction.reported` (§4.5, §4.8) ; MS1 retiré des consommateurs de la réaction (10 files) ; retrait de `analysisId` et `donorId` de `bag.qualified` confirmé sans version 2, ces champs n'ayant jamais été contractuels |
| 2026-12-18 | 0.5 | Amin | lot B7a : `reasonCategory` ajouté à `bag.rejected` (additif, version 1) ; paramètre `damlink.donor.rejection-deferral-days` ; désactivation d'un donneur publiée par `donor.eligibility.changed` |
| 2026-12-18 | 1.0 | Amin | lot B7b : catalogue et 8 événements validés ; tableau des champs, exemple avec enveloppe et cas de DLQ pour chaque événement ; `occurredAt` réel par producteur ; attentes entre tentatives corrigées (1 s puis 2 s) ; décisions regroupées (§3.1), exception des champs jamais contractuels (§5). Aucun changement de payload |
