# MS5 · Transfusion — transfusion-service

Responsable : Anis Bouattay · Port : 8085 · Base : MySQL `damlink_transfusion` (XAMPP) · Nom Eureka : TRANSFUSION-SERVICE

Contrat (fait foi) : [docs/contracts/transfusion-service.md](../../docs/contracts/transfusion-service.md).

## Rôle
Gère les hôpitaux, les patients anonymisés, les transfusions et les réactions indésirables, et donne la trace d'une unité jusqu'au patient. Il contrôle la compatibilité des groupes avant toute transfusion.

Ne fait pas : inventaire, commandes et délivrance (MS4) ; il ne connaît pas le donneur.

## Lancer
Prérequis : MySQL, RabbitMQ, Keycloak, Eureka, Config Server ; MS4 pour enregistrer une transfusion. Depuis ce dossier :

```powershell
.\mvnw.cmd spring-boot:run
```

ou `.\mvnw.cmd package` puis `java -jar target\transfusion-service-1.0.0-SNAPSHOT.jar`. Arrêt : Ctrl+C. IntelliJ : configuration « transfusion-service :8085 », *Working directory* `$MODULE_WORKING_DIR$`.

- La base est créée au premier démarrage (`localhost:3306`, utilisateur `root`, sans mot de passe). Pour d'autres valeurs, définir les variables d'environnement `DAMLINK_DB_URL`, `DAMLINK_DB_USERNAME` et `DAMLINK_DB_PASSWORD`, jamais dans un fichier suivi.
- Si la table est vide, deux hôpitaux de démonstration sont créés : 1 « CHU démo Tunis » et 2 « Hôpital démo Sfax », alignés sur le claim `hospital_id` de `hospital1` et `hospital2`.
- Swagger UI : http://localhost:8085/swagger-ui.html.

## API (via la Gateway : http://localhost:8090/api/v1)
401 sans jeton et 403 sans corps pour un rôle non listé, sur tous les endpoints.

| Méthode | URI | Rôles | Codes |
|---|---|---|---|
| POST | `/hospitals` | ADMIN | 201, 400, 409 |
| GET | `/hospitals/{id}` | HOSPITAL (le sien), STOCK_MANAGER, ADMIN | 200, 403, 404 |
| POST | `/patients` | HOSPITAL | 201, 400, 403, 409 |
| GET | `/patients/{id}/transfusions` | HOSPITAL (ses patients) | 200, 403, 404 |
| POST | `/transfusions` | HOSPITAL (ses patients) | 201, 400, 403, 404, 409, 503 |
| POST | `/transfusions/{id}/reactions` | HOSPITAL (ses transfusions) | 201, 400, 403, 404 |
| GET | `/transfusions/units/{code}/trace` | ADMIN, QUALITY_AGENT | 200, 404 |

Codes d'erreur : `HOSPITAL_ALREADY_EXISTS`, `HOSPITAL_NOT_FOUND`, `PATIENT_CODE_EXISTS`, `UNIQUE_CONSTRAINT_VIOLATION`, `PATIENT_NOT_FOUND`, `TRANSFUSION_NOT_FOUND`, `UNIT_NOT_FOUND`, `UNIT_NOT_AVAILABLE_FOR_HOSPITAL`, `UNIT_EXPIRED`, `INCOMPATIBLE_BLOOD_GROUP`, `UNIT_ALREADY_TRANSFUSED`, `UNIT_TRACE_NOT_FOUND`, `REMOTE_ACCESS_DENIED`, `REMOTE_REQUEST_REJECTED`, `STOCK_SERVICE_UNAVAILABLE`, `FORBIDDEN`, `HOSPITAL_CLAIM_MISSING`, `VALIDATION_ERROR`, `MALFORMED_JSON`.

## Événements
Enveloppe et payloads : [events.md](../../docs/contracts/events.md) §4.7 et §4.8.

| Produit / consommé | Événement | File | Effet |
|---|---|---|---|
| produit | `transfusion.recorded` | — (consommé par MS4) | l'unité passe à `TRANSFUSED` dans le stock |
| produit | `transfusion.reaction.reported` | — (consommé par MS3) | l'analyse de la poche est marquée à réexaminer |

