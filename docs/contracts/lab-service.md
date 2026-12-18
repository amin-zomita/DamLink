# Contrat de service — MS3 Laboratoire (`lab-service`)

- **Port** : `8083` · **Nom Eureka** : `lab-service` · **Base** : H2 fichier `./data/lab-service`
- **Préfixe API** : `/api/v1/analyses` (direct) ; Gateway : `http://localhost:8090/api/v1/analyses`
- **Rôles** : `LAB_TECHNICIAN` pour les opérations de laboratoire ; `ADMIN` peut aussi créer manuellement une analyse.

## Responsabilités

Le laboratoire conserve les analyses et résultats biologiques associés au `bagCode`, sans posséder l’entité de poche. Il décide si la poche est qualifiée ou rejetée. Une seule analyse peut être créée par poche ; les analyses décidées ne sont plus modifiables. Une qualification n’est permise que lorsque les résultats sont complets et négatifs. L’entité utilise un verrou optimiste (`@Version`).

## API

| Méthode | URI | Rôle | Résultat principal |
|---|---|---|---|
| `GET` | `/api/v1/analyses?status={status}&page=0&size=20` | `LAB_TECHNICIAN` | Page filtrée d’analyses |
| `GET` | `/api/v1/analyses/{id}` | `LAB_TECHNICIAN` | Détail ou `404` |
| `POST` | `/api/v1/analyses` | `LAB_TECHNICIAN`, `ADMIN` | Création manuelle, `201`; entrée invalide `400`, doublon `409` `BAG_ALREADY_ANALYSED` |
| `PUT` | `/api/v1/analyses/{id}/results` | `LAB_TECHNICIAN` | Saisie/correction des résultats; entrée invalide `400`, analyse décidée `409` |
| `PATCH` | `/api/v1/analyses/{id}/decision` | `LAB_TECHNICIAN` | Décision `QUALIFIED` ou `REJECTED`; règles métier invalides `409` |

Les erreurs métier sont renvoyées au format Problem Details avec un champ `code` stable.

### Création manuelle (`POST /analyses`)

Tous les champs sont obligatoires. `bagCode` suit le format `DL-AAAA-NNNNNN` et `collectedAt` (date du prélèvement) n'est pas dans le futur ; sinon **400** `VALIDATION_ERROR`.

```json
{ "bagCode": "DL-2026-000042", "donationId": 42, "donorId": 7, "bloodGroup": "O_NEG", "collectedAt": "2026-12-08T09:10:00Z" }
```

### Décision (`PATCH /analyses/{id}/decision`)

```json
{ "decision": "REJECTED", "reason": "Poche percée à la réception", "reasonCategory": "TECHNICAL" }
```

`reason` est obligatoire pour un rejet (500 caractères au plus). `reasonCategory` (lot B7a) classe le motif d'un rejet ; elle est conservée avec l'analyse (`rejectionCategory` dans la réponse) et transmise dans `bag.rejected` :

| Valeur | Motifs | Effet dans MS1 |
|---|---|---|
| `MEDICAL` | motif lié au donneur : test positif, hémoglobine insuffisante… | ajournement de précaution |
| `TECHNICAL` | poche abîmée, volume ou étiquetage non conforme, problème technique | aucun |

- Absente : `MEDICAL` (prudence).
- `TECHNICAL` alors qu'un test est positif : **409** `MEDICAL_REASON_REQUIRED`.
- Ignorée pour une décision `QUALIFIED`.

Erreurs de requête : **400** `VALIDATION_ERROR` avec `errors` = liste `{field, message}` ; **400** `MALFORMED_JSON` (dont une valeur d'énumération inconnue).

### Date de prélèvement et qualification

`collectedAt` vient de `donation.collected` ou de la création manuelle. Une analyse antérieure au lot B5 restée sans `collectedAt` ne peut pas être qualifiée (**409** `COLLECTED_AT_MISSING`) ; son rejet reste possible.

## Événements RabbitMQ

Échange topic durable : `damlink.events`; enveloppe partagée décrite dans [events.md](events.md). Les consommateurs sont idempotents via `processed_events`; la publication métier est déclenchée après commit.

| Sens | Événement | File | Effet |
|---|---|---|---|
| Consomme | `donation.collected` | `lab-service.donation.collected` | Crée une analyse `PENDING` à partir de `donationId`, `bagCode`, `donorId`, `bloodGroup`, `collectedAt`, tous obligatoires ; champ ou `eventId` absent → DLQ ; `bagCode` déjà connu → ignoré (WARN) |
| Consomme | `transfusion.reaction.reported` | `lab-service.transfusion.reaction.reported` | Marque l’analyse de la poche pour réexamen |
| Produit | `bag.qualified` | consommé par `stock-service.bag.qualified` | Émet `bagCode`, `donationId`, `bloodGroup` (groupe confirmé), `productType` (toujours `RED_CELLS` en v1), `collectedAt`, `qualifiedAt`, `expiryDate` ; `storageCenterId` n'est pas émis (MS4 applique son centre par défaut). Détail : [events.md](events.md) §4.4 |
| Produit | `bag.rejected` | consommé par `donor-service.bag.rejected` (MS1) | Motif de rejet, `reasonCategory` et identifiants de traçabilité ; aucun résultat de test. Détail : [events.md](events.md) §4.5 |

La configuration commune prévoit trois tentatives puis une dead-letter queue (DLQ). Il n’y a pas d’Outbox : un arrêt RabbitMQ après commit peut faire perdre une publication ; cette limite demeure à traiter pour une garantie de livraison durable.

## Paramètres

| Paramètre | Défaut | Rôle |
|---|---|---|
| `damlink.lab.red-cells-shelf-life-days` | `42` | `expiryDate` = date de prélèvement (`Africa/Tunis`) + cette durée. Doit rester égal à `damlink.stock.shelf-life-days.RED_CELLS` (MS4) |

## Démarrage et tests

Depuis `services/lab-service`, Java 17+ : `./mvnw test` (Windows : `mvnw.cmd test`) puis `./mvnw spring-boot:run`. Keycloak (8089), Eureka (8761), Config Server (8888) et RabbitMQ sont nécessaires pour une intégration complète ; le service peut démarrer localement sans ces dépendances. Le profil `dev` est le profil par défaut en local et charge des données de démonstration ; fournissez explicitement un profil non-`dev` dans les environnements partagés.

## Historique des versions

| Date | Changement |
|---|---|
| 18/12/2026 | Lot B7a : `reasonCategory` (`MEDICAL`, `TECHNICAL`) à la décision et dans `bag.rejected`, 409 `MEDICAL_REASON_REQUIRED`, `errors` en liste `{field, message}` |
| 14/12/2026 | Lot B5 : `collectedAt` obligatoire et format de `bagCode` contrôlé à la création, `COLLECTED_AT_MISSING`, payload de `bag.qualified` aligné sur MS4 (`productType` et `expiryDate` ajoutés, `analysisId` et `donorId` retirés), paramètre `damlink.lab.red-cells-shelf-life-days` |
