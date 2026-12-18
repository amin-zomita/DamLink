# Contrat de service — MS1 `donor-service` (Donneurs)

- **Port** : `8081`
- **Nom Eureka** : `donor-service`
- **Base** : H2 fichier `./data/donor-service`
- **Route Gateway** : `/api/v1/donors/**`

## 1. Responsabilité

Le service conserve les profils des donneurs, leur groupe sanguin, leur localisation, leur statut d’éligibilité et leurs ajournements. Il ne lit ni n’écrit dans les bases des autres microservices.

## 2. Endpoints

> Les points marqués « lot B4 » et le §4 sont implémentés et vérifiés (14/12/2026).

| Méthode | URI | Rôle | Codes principaux |
|---|---|---|---|
| POST | `/api/v1/donors` | `DONOR` | 201, 400, 401, 409 |
| GET | `/api/v1/donors/me` | `DONOR` | 200, 401, 403, 404, 409 |
| PUT | `/api/v1/donors/me` (lot B4) | `DONOR` | 200, 400, 401, 403, 404, 409 |
| GET | `/api/v1/donors/me/eligibility` | `DONOR` | 200, 401, 403, 404, 409 |
| GET | `/api/v1/donors?bloodGroup=&city=&page=&size=` | `COLLECTION_AGENT`, `ADMIN` | 200, 401, 403 |
| GET | `/api/v1/donors/{id}/eligibility` | `COLLECTION_AGENT`, `ADMIN` ; `DONOR` pour lui-même seulement | 200, 401, 403, 404, 409 |
| POST | `/api/v1/donors/{id}/deferrals` | `COLLECTION_AGENT` | 201, 400, 401, 403, 404 |
| PUT | `/api/v1/donors/{id}` | `DONOR`, `COLLECTION_AGENT`, `ADMIN` | 200, 400, 401, 403, 404, 409 |
| DELETE | `/api/v1/donors/{id}` (désactivation, §2.3) | `DONOR`, `COLLECTION_AGENT`, `ADMIN` | 204, 401, 403, 404 |

Le rôle `DONOR` ne peut consulter l'éligibilité, modifier ou désactiver que son propre profil (sinon 403 `DONOR_NOT_OWNED`) ; le contrôle de propriété est effectué dans le service à partir du donneur courant (§2.1).

`PUT /donors/me` modifie le profil du donneur connecté ; son corps est le même que celui de `PUT /donors/{id}` :

```json
{ "fullName": "Youssef Ben Ali", "email": "donor1@damlink.local", "cin": "87654321", "bloodGroup": "O_NEG",
  "city": "Tunis", "latitude": 36.8335, "longitude": 10.1815 }
```

`latitude` et `longitude` sont facultatives et exposées dans la réponse. Bornes (lot B4) : -90 à 90 et -180 à 180, sinon **400** `VALIDATION_ERROR`. Tous les champs sont remplacés : une position omise est effacée.

### 2.1 Identité du donneur courant (décision du 13/12/2026, lot B1)

L'entité `Donor` porte deux identifiants Keycloak :

| Champ | Contenu | Rempli par |
|---|---|---|
| `keycloakUsername` | claim `preferred_username` (`donor1`…), unique | données de démo, `POST /donors` |
| `keycloakUserId` | claim `sub` (UUID), unique, vide pour les données de démo | premier appel authentifié du donneur, `POST /donors` |

Résolution du donneur courant (`/me`, `/me/eligibility`, contrôles de propriété du rôle `DONOR`) :
1. recherche par `keycloakUsername` = `preferred_username` du jeton (à défaut, recherche par `keycloakUserId` = `sub`) ;
2. aucun donneur → **404** `DONOR_NOT_FOUND` ;
3. `keycloakUserId` vide → le `sub` du jeton y est enregistré (une seule fois) ;
4. `keycloakUserId` renseigné et différent du `sub` du jeton → **409** `DONOR_IDENTITY_MISMATCH`. Jamais une 500. **Décision validée (13/12/2026, Amin)** : ce 409 est conservé ; après une recréation du realm Keycloak (tous les `sub` changent), on réinitialise la base H2 de démo de MS1 (voir [demo-data.md](demo-data.md) §4).