Publication après commit. Aucun événement consommé.

## Appels synchrones et repli
`POST /transfusions` appelle MS4 `GET /api/v1/units/{code}` (Feign par nom Eureka, jeton de l'hôpital relayé, un circuit breaker).

| Réponse de MS4 | Résultat |
|---|---|
| 200 | contrôles métier, puis transfusion enregistrée |
| 404 | 404 `UNIT_NOT_FOUND` |
| 401, 403 | même statut, `REMOTE_ACCESS_DENIED` |
| autre 4xx | même statut et `code` de MS4, jamais 503 |
| panne, délai dépassé, 5xx, circuit ouvert | 503 `STOCK_SERVICE_UNAVAILABLE`, transfusion non enregistrée |

MS4 peut appeler `GET /hospitals/{id}` à la création d'une commande (interrupteur désactivé par défaut côté MS4).

## Paramètres (Config Server)
Aucun paramètre `damlink.transfusion.*`. Les réglages communs (Eureka, RabbitMQ, Feign, Resilience4j) viennent de `config-repo/application.properties`.

## Règles métier et tests associés
`.\mvnw.cmd clean test`, sans aucun autre composant démarré (H2 en mémoire, MS4 simulé).

| Règle | Tests |
|---|---|
| Compatibilité ABO / Rhésus | `BloodGroupTest`, `TransfusionServiceTest` |
| Unité délivrée à cet hôpital, non périmée | `TransfusionServiceTest`, `StockClientIntegrationTest` |
| Une unité n'est transfusée qu'une fois (sans appel à MS4) | `TransfusionServiceTest` |
| Propriété : un hôpital n'accède qu'à ses patients et transfusions | `PatientControllerSecurityTest`, `TransfusionControllerSecurityTest`, `HospitalControllerTest` |
| Relais du jeton et des 4xx, 503 en cas de panne, circuit non ouvert par des refus | `StockClientIntegrationTest` |
| Trace d'une unité | `UnitTraceControllerTest` |
| Dates ISO dans les événements, publication après commit | `StockClientIntegrationTest` |
| Erreurs 400, claim `hospital_id` absent, 403 sans corps | `ErrorFormatTest` |
| Contrainte de la base violée : 409 (doublon) ou 400 (valeur trop longue), jamais 500 | `DataIntegrityTest` |
| 401, 403 et accès autorisé par endpoint | `HospitalControllerSecurityTest`, `PatientControllerSecurityTest`, `TransfusionControllerSecurityTest` |
| Actuator | `ActuatorSecurityTest` |

## Choix techniques et limites
- L'hôpital vient toujours du claim `hospital_id` du jeton, jamais d'un paramètre.
- Patients anonymisés : seuls un code, le groupe sanguin et l'année de naissance sont enregistrés.
- La trace est sous `/transfusions/units/...`, car le préfixe `/units/**` appartient à MS4 dans la Gateway.
- `ddl-auto=update` : pratique en développement, à remplacer par des migrations en production.
- Après une réaction, MS1 n'est pas prévenu : l'ajournement du donneur est saisi par un agent.
- Pas d'Outbox : si RabbitMQ est arrêté au moment de la publication, l'événement est journalisé en erreur et perdu ; la transfusion reste enregistrée.

## Vérifications
- Transfusion avec MS4 et événements : [B2-transfusion-stock.txt](../../docs/verification/integration/B2-transfusion-stock.txt), [B2-rabbitmq.txt](../../docs/verification/integration/B2-rabbitmq.txt)
- Trace via la Gateway : [B3-routage.txt](../../docs/verification/integration/B3-routage.txt)
- Sécurité et circuit vers MS4 : [B6-securite.txt](../../docs/verification/integration/B6-securite.txt), [B6-circuits.txt](../../docs/verification/integration/B6-circuits.txt)
- Relais des 400 et 409, erreurs, Actuator : [B7a-gateway.txt](../../docs/verification/integration/B7a-gateway.txt)
- Résultats des tests : [docs/verification/integration/](../../docs/verification/integration/)
