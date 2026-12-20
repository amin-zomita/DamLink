# MS3 · Laboratoire — lab-service

Responsable : Mohamed Nasri · Port : 8083 · Base : H2 fichier `./data/lab-service` · Nom Eureka : LAB-SERVICE

Contrat (fait foi) : [docs/contracts/lab-service.md](../../docs/contracts/lab-service.md).

## Rôle
Enregistre les résultats des tests de chaque poche (VIH, VHB, VHC, syphilis, hémoglobine, groupe confirmé) et la décision du laboratoire : poche qualifiée, ou rejetée avec un motif et une catégorie.

Ne fait pas : il ne stocke pas les poches, seulement leur code (stock : MS4).

## Lancer
Prérequis : RabbitMQ, Keycloak, Eureka, Config Server. Depuis ce dossier :

```powershell
.\mvnw.cmd package
java -jar target\lab-service-1.0.0-SNAPSHOT.jar
```

**Arrêt** : Ctrl+C, puis vérifier « Graceful shutdown complete » dans le journal. Ne pas utiliser `spring-boot:run` : Ctrl+C y arrête brutalement la JVM, avec un risque de perte pour la base H2.

IntelliJ : configuration « lab-service :8083 », *Working directory* `$MODULE_WORKING_DIR$` (sinon la base est créée ailleurs).

Le profil `dev` (par défaut) insère 4 analyses de démonstration si la base est vide. Swagger UI : http://localhost:8083/swagger-ui.html (bouton **Authorize** : coller le jeton JWT).

Console H2 (profil `dev` seulement) : http://localhost:8083/h2-console
- JDBC URL : `jdbc:h2:file:./data/lab-service` (si le chemin relatif échoue, mettre le chemin absolu du fichier sans `.mv.db`)
- User : `sa`, mot de passe : vide
- Tables : `analysis`, `test_result`, `processed_events`

## API (via la Gateway : http://localhost:8090/api/v1)
401 sans jeton et 403 sans corps pour un rôle non listé, sur tous les endpoints.

| Méthode | URI | Rôles | Codes |
|---|---|---|---|
| GET | `/analyses?status=` | LAB_TECHNICIAN | 200, 400 |
| GET | `/analyses/{id}` | LAB_TECHNICIAN | 200, 400, 404 |
| POST | `/analyses` | LAB_TECHNICIAN, ADMIN | 201, 400, 409 |
| PUT | `/analyses/{id}/results` | LAB_TECHNICIAN | 200, 400, 404, 409 |
| PATCH | `/analyses/{id}/decision` | LAB_TECHNICIAN | 200, 400, 404, 409 |

## Événements
Enveloppe et payloads : [events.md](../../docs/contracts/events.md) §4.3 à §4.5 et §4.8.

| Produit / consommé | Événement | File (+ `.dlq`) | Effet |
|---|---|---|---|
| consommé | `donation.collected` (MS2) | `lab-service.donation.collected` | crée l'analyse `PENDING` ; code de poche déjà connu : ignoré (WARN) |
| consommé | `transfusion.reaction.reported` (MS5) | `lab-service.transfusion.reaction.reported` | analyse de la poche marquée à réexaminer, sans changer la décision |
| produit | `bag.qualified` | — (MS4) | décision `QUALIFIED` |
| produit | `bag.rejected` | — (MS1) | décision `REJECTED`, avec `reasonCategory` |

Publication après commit ; consommateurs idempotents (`processed_events`), 3 tentatives puis DLQ.

## Appels synchrones et repli
Aucun appel sortant : tout ce dont MS3 a besoin est dans les événements.

## Paramètres (Config Server)
`config-repo/lab-service.properties` :

| Propriété | Valeur | Rôle |
|---|---|---|
| `damlink.lab.red-cells-shelf-life-days` | 42 | péremption d'une poche qualifiée = date de prélèvement + cette durée. Doit rester égal à `damlink.stock.shelf-life-days.RED_CELLS` (MS4) |

## Règles métier et tests associés
`.\mvnw.cmd clean test`, sans aucun autre composant démarré (H2 en mémoire, RabbitMQ et Keycloak simulés).

| Règle | Code | Tests |
|---|---|---|
| Pas de décision sans résultats | 409 `RESULTS_MISSING` | `AnalysisServiceTest`, `AnalysisControllerTest` |
| Analyse décidée non modifiable | 409 `ANALYSIS_ALREADY_DECIDED` | `AnalysisServiceTest`, `AnalysisControllerTest` |
| Test positif : pas de qualification | 409 `POSITIVE_RESULT` | `AnalysisServiceTest` |
| Test positif : pas de rejet `TECHNICAL` | 409 `MEDICAL_REASON_REQUIRED` | `AnalysisServiceTest` |
| Pas de qualification sans date de prélèvement | 409 `COLLECTED_AT_MISSING` | `AnalysisServiceTest` |
| Une analyse par poche | 409 `BAG_ALREADY_ANALYSED` | `AnalysisServiceTest`, `AnalysisControllerTest` |
| Motif obligatoire pour un rejet | 400 `VALIDATION_ERROR` | `AnalysisControllerTest` |
| Péremption calculée sur la date de Tunis | — | `AnalysisServiceTest` |
| Payload de `bag.qualified` lisible par MS4 | — | `BagQualifiedContractTest` |
| Idempotence des consommateurs, champ obligatoire absent → DLQ | — | `ConsumerIdempotenceTest` |
| Publication après commit seulement | — | `EventMessagingTest` |
| 401, 403 et accès autorisé par endpoint | — | `AnalysisControllerSecurityTest` |
| Actuator et console H2 | — | `ActuatorSecurityTest`, `H2ConsoleSecurityTest`, `H2ConsoleDisabledTest` |

Autres codes : `NOT_FOUND` (404), `CONCURRENT_UPDATE` (409), `MALFORMED_JSON` (400).

## Choix techniques et limites
- Verrou optimiste (`@Version`) sur `Analysis`.
- Catégorie de rejet absente : `MEDICAL`, par prudence (MS1 ajourne alors le donneur).
- `bag.qualified` annonce toujours `RED_CELLS` en v1, sans centre de stockage : MS4 applique son centre par défaut.
- Console H2 : `PathRequest.toH2Console()` dans `H2ConsoleSecurityConfig`, car un `securityMatcher` par chemin ne reconnaît pas ce servlet.
- Les analyses de démonstration portent les `donationId` 1 à 4, comme les premiers dons réels de MS2 : traçabilité ambiguë en démonstration.
- Pas d'Outbox : si RabbitMQ est arrêté au moment de la décision, l'événement `bag.*` est journalisé en erreur et perdu.

## Vérifications
- Chaîne prélèvement → analyse → stock : [B5-chaine-poche.txt](../../docs/verification/integration/B5-chaine-poche.txt)
- `bag.rejected` consommé par MS1 : [B4-evenements-donneur.txt](../../docs/verification/integration/B4-evenements-donneur.txt)
- Sécurité : [B6-securite.txt](../../docs/verification/integration/B6-securite.txt)
- `reasonCategory` et Actuator : [B7a-gateway.txt](../../docs/verification/integration/B7a-gateway.txt)
- Résultats des tests : [docs/verification/integration/](../../docs/verification/integration/)
