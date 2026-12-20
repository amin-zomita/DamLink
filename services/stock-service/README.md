# MS4 · Stock — stock-service

Responsable : Amin · Port : 8084 · Base : MySQL `damlink_stock` (XAMPP) · Nom Eureka : STOCK-SERVICE
Contrat : [docs/contracts/stock-service.md](../../docs/contracts/stock-service.md) (fait foi).

## Rôle
Inventaire des produits sanguins qualifiés par centre de stockage, contrôle des péremptions, commandes des hôpitaux, réservation FEFO tout ou rien, délivrance, quarantaine et destruction, journal des mouvements, détection du stock critique.
Ne fait pas : patients, compatibilité receveur, transfusions (MS5) ; analyses (MS3) ; recherche de donneurs (MS7). Aucune substitution de groupe sanguin.

## Lancer
Prérequis : MySQL (XAMPP, `root` sans mot de passe), RabbitMQ, Keycloak, Eureka, Config Server.
`.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"` depuis ce dossier, ou configuration IntelliJ partagée « stock-service :8084 » (`.run/`, profil `dev`).
Arrêt : Ctrl+C dans la fenêtre, ou Stop dans IntelliJ.
La base `damlink_stock` est créée au premier démarrage (`createDatabaseIfNotExist=true`, `ddl-auto=update`). Le profil `dev` (profil par défaut) insère les données de démonstration du contrat §10 si `storage_center` est vide.
Swagger UI : http://localhost:8084/swagger-ui.html (bouton **Authorize** : jeton `damlink-postman`, voir [keycloak/README.md](../../keycloak/README.md)).

## API (via la Gateway : http://localhost:8090/api/v1)
| Méthode | URI | Rôles | Codes |
|---|---|---|---|
| GET | `/units?bloodGroup=&status=&productType=&centerId=` | STOCK_MANAGER | 200 (page, tri `expiryDate,asc`), 400, 401, 403 |
| GET | `/units/summary?centerId=` | STOCK_MANAGER | 200, 401, 403, 404 |
| GET | `/units/{code}` | STOCK_MANAGER ; HOSPITAL (unité qui lui a été délivrée) | 200, 401, 403, 404 |
| GET | `/units/{code}/movements` | STOCK_MANAGER | 200, 401, 403, 404 |
| PATCH | `/units/{code}/status` | STOCK_MANAGER | 200, 400, 401, 403, 404, 409 |
| POST | `/orders` | HOSPITAL | 201 + `Location`, 400, 401, 403, 409, 503 |
| GET | `/orders?status=&hospitalId=&bloodGroup=&urgency=` | HOSPITAL (les siennes), STOCK_MANAGER | 200 (page, tri `createdAt,desc`), 401, 403 |
| GET | `/orders/{id}` | HOSPITAL (propriétaire), STOCK_MANAGER | 200, 401, 403, 404 |
| PATCH | `/orders/{id}/status` | STOCK_MANAGER (vers `CANCELLED` : 409 `INVALID_STATUS_TRANSITION`) ; HOSPITAL (propriétaire, `CANCELLED` seulement, sinon 403) | 200, 400, 401, 403, 404, 409 |
| GET | `/centers` | tout utilisateur authentifié | 200, 401 |

Erreurs : Problem Details avec `code` stable (contrat §5) : `INSUFFICIENT_STOCK`, `UNIT_NOT_DELIVERABLE`, `UNIT_ALREADY_RESERVED`, `CONCURRENT_UPDATE`, `INVALID_STATUS_TRANSITION`, `UNIT_EXPIRED`, `HOSPITAL_NOT_FOUND`, `HOSPITAL_INACTIVE`, `HOSPITAL_CLAIM_MISSING`, `FORBIDDEN`, `NOT_FOUND`, `VALIDATION_ERROR`, `MALFORMED_JSON`, `REMOTE_ACCESS_DENIED`, `REMOTE_REQUEST_REJECTED`, `REMOTE_UNAVAILABLE`. Un refus de rôle donne un 403 sans corps ; un refus de propriété, un 403 `FORBIDDEN`.

## Événements
Enveloppe commune (`messaging/event/EventEnvelope`), exchange topic `damlink.events`, JSON. Payloads : `messaging/event/` (`BagQualifiedPayload`, `TransfusionRecordedPayload`, `StockLevelCriticalPayload`), types dans `EventTypes`, `source` = `stock-service`.