Login modifié dans Keycloak (lot B4) : si le donneur est retrouvé par `sub` et que le `preferred_username` du jeton diffère de `keycloakUsername`, MS1 met à jour `keycloakUsername` et publie `donor.updated` (§4.1).

`POST /donors` refuse (409 `DONOR_ALREADY_REGISTERED`) un compte dont le `sub` ou le `preferred_username` est déjà rattaché.

### 2.2 `GET /api/v1/donors/me/eligibility`

Éligibilité du donneur connecté. C'est l'endpoint appelé par MS2 (Feign, jeton relayé) à la prise de rendez-vous ; MS2 enregistre le `donorId` renvoyé.

```json
{ "donorId": 1, "eligible": true, "nextEligibleDate": null, "reason": "OK" }
```

`reason` : `OK`, `INACTIVE` (donneur désactivé, §2.3), `PERMANENT_DEFERRAL`, `ACTIVE_DEFERRAL`, `MIN_DELAY_NOT_ELAPSED`. `GET /donors/{id}/eligibility` renvoie le même objet.

`nextEligibleDate` (lot B4) est le premier jour où le donneur peut redonner :
- le plus tardif entre la date issue du délai entre dons et la fin de l'ajournement en cours + 1 jour ;
- `null` si aucune contrainte n'est connue, en cas d'ajournement permanent ou de donneur désactivé ;
- toujours renvoyée une fois passée, avec `eligible` = `true` ;
- dans le profil (`GET /donors/me`, `GET /donors`), le champ du même nom ne porte que la date issue du délai entre dons, sans les ajournements.

### 2.3 Désactivation d'un donneur (décision du 17/12/2026, lot B7a)

`DELETE /donors/{id}` ne supprime aucune ligne : le donneur passe au statut `INACTIVE`, son profil, ses dons et ses ajournements sont conservés.

- Réponse **204**, y compris si le donneur est déjà `INACTIVE` (aucun nouvel effet, aucun nouvel événement).
- `donor.eligibility.changed` est toujours publié avec `eligible` = `false` et `nextEligibleDate` = `null` : MS7 retire le donneur de ses recherches.
- L'éligibilité vaut `eligible` = `false`, `reason` = `INACTIVE` : MS2 refuse tout nouveau rendez-vous en 409 `DONOR_NOT_ELIGIBLE`.
- Un don, un ajournement ou un rejet de poche reçu ensuite est enregistré, sans changer le statut.
- Limites v1 : pas de réactivation ; une nouvelle inscription du même compte reste refusée (409 `DONOR_ALREADY_REGISTERED`) ; un rendez-vous déjà pris dans MS2 n'est pas annulé.

`status` : `ELIGIBLE`, `NOT_ELIGIBLE`, `DEFERRED`, `INACTIVE`.

### 2.4 Erreurs de requête

**400** `VALIDATION_ERROR` avec `errors` = liste `{field, message}` (champ ou paramètre invalide) ; **400** `MALFORMED_JSON` (corps absent ou illisible).

## 3. Règles métier présentes

- un compte Keycloak ne peut être inscrit qu’une seule fois ;
- le CIN et l’e-mail sont uniques ;
- un ajournement non permanent exige une date de fin non antérieure à la date de début ;
- un ajournement permanent rend le donneur inéligible ;
- un donneur n’est pas éligible avant `nextEligibleDate` ;
- les validations d’entrée utilisent Bean Validation ;
- les erreurs métier sont renvoyées au format Problem Details avec un code stable.

## 4. Événements (lot B4)

Enveloppe, payloads et exemples : [events.md](events.md) §1 et §4. Exchange `damlink.events`.

### 4.1 Événements produits

Publiés après commit, consommés par MS7. Les trois portent le même payload : l'état complet du donneur ([events.md](events.md) §4.1).

