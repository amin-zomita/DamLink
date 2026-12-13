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
| GET | `/api/v1/donors/me` | `DONOR` | 200, 401, 404 |
| GET | `/api/v1/donors?bloodGroup=&city=&page=&size=` | `COLLECTION_AGENT`, `ADMIN` | 200, 401, 403 |
| GET | `/api/v1/donors/{id}/eligibility` | `DONOR`, `COLLECTION_AGENT`, `ADMIN` | 200, 401, 403, 404 |
| POST | `/api/v1/donors/{id}/deferrals` | `COLLECTION_AGENT` | 201, 400, 401, 403, 404 |
| PUT | `/api/v1/donors/{id}` | `DONOR`, `COLLECTION_AGENT`, `ADMIN` | 200, 400, 401, 403, 404, 409 |
| DELETE | `/api/v1/donors/{id}` | `DONOR`, `COLLECTION_AGENT`, `ADMIN` | 204, 401, 403, 404 |

Le rôle `DONOR` ne peut modifier ou supprimer que son propre profil ; le contrôle de propriété est effectué dans le service à partir du claim `sub`.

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
