# MS1 · Donneurs — donor-service

Responsable : Ismail Hajali · Port : 8081 · Base : H2 fichier `./data/donor-service` · Nom Eureka : DONOR-SERVICE

Contrat (fait foi) : [docs/contracts/donor-service.md](../../docs/contracts/donor-service.md).

## Rôle
Conserve le profil des donneurs (identité, groupe sanguin, position), leurs ajournements et leur éligibilité : délai entre deux dons, ajournements, désactivation. Il rattache chaque profil à un compte Keycloak.

Ne fait pas : rendez-vous et prélèvements (MS2), analyses (MS3), recherche de donneurs proches (MS7).

## Lancer
Prérequis : RabbitMQ, Keycloak, Eureka, Config Server. Depuis ce dossier :

```powershell
.\mvnw.cmd package
java -jar target\donor-service-1.0.0-SNAPSHOT.jar
```

**Arrêt** : Ctrl+C, puis vérifier « Graceful shutdown complete » dans le journal. Ne pas utiliser `spring-boot:run` : Ctrl+C y arrête brutalement la JVM, avec un risque de perte pour la base H2.

IntelliJ : configuration « donor-service :8081 », *Working directory* `$MODULE_WORKING_DIR$` (sinon la base est créée ailleurs).

Au premier démarrage, deux donneurs de démonstration sont insérés si la table est vide : `donor1` (O_NEG, éligible) et `donor2` (A_POS, ajourné).
Le profil `dev` (par défaut) active la console H2 : http://localhost:8081/h2-console. Swagger UI : http://localhost:8081/swagger-ui.html.

## API (via la Gateway : http://localhost:8090/api/v1)
401 sans jeton et 403 sans corps pour un rôle non listé, sur tous les endpoints.

| Méthode | URI | Rôles | Codes |
|---|---|---|---|
| POST | `/donors` | DONOR | 201, 400, 409 |
| GET | `/donors/me` | DONOR | 200, 404, 409 |
| PUT | `/donors/me` | DONOR | 200, 400, 404, 409 |
| GET | `/donors/me/eligibility` | DONOR (appelé par MS2) | 200, 404, 409 |
| GET | `/donors?bloodGroup=&city=` | COLLECTION_AGENT, ADMIN | 200 |
| GET | `/donors/{id}/eligibility` | COLLECTION_AGENT, ADMIN ; DONOR pour lui-même | 200, 403, 404, 409 |
| POST | `/donors/{id}/deferrals` | COLLECTION_AGENT | 201, 400, 404 |
| PUT | `/donors/{id}` | COLLECTION_AGENT, ADMIN ; DONOR pour lui-même | 200, 400, 403, 404, 409 |
| DELETE | `/donors/{id}` (désactivation) | COLLECTION_AGENT, ADMIN ; DONOR pour lui-même | 204, 403, 404 |

Codes d'erreur : `DONOR_NOT_FOUND`, `DONOR_NOT_OWNED`, `DONOR_IDENTITY_MISMATCH`, `DONOR_ALREADY_REGISTERED`, `CIN_ALREADY_EXISTS`, `EMAIL_ALREADY_EXISTS`, `UNIQUE_CONSTRAINT_VIOLATION`, `DEFERRAL_END_DATE_REQUIRED`, `DEFERRAL_END_DATE_INVALID`, `VALIDATION_ERROR`, `MALFORMED_JSON`.

## Événements
Enveloppe et payloads : [events.md](../../docs/contracts/events.md) §4.1 à §4.5.

| Produit / consommé | Événement | File (+ `.dlq`) | Effet |
|---|---|---|---|
| produit | `donor.registered` | — (MS7) | inscription |
| produit | `donor.updated` | — (MS7) | changement de groupe sanguin, de position ou de login Keycloak |
| produit | `donor.eligibility.changed` | — (MS7) | changement de `eligible` ou de `nextEligibleDate` : don, ajournement, poche rejetée, désactivation, fin de délai ou d'ajournement |
| consommé | `donation.collected` (MS2) | `donor-service.donation.collected` | date du dernier don et délai avant le prochain |
| consommé | `bag.rejected` (MS3) | `donor-service.bag.rejected` | `reasonCategory` `MEDICAL`, absente ou inconnue : ajournement de précaution ; `TECHNICAL` : aucun effet |

