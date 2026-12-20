# MS2 · Collectes — collection-service

Responsable : Nidhal Gouader · Port : 8082 · Base : H2 fichier `./data/collection-service` · Nom Eureka : COLLECTION-SERVICE

Contrat (fait foi) : [docs/contracts/collection-service.md](../../docs/contracts/collection-service.md).

## Rôle
Gère les campagnes, les sites de collecte, les créneaux, les rendez-vous des donneurs et l'enregistrement des prélèvements. Il attribue à chaque poche son code `DL-AAAA-NNNNNN`.

Ne fait pas : profil et éligibilité du donneur (demandés à MS1), analyses (MS3).

## Lancer
Prérequis : RabbitMQ, Keycloak, Eureka, Config Server ; MS1 pour prendre un rendez-vous confirmé. Depuis ce dossier :

```powershell
.\mvnw.cmd package
java -jar target\collection-service-1.0.0-SNAPSHOT.jar
```

**Arrêt** : Ctrl+C, puis vérifier « Graceful shutdown complete » dans le journal. Ne pas utiliser `spring-boot:run` : Ctrl+C y arrête brutalement la JVM, avec un risque de perte pour la base H2.

IntelliJ : configuration « collection-service :8082 », *Working directory* `$MODULE_WORKING_DIR$` (sinon la base est créée ailleurs).

Aucune donnée de démonstration : créer un site (`admin1`) puis un créneau (`agent1` ou `admin1`) avant de prendre un rendez-vous.
Le profil `dev` (par défaut) active la console H2 : http://localhost:8082/h2-console. Swagger UI : http://localhost:8082/swagger-ui.html.

## API (via la Gateway : http://localhost:8090/api/v1)
401 sans jeton et 403 sans corps pour un rôle non listé.

| Méthode | URI | Rôles | Codes |
|---|---|---|---|
| POST | `/campaigns` | ADMIN | 201, 400 |
| GET | `/campaigns` | tout utilisateur authentifié | 200 |
| POST | `/sites` | ADMIN | 201, 400, 404 |
| GET | `/sites` | tout utilisateur authentifié | 200 |
| POST | `/slots` | COLLECTION_AGENT, ADMIN | 201, 400, 404 |
| GET | `/sites/{id}/slots?date=` | tout utilisateur authentifié | 200, 400, 404 |
| POST | `/appointments` | DONOR | 201, 400, 404, 409 |
| GET | `/appointments/me` | DONOR | 200 |
| GET | `/appointments/{id}` | DONOR (le sien), COLLECTION_AGENT, QUALITY_AGENT | 200, 403, 404 |
| PATCH | `/appointments/{id}/status` | DONOR (annuler le sien), COLLECTION_AGENT | 200, 400, 403, 404, 409 |
| POST | `/donations` | COLLECTION_AGENT | 201, 400, 404, 409 |

Codes d'erreur : `SLOT_FULL`, `ACTIVE_APPOINTMENT_EXISTS`, `DONOR_NOT_ELIGIBLE`, `DONOR_NOT_FOUND`, `DONOR_IDENTITY_MISMATCH`, `DONOR_ID_UNRESOLVED`, `INVALID_STATUS_TRANSITION`, `APPOINTMENT_NOT_CONFIRMED`, `DONATION_ALREADY_RECORDED`, `BAG_CODE_RANGE_EXHAUSTED`, `CONCURRENT_UPDATE`, `UNIQUE_CONSTRAINT_VIOLATION`, `RESOURCE_NOT_FOUND`, `REMOTE_REQUEST_REJECTED`, `UNAUTHORIZED` (401 relayé de MS1), `FORBIDDEN`, `BAD_REQUEST`, `VALIDATION_ERROR`, `MALFORMED_JSON`.

## Événements
Enveloppe et payload : [events.md](../../docs/contracts/events.md) §1 et §4.3.

| Produit / consommé | Événement | File | Effet |
|---|---|---|---|
| produit | `donation.collected` | — (consommé par MS3 et MS1) | après commit de `POST /donations` : MS3 crée l'analyse, MS1 met à jour le dernier don |

Aucun événement consommé.

## Appels synchrones et repli
`POST /appointments` appelle MS1 `GET /api/v1/donors/me/eligibility` (Feign par nom Eureka, jeton du donneur relayé, un circuit breaker).