| Produit / consommé | Événement | File | Effet |
|---|---|---|---|
| produit | `stock.level.critical` | — (consommé par MS7 `geo-service.stock.level.critical`) | franchissement vers le bas du seuil d'un groupe dans un centre : `EventStockLevelNotifier` → `EventPublisher` → `RabbitEventRelay` **après commit** ; une seule publication jusqu'au réarmement ; `occurredAt` = `detectedAt` ; payload de 8 champs (contrat §6) |
| consommé | `bag.qualified` (MS3) | `stock-service.bag.qualified` (+ `.dlq`) | `BagQualifiedConsumer` : unité `AVAILABLE` + mouvement `ENTRY` (acteur `event:bag.qualified`), défauts `RED_CELLS` / péremption = date de collecte (Tunis) + `shelf-life-days` / centre par défaut, puis niveau réévalué (réarmement). `bagCode` connu → WARN, `eventId` enregistré. Payload incomplet, centre inconnu ou inactif → `AmqpRejectAndDontRequeueException` → DLQ |
| consommé | `transfusion.recorded` (MS5) | `stock-service.transfusion.recorded` (+ `.dlq`) | `TransfusionRecordedConsumer` : `DELIVERED → TRANSFUSED` + mouvement `TRANSFUSION` (acteur `event:transfusion.recorded`). Déjà `TRANSFUSED` → sans effet. Unité inconnue, autre hôpital que `deliveredToHospitalId`, autre statut, payload incomplet → DLQ avec message explicite |