- Les trois événements produits portent l'état complet du donneur et partent après commit. Le dernier état communiqué est gardé en base : rien n'est republié s'il n'a pas changé. Les données de démonstration ne publient rien.
- Consommateurs idempotents par `eventId` (`processed_events`), 3 tentatives puis DLQ.
- `transfusion.reaction.reported` **n'est pas consommé** : un consommateur n'appelle aucun service et MS5 ne connaît pas le donneur, l'événement ne permet donc pas de le retrouver. Après une réaction, un agent saisit l'ajournement (`POST /donors/{id}/deferrals`).

## Appels synchrones et repli
Aucun appel sortant. MS2 appelle `GET /donors/me/eligibility` avec le jeton du donneur.

## Paramètres (Config Server)
`config-repo/donor-service.properties` :

| Propriété | Valeur | Rôle |
|---|---|---|
| `damlink.donor.min-days-between-donations` | 56 | délai minimal entre deux dons, en jours |
| `damlink.donor.rejection-deferral-days` | 180 | ajournement de précaution après le rejet d'une poche pour motif médical, en jours |

Dans `application.properties` : `damlink.donor.eligibility-refresh.initial-delay` (`PT1M`) et `damlink.donor.eligibility-refresh.fixed-delay` (`PT1H`), rythme du contrôle périodique de l'éligibilité.

## Règles métier et tests associés
`.\mvnw.cmd clean test`, sans aucun autre composant démarré (H2 en mémoire).

| Règle | Tests |
|---|---|
| CIN, e-mail et compte Keycloak uniques | `DonorServiceTest` |
| Rattachement par login puis par `sub`, 409 si le `sub` diffère | `DonorServiceTest`, `DonorControllerSecurityTest` |
| Éligibilité : ajournement permanent, ajournement en cours, délai entre dons | `DonorServiceTest`, `DonorPropertiesTest` |
| Fin de délai ou d'ajournement détectée et publiée une seule fois | `EligibilityRefreshTest` |
| Propriété : un donneur n'accède qu'à son profil | `DonorServiceTest`, `DonorControllerSecurityTest` |
| Désactivation : historique conservé, une seule publication | `DonorServiceTest`, `DonorEventPublicationTest` |
| Effets des événements, idempotence, catégories de rejet, message incomplet refusé | `DonorConsumersTest` |
| Publication après commit, payload exact | `DonorEventPublicationTest` |
| Files, 3 tentatives puis DLQ | `RabbitMQConfigTest` |
| 401, 403 et accès autorisé par endpoint, erreurs 400 | `DonorControllerSecurityTest` |
| Actuator et console H2 | `ActuatorSecurityTest`, `H2ConsoleSecurityTest`, `H2ConsoleDisabledTest` |

## Choix techniques et limites
- Dates métier dans le fuseau `Africa/Tunis`.
- Verrou pessimiste sur le donneur pendant toute modification : l'événement porte toujours un état cohérent.
- `DELETE` ne supprime rien : le donneur passe à `INACTIVE`. Pas de réactivation en v1, pas de réinscription avec le même compte, et les rendez-vous déjà pris dans MS2 ne sont pas annulés.
- `nextEligibleDate` de `GET /donors/me` ne tient compte que du délai entre dons ; celui de `/me/eligibility` inclut aussi les ajournements.
- Après une recréation du realm Keycloak, les `sub` changent : réinitialiser la base de démonstration ([demo-data.md](../../docs/contracts/demo-data.md) §4).
- Pas d'Outbox : si RabbitMQ est arrêté au moment de la publication, l'événement est perdu.

## Vérifications
- Identité du donneur : [B1-identite-donneur.txt](../../docs/verification/integration/B1-identite-donneur.txt)
- Événements : [B4-evenements-donneur.txt](../../docs/verification/integration/B4-evenements-donneur.txt)
- Sécurité : [B6-securite.txt](../../docs/verification/integration/B6-securite.txt)
- Désactivation, `reasonCategory`, Actuator : [B7a-gateway.txt](../../docs/verification/integration/B7a-gateway.txt)
- Résultats des tests : [docs/verification/integration/](../../docs/verification/integration/)
