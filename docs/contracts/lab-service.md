# Contrat — lab-service (MS3 · Laboratoire)

> **Statut : validé**
> Responsable : à attribuer (guide §2.1) · Port : 8083 · Base : H2 fichier `./data/lab-service` · Nom Eureka : `LAB-SERVICE`
> Version : 1.4 — 2026-12-19

On code contre ce contrat ; toute modification passe par une ligne dans l'historique (§11) et est annoncée à MS1, MS2, MS4 et MS5.

---

## 1. Rôle et limites

**Fait** : analyses et résultats biologiques associés à un `bagCode`, décision « qualifiée » ou « rejetée » de chaque poche, marquage pour réexamen après une réaction transfusionnelle.
**Ne fait pas** : il ne possède pas l'entité poche et n'en gère pas le stock (MS4) ; il ne gère ni les prélèvements (MS2) ni les ajournements (MS1).

Limites v1 :

- Pas d'Outbox : si RabbitMQ est arrêté au moment de l'envoi, l'échec est journalisé et l'événement est perdu ; la décision reste enregistrée.
- Une analyse décidée n'est plus modifiable, même marquée pour réexamen.

### Démarrage

- **Config Server (8888) : nécessaire.** L'import est `optional:`, mais `issuer-uri` (Keycloak) n'est défini que dans `config-repo/application.properties` ; sans lui, la validation des jetons n'est pas configurée et le service ne démarre pas (déduit de la configuration).
- Keycloak (8089) est nécessaire au premier appel authentifié ; Eureka (8761) et RabbitMQ (5672) à une intégration complète.
- Tests : `mvnw.cmd test`, sans aucun autre service démarré.

## 2. Entités

| Enum | Valeurs |
|---|---|
| `AnalysisStatus` | `PENDING, QUALIFIED, REJECTED` |
| `TestOutcome` | `NEGATIVE, POSITIVE` |
| `RejectionCategory` | `MEDICAL, TECHNICAL` |
| `ProductType` | `RED_CELLS, PLASMA, PLATELETS` (seul `RED_CELLS` est émis en v1) |
| `BloodGroup` | `A_POS, A_NEG, B_POS, B_NEG, AB_POS, AB_NEG, O_POS, O_NEG` (guide §6.2) |

### `Analysis` (table `analysis`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | |
| `bagCode` | `String` | unique, non nul, 40 | une seule analyse par poche |
| `donationId`, `donorId` | `Long` | non nuls | références MS2 et MS1, sans jointure |
| `declaredBloodGroup` | `BloodGroup` | non nul | groupe déclaré au prélèvement |
| `confirmedBloodGroup` | `BloodGroup` | facultatif | saisi avec les résultats |
| `status` | `AnalysisStatus` | non nul | `PENDING` à la création |
| `rejectionReason` | `String` | 500 caractères au plus | |
| `rejectionCategory` | `RejectionCategory` | facultatif | `null` si l'analyse n'est pas rejetée, ou l'a été avant le 18/12/2026 |
| `testResult` | `TestResult` | facultatif | relation interne |
| `collectedAt` | `Instant` | non nul | date du prélèvement ; peut manquer dans une base antérieure au 14/12/2026 |
| `createdAt`, `decidedAt` | `Instant` | `createdAt` non nul | |
| `reviewRequested`, `reviewReason`, `reviewRequestedAt` | `boolean`, `String`, `Instant` | | réexamen demandé (§7) ; `reviewRequestedAt` n'est pas exposé |
| `version` | `Long` | `@Version` | verrou optimiste |

### `TestResult` (table `test_result`)

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | |
| `hiv`, `hbv`, `hcv`, `syphilis` | `TestOutcome` | non nuls | |
| `hemoglobin` | `BigDecimal` | non nul, précision 4, échelle 1 | g/dL |
| `enteredAt` | `Instant` | non nul | dernière saisie |

`ProcessedEvent` (table technique) conserve les `eventId` déjà traités (§7).

## 3. DTO

### `CreateAnalysisRequest`

```java
public record CreateAnalysisRequest(@NotBlank @Pattern(regexp = "^DL-\\d{4}-\\d{6}$") String bagCode,
        @NotNull Long donationId, @NotNull Long donorId, @NotNull BloodGroup bloodGroup,
        @NotNull @PastOrPresent Instant collectedAt) {}
```

```json
{ "bagCode": "DL-2026-000042", "donationId": 42, "donorId": 7, "bloodGroup": "O_NEG", "collectedAt": "2026-12-08T09:10:00Z" }
```