- Files durables, `x-dead-letter-exchange=damlink.events.dlx`, `x-dead-letter-routing-key=<file>.dlq` ; 3 tentatives (attentes de 1 s puis 2 s) puis DLQ : réglage `spring.rabbitmq.listener.simple.retry.*` et `default-requeue-rejected=false` de `config-repo/application.properties`. Un JSON illisible part aussi en DLQ.
- Idempotence : `processed_events` écrit dans la **même transaction** que l'effet ; un `eventId` déjà vu est ignoré (DEBUG).
- Aucun appel à un autre service dans un consommateur (règle d'or 5).
- Exemples à `eventId` fixes : [`docs/verification/stock-service/messages/`](../../docs/verification/stock-service/messages/) (`bag-qualified.json`, `transfusion-recorded.json`, `invalid.json`), à publier par l'API HTTP RabbitMQ (`POST /api/exchanges/%2F/damlink.events/publish`, `content_type` `application/json`).
- Payloads produits par MS3 (lot B5) et MS5 (lot B2), conformes à ceux attendus ici : [events.md](../../docs/contracts/events.md) §4.4 et §4.7.

## Appels synchrones et repli
`transfusion-service` `GET /api/v1/hospitals/{id}` à la création d'une commande (contrat §8), hors transaction : `HospitalVerifier` → `TransfusionClient` (Feign, jeton relayé, circuit breaker). L'appel dépend de l'interrupteur `damlink.stock.hospital-verification.enabled` :
- `true` (valeur de `config-repo` depuis le lot B8) : la commande dépend de la réponse de MS5 ;
- `false` (valeur par défaut du code, sans Config Server) : aucun appel, commande acceptée avec un WARN.

| Réponse de MS5 | Résultat |
|---|---|
| hôpital actif | commande créée |
| hôpital inactif | 409 `HOSPITAL_INACTIVE` |
| 404 | 409 `HOSPITAL_NOT_FOUND` |
| 401, 403 | même statut, `REMOTE_ACCESS_DENIED` |
| autre 4xx | même statut et `code` de MS5, jamais 503 |
| panne, délai dépassé, 5xx, circuit ouvert | 503 `REMOTE_UNAVAILABLE`, commande refusée |

## Paramètres (Config Server)
`config-repo/stock-service.properties`, lus par `config/StockProperties` (`@ConfigurationProperties("damlink.stock")`, `@Validated`, valeurs par défaut du contrat si le Config Server est absent) :
`critical-threshold.<GROUPE>`, `expiry-check-cron` (`0 0 * * * *`), `default-center-id` (1), `shelf-life-days.<TYPE>` (42 / 365 / 5), `hospital-verification.enabled` (`true` dans `config-repo`, `false` par défaut dans le code).
`damlink.stock.scheduling.enabled` (défaut `true`) active la tâche de péremption ; `false` dans le profil de test.

## Règles métier et tests associés
`.\mvnw.cmd clean test`, sans aucun autre composant démarré (H2 en mémoire, Keycloak et RabbitMQ simulés).

| Règle | Tests |
|---|---|
| Automates unités / commandes (contrat §1.2, §1.3) | `UnitStatusPolicyTest`, `OrderStatusPolicyTest` |
| Création : claim `hospital_id` et `sub`, stock insuffisant, centre inconnu, claim absent, vérification MS5 | `OrderServiceTest$Create`, `OrderControllerTest` |
| Réservation FEFO tout ou rien | `OrderServiceTest$Reserve`, `RepositoryTest.fefo_...`, `OrderControllerTest.lifecycle_...` |
| Délivrance bloquée (périmée, quarantaine) | `OrderServiceTest$Deliver` |
| Annulation, rejet, retour en préparation, motif obligatoire, propriété | `OrderServiceTest$CancelRejectRelease`, `OrderControllerTest` |
| Quarantaine, levée (AVAILABLE ou RESERVED), `UNIT_EXPIRED`, destruction | `UnitServiceTest$Quarantine`, `$LiftQuarantine`, `$Destroy` |
| Péremption (date de Tunis) | `UnitServiceTest$Expiry`, `StockClockTest`, `UnitExpiryJobTest` |
| Seuil : une seule notification, réarmement, état initial muet | `StockLevelMonitorTest` |
| Journal des mouvements | `MovementRecorderTest`, `UnitControllerTest.quarantine_thenMovements_...` |
| Sécurité : 401 / 403 / 200 par endpoint, propriété `hospital_id` (claim nombre et chaîne), `HOSPITAL_CLAIM_MISSING`, HOSPITAL limité à `CANCELLED`, STOCK_MANAGER vers `CANCELLED` → 409 | `UnitControllerTest`, `OrderControllerTest`, `CenterControllerTest` |
| Consommateurs : effet, idempotence, refus → DLQ, désérialisation sans `__TypeId__` | `BagQualifiedConsumerTest`, `TransfusionRecordedConsumerTest` |
| Producteur : `stock.level.critical` après commit, une seule fois, rien si rollback | `StockLevelCriticalPublicationTest` |
| Vérification de l'hôpital auprès de MS5 : interrupteur, relais des 4xx, 503 en cas de panne | `HospitalVerifierTest`, `TransfusionClientFallbackFactoryTest`, `TransfusionClientIntegrationTest` |
| Actuator : `health` et `info` publics, `metrics` réservé à ADMIN | `ActuatorSecurityTest` |
| Double réservation (verrou optimiste, unicité `order_line.unit_id`) | `ConcurrentReservationTest` (deux threads réels), `RepositoryTest` |

## Choix techniques et limites
- **Horloge** : bean `Clock` UTC (`ClockConfig`) ; « aujourd'hui » = date du jour à `Africa/Tunis` (`StockClock`), utilisée pour toutes les péremptions et le champ calculé `expired`.
- **Niveau de stock** = unités AVAILABLE non périmées, tous types de produit confondus (décision Q1, limite documentée au contrat §6).
- **`StockLevelMonitor.check`** est appelé dans la transaction de chaque opération qui change le nombre d'unités AVAILABLE ; `initialize()` (ApplicationReadyEvent) recalcule l'état sans notifier.
- **Création de commande** : `TransactionTemplate` plutôt que `@Transactional`, pour que l'appel MS5 se fasse hors transaction (contrat §8).
- **Concurrence** : `@Version` sur `BloodUnit` et `HospitalOrder` (409 `CONCURRENT_UPDATE`), unicité `order_line.unit_id` (409 `UNIT_ALREADY_RESERVED`) ; `saveAndFlush` pendant la réservation pour que le conflit remonte dans la requête.
- Pas de console H2 (base MySQL) : la chaîne de sécurité H2 du modèle est retirée.
- Messages de log sans accents (console Windows) ; messages d'erreur de l'API en français accentué.

## Vérifications (docs/verification/stock-service/)
`s1-tests.txt`, `s1-verifications.txt` et les extraits JSON `s1-*.json` de la phase S-1.
Phase S-2 : `s2-tests.txt`, `s2-securite.txt` (matrice endpoint × utilisateur via la Gateway), `s2-evenements.txt` (consommateurs, idempotence, DLQ, `stock.level.critical`), `s2-stock-level-critical.json`, `s2-*.json`, `s2-logs.txt`. Dossier : [docs/verification/stock-service/](../../docs/verification/stock-service/).

Intégration avec les autres services :
- MS5 (transfusion, vérification de l'hôpital) : [B2-transfusion-stock.txt](../../docs/verification/integration/B2-transfusion-stock.txt)
- MS3 (entrée en stock) : [B5-chaine-poche.txt](../../docs/verification/integration/B5-chaine-poche.txt)
- Circuits et sécurité : [B6-circuits.txt](../../docs/verification/integration/B6-circuits.txt), [B6-securite.txt](../../docs/verification/integration/B6-securite.txt)
- Résultats des tests à jour : [docs/verification/integration/](../../docs/verification/integration/)