| Événement | Déclencheur |
|---|---|
| `donor.registered` | `POST /donors` |
| `donor.updated` | changement de `bloodGroup`, `latitude`, `longitude` ou `keycloakUsername` ; un changement de ville, de nom, d'e-mail ou de CIN seul ne publie rien |
| `donor.eligibility.changed` | changement de `eligible` ou de `nextEligibleDate` : don, ajournement saisi, poche rejetée, désactivation (§2.3), fin de délai ou d'ajournement (contrôle périodique 1 minute après le démarrage, puis toutes les heures) |

`occurredAt` est l'instant du changement dans MS1 (précision milliseconde), identique dans l'enveloppe et le payload.

### 4.2 Événements consommés

| File (+ `.dlq`) | Champs exigés | Effet |
|---|---|---|
| `donor-service.donation.collected` | `eventId`, `donorId`, `bagCode`, `collectedAt` | `lastDonationDate` = date de `collectedAt` (`Africa/Tunis`) ; date issue du délai = cette date + `min-days-between-donations` ; jamais de recul si un don plus ancien arrive en retard ; puis `donor.eligibility.changed` |
| `donor-service.bag.rejected` | `eventId`, `donorId`, `bagCode`, `reason`, `rejectedAt` | selon `reasonCategory` (lot B7a) : `MEDICAL` → ajournement de précaution non permanent de `rejection-deferral-days` jours à partir de la date de `rejectedAt` (`Africa/Tunis`), le donneur peut redonner à cette date + `rejection-deferral-days`, puis `donor.eligibility.changed` ; `TECHNICAL` → aucun ajournement, aucun événement ; absente ou inconnue (ancien producteur) → traitée comme `MEDICAL`, avec un WARN |

- Idempotence : `eventId` enregistré dans `processed_events`, dans la même transaction que le traitement ; un `eventId` déjà vu est ignoré.
- Erreurs : 3 tentatives, puis DLQ. Un champ exigé absent mène à la DLQ.
- Donneur inconnu : WARN et acquittement.
- Le `bloodGroup` de `donation.collected` n'est pas recopié sur le profil (WARN s'il est différent).

MS1 **ne consomme pas** `transfusion.reaction.reported` : un consommateur n'appelle aucun service et MS5 ne connaît pas le donneur. MS3 reste consommateur.

### 4.3 Limites v1

- Après une réaction transfusionnelle, l'ajournement est saisi à la main par un agent (`POST /donors/{id}/deferrals`).
- `bag.rejected` ne porte aucun marqueur médical : MS1 ne connaît que la catégorie du motif (`MEDICAL` ou `TECHNICAL`).
- Les données de démonstration ne publient rien.

## 5. Configuration

Fichier `config-repo/donor-service.properties` :

| Paramètre | Défaut | Rôle |
|---|---|---|
| `damlink.donor.min-days-between-donations` | `56` | délai minimal entre deux dons, en jours |
| `damlink.donor.rejection-deferral-days` (lot B7a, ex-`rejected-bag-deferral-days`) | `180` | durée de l'ajournement de précaution après le rejet d'une poche pour motif `MEDICAL`, en jours |

Les données de démonstration sont chargées hors profil `test`.

## 6. Historique des versions

| Date | Changement |
|---|---|
| 18/12/2026 | Lot B7a : `DELETE` devient une désactivation (`INACTIVE`, §2.3), `reasonCategory` de `bag.rejected` (§4.2), paramètre renommé `damlink.donor.rejection-deferral-days`, erreurs 400 (§2.4) |
| 14/12/2026 | Lot B4 : `PUT /donors/me`, bornes de position, mise à jour de `keycloakUsername`, règle de `nextEligibleDate`, événements produits et consommés (§4), paramètre `damlink.donor.rejected-bag-deferral-days` |
| 13/12/2026 | Lot B2 (étape 0) : 409 `DONOR_IDENTITY_MISMATCH` confirmé, réinitialisation de la base de démo après recréation du realm |
| 13/12/2026 | Lot B1 : rattachement par `preferred_username` puis `sub`, `GET /donors/me/eligibility`, 409 `DONOR_IDENTITY_MISMATCH`, `/{id}/eligibility` réservé au propriétaire pour `DONOR` |