### `ResultsRequest`

```java
public record ResultsRequest(@NotNull TestOutcome hiv, @NotNull TestOutcome hbv, @NotNull TestOutcome hcv,
        @NotNull TestOutcome syphilis, @NotNull @DecimalMin("3.0") @DecimalMax("25.0") BigDecimal hemoglobin,
        @NotNull BloodGroup confirmedBloodGroup) {}
```

```json
{ "hiv": "NEGATIVE", "hbv": "NEGATIVE", "hcv": "NEGATIVE", "syphilis": "NEGATIVE", "hemoglobin": 14.2, "confirmedBloodGroup": "O_NEG" }
```

### `DecisionRequest`

```java
public record DecisionRequest(@NotNull Decision decision, @Size(max = 500) String reason,
        RejectionCategory reasonCategory) {}   // Decision : QUALIFIED, REJECTED
```

Exemple : poche percée, constatée au laboratoire. Les résultats doivent **déjà être saisis** (`PUT /analyses/{id}/results`), sinon le rejet est refusé en 409 `RESULTS_MISSING`.

```json
{ "decision": "REJECTED", "reason": "Poche percée à la réception", "reasonCategory": "TECHNICAL" }
```

- `reason` est obligatoire pour un rejet ; absent ou vide : 400 `VALIDATION_ERROR` avec `field` = `reasonProvidedForRejection`.
- `reason` et `reasonCategory` sont sans effet pour une décision `QUALIFIED`.

### `AnalysisResponse`, `TestResultResponse`

```java
public record AnalysisResponse(Long id, String bagCode, Long donationId, Long donorId,
        BloodGroup declaredBloodGroup, BloodGroup confirmedBloodGroup, AnalysisStatus status,
        String rejectionReason, RejectionCategory rejectionCategory, TestResultResponse results,
        Instant collectedAt, boolean reviewRequested, String reviewReason, Instant createdAt, Instant decidedAt) {}
public record TestResultResponse(TestOutcome hiv, TestOutcome hbv, TestOutcome hcv, TestOutcome syphilis,
        BigDecimal hemoglobin, Instant enteredAt) {}
```

```json
{ "id": 12, "bagCode": "DL-2026-000042", "donationId": 42, "donorId": 7, "declaredBloodGroup": "O_NEG",
  "confirmedBloodGroup": "O_NEG", "status": "REJECTED", "rejectionReason": "Poche percée à la réception",
  "rejectionCategory": "TECHNICAL",
  "results": { "hiv": "NEGATIVE", "hbv": "NEGATIVE", "hcv": "NEGATIVE", "syphilis": "NEGATIVE",
    "hemoglobin": 14.2, "enteredAt": "2026-12-09T10:30:00Z" },
  "collectedAt": "2026-12-08T09:10:00Z", "reviewRequested": false, "reviewReason": null,
  "createdAt": "2026-12-08T09:10:05Z", "decidedAt": "2026-12-09T11:00:00Z" }
```

### Page de `GET /analyses`

```json
{ "content": [], "page": { "size": 20, "number": 0, "totalElements": 0, "totalPages": 0 } }
```

## 4. Endpoints

Base : `http://localhost:8090` (via la Gateway). « rôle » désigne le refus de rôle, sans corps (§4.1).

| Méthode | Chemin | Rôles | Propriété | Succès | Erreurs |
|---|---|---|---|---|---|
| `GET` | `/api/v1/analyses` | `LAB_TECHNICIAN` | — | 200 page de `AnalysisResponse` | 400 `VALIDATION_ERROR` ; 401 ; 403 rôle |
| `GET` | `/api/v1/analyses/{id}` | `LAB_TECHNICIAN` | — | 200 `AnalysisResponse` | 400 `VALIDATION_ERROR` ; 401 ; 403 rôle ; 404 `NOT_FOUND` |
| `POST` | `/api/v1/analyses` | `LAB_TECHNICIAN`, `ADMIN` | — | 201 `AnalysisResponse` + `Location` | 400 `VALIDATION_ERROR`, `MALFORMED_JSON` ; 401 ; 403 rôle ; 409 `BAG_ALREADY_ANALYSED` |
| `PUT` | `/api/v1/analyses/{id}/results` | `LAB_TECHNICIAN` | — | 200 `AnalysisResponse` | 400 `VALIDATION_ERROR`, `MALFORMED_JSON` ; 401 ; 403 rôle ; 404 `NOT_FOUND` ; 409 `ANALYSIS_ALREADY_DECIDED`, `CONCURRENT_UPDATE` |
| `PATCH` | `/api/v1/analyses/{id}/decision` | `LAB_TECHNICIAN` | — | 200 `AnalysisResponse` | 400 `VALIDATION_ERROR`, `MALFORMED_JSON` ; 401 ; 403 rôle ; 404 `NOT_FOUND` ; 409 `ANALYSIS_ALREADY_DECIDED`, `RESULTS_MISSING`, `POSITIVE_RESULT`, `COLLECTED_AT_MISSING`, `MEDICAL_REASON_REQUIRED`, `CONCURRENT_UPDATE` |

