# Contrat de service — MS1 `donor-service` (Donneurs)

- **Port** : `8081`
- **Nom Eureka** : `donor-service`
- **Base** : H2 fichier `./data/donor-service`
- **Route Gateway** : `/api/v1/donors/**`

## 1. Responsabilité

Le service conserve les profils des donneurs, leur groupe sanguin, leur localisation, leur statut d’éligibilité et leurs ajournements. Il ne lit ni n’écrit dans les bases des autres microservices.

## 2. Endpoints

| Méthode | URI | Rôle | Codes principaux |
|---|---|---|---|
| POST | `/api/v1/donors` | `DONOR` | 201, 400, 401, 409 |
| GET | `/api/v1/donors/me` | `DONOR` | 200, 401, 403, 404, 409 |
| GET | `/api/v1/donors/me/eligibility` | `DONOR` | 200, 401, 403, 404, 409 |
| GET | `/api/v1/donors?bloodGroup=&city=&page=&size=` | `COLLECTION_AGENT`, `ADMIN` | 200, 401, 403 |
| GET | `/api/v1/donors/{id}/eligibility` | `COLLECTION_AGENT`, `ADMIN` ; `DONOR` pour lui-même seulement | 200, 401, 403, 404, 409 |
| POST | `/api/v1/donors/{id}/deferrals` | `COLLECTION_AGENT` | 201, 400, 401, 403, 404 |
| PUT | `/api/v1/donors/{id}` | `DONOR`, `COLLECTION_AGENT`, `ADMIN` | 200, 400, 401, 403, 404, 409 |
| DELETE | `/api/v1/donors/{id}` | `DONOR`, `COLLECTION_AGENT`, `ADMIN` | 204, 401, 403, 404 |

Le rôle `DONOR` ne peut consulter l'éligibilité, modifier ou supprimer que son propre profil (sinon 403 `DONOR_NOT_OWNED`) ; le contrôle de propriété est effectué dans le service à partir du donneur courant (§2.1).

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

`POST /donors` refuse (409 `DONOR_ALREADY_REGISTERED`) un compte dont le `sub` ou le `preferred_username` est déjà rattaché.

### 2.2 `GET /api/v1/donors/me/eligibility`

Éligibilité du donneur connecté. C'est l'endpoint appelé par MS2 (Feign, jeton relayé) à la prise de rendez-vous ; MS2 enregistre le `donorId` renvoyé.

```json
{ "donorId": 1, "eligible": true, "nextEligibleDate": null, "reason": "OK" }
```

`reason` : `OK`, `PERMANENT_DEFERRAL`, `ACTIVE_DEFERRAL`, `MIN_DELAY_NOT_ELAPSED`. `GET /donors/{id}/eligibility` renvoie le même objet.

## 3. Règles métier présentes

- un compte Keycloak ne peut être inscrit qu’une seule fois ;
- le CIN et l’e-mail sont uniques ;
- un ajournement non permanent exige une date de fin non antérieure à la date de début ;
- un ajournement permanent rend le donneur inéligible ;
- un donneur n’est pas éligible avant `nextEligibleDate` ;
- les validations d’entrée utilisent Bean Validation ;
- les erreurs métier sont renvoyées au format Problem Details avec un code stable.

## 4. Événements et intégration à confirmer

Le catalogue commun prévoit que MS1 produise `donor.registered`, `donor.updated` et `donor.eligibility.changed`, notamment pour alimenter MS7 Géo-urgence. Il prévoit également des consommations par MS1 de `donation.collected`, `bag.rejected` et `transfusion.reaction.reported`.

Ces échanges ne sont pas présents dans les sources MS1 fournies et ne sont pas inventés dans cette intégration. Les payloads marqués « proposition » dans `events.md` et `geo-service.md` doivent être confirmés par l’équipe avant implémentation. Tant que cette validation n’est pas faite, l’intégration fonctionnelle automatique MS1 ↔ MS7/RabbitMQ reste incomplète.

## 5. Configuration

`config-repo/donor-service.properties` définit le délai minimal entre deux dons : `56` jours. Les données de démonstration sont chargées hors profil `test`.

## 6. Historique des versions

| Date | Changement |
|---|---|
| 13/12/2026 | Lot B2 (étape 0) : 409 `DONOR_IDENTITY_MISMATCH` confirmé, réinitialisation de la base de démo après recréation du realm |
| 13/12/2026 | Lot B1 : rattachement par `preferred_username` puis `sub`, `GET /donors/me/eligibility`, 409 `DONOR_IDENTITY_MISMATCH`, `/{id}/eligibility` réservé au propriétaire pour `DONOR` |