| Réponse de MS1 | Résultat |
|---|---|
| éligible | 201, rendez-vous `CONFIRMED` avec le `donorId` de MS1 |
| non éligible | 409 `DONOR_NOT_ELIGIBLE`, aucun rendez-vous |
| toute réponse 4xx | même statut, aucun rendez-vous, jamais 503 |
| panne, délai dépassé, 5xx, circuit ouvert | 201, rendez-vous `PENDING_VERIFICATION` sans `donorId` |

Un rendez-vous `PENDING_VERIFICATION` ne peut pas être confirmé (409 `DONOR_ID_UNRESOLVED`) : le donneur l'annule et reprend rendez-vous quand MS1 répond.

## Paramètres (Config Server)
Aucun paramètre `damlink.collection.*`. Les réglages communs (Eureka, RabbitMQ, Feign, Resilience4j) viennent de `config-repo/application.properties`.

## Règles métier et tests associés
`.\mvnw.cmd clean test`, sans aucun autre composant démarré (H2 en mémoire, MS1 et RabbitMQ simulés).

| Règle | Tests |
|---|---|
| Parcours complet, du créneau à la publication de l'événement | `CollectionServiceIntegrationTest` |
| Donneur inéligible, désactivé ou sans profil ; MS1 injoignable ; 4xx relayés | `CollectionServiceIntegrationTest`, `DonorClientFallbackFactoryTest` |
| Rendez-vous sans `donorId` non confirmable | `CollectionServiceIntegrationTest` |
| Annulation : la place du créneau est rendue | `CollectionServiceIntegrationTest` |
| Propriété : un donneur n'accède qu'à ses rendez-vous | `CollectionServiceIntegrationTest`, `AppointmentControllerSecurityTest` |
| Code de poche : format, plage, unicité, appels concurrents | `BagCodeGeneratorTest` |
| 401, 403 et accès autorisé par endpoint | `CampaignControllerSecurityTest`, `SiteControllerSecurityTest`, `SlotControllerSecurityTest`, `AppointmentControllerSecurityTest`, `DonationControllerSecurityTest` |
| Actuator et console H2 | `ActuatorSecurityTest`, `H2ConsoleSecurityTest`, `H2ConsoleDisabledTest` |

## Choix techniques et limites
- Propriété d'un rendez-vous par le `sub` du jeton, sans appel à MS1. Le `donorId` n'est jamais calculé par MS2.
- Codes de poche de `DL-AAAA-001000` à `DL-AAAA-899999`, par séquence de base, sans remise à zéro annuelle. Les plages de démonstration sont réservées ([demo-data.md](../../docs/contracts/demo-data.md) §3).
- Réinitialiser la base de MS2 sans celles de MS3 et MS4 fait réutiliser d'anciens codes, que MS3 ignore : réinitialiser les trois ensemble.
- Verrou optimiste (`@Version`) sur les créneaux et les rendez-vous : 409 `CONCURRENT_UPDATE`.
- Contrainte de la base violée (doublon simultané, valeur trop longue) : 409 ou 400, jamais 500 (`DataIntegrityTest`).
- Limite v1 : un rendez-vous `PENDING_VERIFICATION` n'est pas revérifié automatiquement.
- Pas d'Outbox : si RabbitMQ est arrêté au moment de la publication, l'événement est journalisé en erreur et perdu ; le don reste enregistré.

## Vérifications
- Prise de rendez-vous avec MS1 : [B1-identite-donneur.txt](../../docs/verification/integration/B1-identite-donneur.txt)
- Routage des créneaux : [B3-routage.txt](../../docs/verification/integration/B3-routage.txt)
- Code de poche et chaîne jusqu'au stock : [B5-chaine-poche.txt](../../docs/verification/integration/B5-chaine-poche.txt)
- Sécurité et circuit vers MS1 : [B6-securite.txt](../../docs/verification/integration/B6-securite.txt), [B6-circuits.txt](../../docs/verification/integration/B6-circuits.txt)
- Donneur inéligible ou désactivé : [B7a-gateway.txt](../../docs/verification/integration/B7a-gateway.txt)
- Résultats des tests : [docs/verification/integration/](../../docs/verification/integration/)