- `GET /analyses` accepte les paramètres facultatifs `status`, `page`, `size` (20 par défaut) et `sort` (`createdAt` croissant par défaut).
- **Tri** : `sort=<propriété>[,asc|desc]`, répétable, sur ces propriétés seulement : `id`, `bagCode`, `donationId`, `donorId`, `declaredBloodGroup`, `confirmedBloodGroup`, `status`, `rejectionReason`, `rejectionCategory`, `collectedAt`, `reviewRequested`, `reviewReason`, `createdAt`, `decidedAt`. Toute autre propriété → 400 `VALIDATION_ERROR`, `errors` = `[{"field": "sort", ...}]`.
- `POST /analyses` est une création manuelle : l'analyse est normalement créée par `donation.collected` (§7).
- `PUT /analyses/{id}/results` saisit ou corrige les résultats tant que l'analyse n'est pas décidée ; toutes les valeurs sont remplacées.

### 4.1 Règles d'erreur communes

Format Problem Details (guide §9) avec un `code` stable, sauf mention contraire.

- **400** `VALIDATION_ERROR` : champ ou paramètre invalide, y compris un `{id}` non numérique ou un paramètre mal typé ; `errors` = liste de `{field, message}`.
- **400** `MALFORMED_JSON` : corps absent, JSON illisible ou valeur d'énumération inconnue.
- **401** (jeton absent ou invalide) et **403** de rôle : **sans corps**. Aucun contrôle de propriété dans ce service.
- Mauvais rôle **et** corps invalide : **400**, car la validation précède `@PreAuthorize`.
- **405** et **415** : Problem Details sans `code`.

## 5. Règles métier → code d'erreur stable

| Règle | HTTP | `code` |
|---|---|---|
| Analyse inexistante | 404 | `NOT_FOUND` |
| Une analyse existe déjà pour la poche | 409 | `BAG_ALREADY_ANALYSED` |
| Analyse déjà décidée (résultats ou décision) | 409 | `ANALYSIS_ALREADY_DECIDED` |
| Décision sans résultats saisis, pour une qualification **comme pour un rejet** | 409 | `RESULTS_MISSING` |
| Qualification avec un test positif | 409 | `POSITIVE_RESULT` |
| Qualification sans date de prélèvement (analyses de bases antérieures au 14/12/2026 seulement ; leur rejet reste possible) | 409 | `COLLECTED_AT_MISSING` |
| Rejet `TECHNICAL` alors qu'un test est positif (confirmé par Amin le 18/12/2026) | 409 | `MEDICAL_REASON_REQUIRED` |
| Analyse modifiée en même temps par une autre requête | 409 | `CONCURRENT_UPDATE` |

Ordre des contrôles de la décision : existence, analyse déjà décidée, résultats, puis règles propres à `QUALIFIED` ou `REJECTED`.

### Catégorie du motif de rejet (`reasonCategory`)

Elle est conservée avec l'analyse (`rejectionCategory`) et transmise dans `bag.rejected`.

| Valeur | Motifs | Effet dans MS1 |
|---|---|---|
| `MEDICAL` | motif lié au donneur : test positif, hémoglobine insuffisante… | ajournement de précaution |
| `TECHNICAL` | poche abîmée, volume ou étiquetage non conforme, problème technique | aucun |

Absente : `MEDICAL`, par prudence.

## 6. Événements produits

Enveloppe et détail : [events.md](events.md) §1, §4.4 et §4.5. Publication **après commit**.

| Clé de routage | Moment de publication | Consommateurs |
|---|---|---|
| `bag.qualified` | décision `QUALIFIED` | MS4 (`stock-service.bag.qualified`) |
| `bag.rejected` | décision `REJECTED` | MS1 (`donor-service.bag.rejected`) |

```json
{ "bagCode": "DL-2026-000042", "donationId": 42, "bloodGroup": "O_NEG", "productType": "RED_CELLS",
  "collectedAt": "2026-12-08T09:10:00Z", "qualifiedAt": "2026-12-09T11:00:00Z", "expiryDate": "2027-01-19" }
```

`bag.qualified` : `bloodGroup` est le groupe confirmé, `productType` vaut toujours `RED_CELLS` en v1, `expiryDate` suit §9. `storageCenterId` n'est pas émis : MS4 applique son centre par défaut.

```json
{ "analysisId": 12, "bagCode": "DL-2026-001000", "donationId": 5, "donorId": 1,
  "reason": "Test VHB positif", "reasonCategory": "MEDICAL", "rejectedAt": "2026-12-14T11:00:00Z" }
```

`bag.rejected` ne contient aucun champ de résultat de test ; `reason` est le texte saisi par le technicien.

## 7. Événements consommés

| File (+ `.dlq`) | Événement | Effet | Cas particuliers |
|---|---|---|---|
| `lab-service.donation.collected` | `donation.collected` (MS2) | crée une analyse `PENDING` à partir de `donationId`, `bagCode`, `donorId`, `bloodGroup`, `collectedAt` | `eventId` ou l'un de ces cinq champs absent → DLQ ; `bagCode` déjà connu → ignoré (WARN) |
| `lab-service.transfusion.reaction.reported` | `transfusion.reaction.reported` (MS5) | retrouve l'analyse par `unitCode` et la marque pour réexamen (`reviewRequested`, `reviewReason` avec la gravité) ; le statut ne change pas | unité inconnue → WARN et acquittement |

- Idempotence : `eventId` enregistré dans `processed_events`, dans la même transaction que le traitement ; un `eventId` déjà vu est ignoré.
- Erreurs : 3 tentatives, puis DLQ.
- Le record de MS3 pour la réaction déclare un champ `reportedAt` que MS5 n'émet jamais : il reste `null` et n'est pas utilisé.

## 8. Appels Feign

Aucun.

## 9. Paramètres Config Server

Fichier `config-repo/lab-service.properties`.

| Propriété | Valeur par défaut | Rôle |
|---|---|---|
| `damlink.lab.red-cells-shelf-life-days` | `42` | `expiryDate` = date de prélèvement (`Africa/Tunis`) + cette durée. Doit rester égal à `damlink.stock.shelf-life-days.RED_CELLS` (MS4) |

## 10. Données de démonstration

Voir [demo-data.md](demo-data.md) §3. Profil `dev` seulement (profil par défaut en local), si la table est vide ; aucun événement publié. `collectedAt` = premier démarrage − 2 jours.

| Code | Don | Donneur | Groupe | État |
|---|---|---|---|---|
| `DL-2026-000001` | 1 | 1 | `O_NEG` | `PENDING`, sans résultats |
| `DL-2026-000002` | 2 | 2 | `A_POS` | `PENDING`, résultats négatifs saisis |
| `DL-2026-000003` | 3 | 3 | `B_POS` | `QUALIFIED` |
| `DL-2026-000004` | 4 | 4 | `AB_NEG` | `REJECTED`, `MEDICAL` (test VHB positif) |

## 11. Historique des versions

Les versions antérieures à la 1.3 ont été numérotées rétroactivement.

| Date | Version | Auteur | Changement |
|---|---|---|---|
| 2026-12-14 | 1.1 | Amin | Lot B5 : `collectedAt` obligatoire et format de `bagCode` contrôlé à la création, `COLLECTED_AT_MISSING`, payload de `bag.qualified` aligné sur MS4 (`productType` et `expiryDate` ajoutés, `analysisId` et `donorId` retirés), paramètre `damlink.lab.red-cells-shelf-life-days` |
| 2026-12-18 | 1.2 | Amin | Lot B7a : `reasonCategory` (`MEDICAL`, `TECHNICAL`) à la décision et dans `bag.rejected`, 409 `MEDICAL_REASON_REQUIRED`, `errors` en liste `{field, message}` |
| 2026-12-18 | 1.3 | Amin | Lot B7b : structure du modèle de contrat, codes d'erreur de chaque endpoint, DTO manquants, résultats exigés aussi pour un rejet, `MEDICAL_REASON_REQUIRED` confirmé, dépendance au Config Server corrigée ; aucun changement de comportement |
| 2026-12-19 | 1.4 | Amin | Lot B8 : tri limité aux propriétés listées, sinon 400 `VALIDATION_ERROR` sur `sort` (500 auparavant) |
