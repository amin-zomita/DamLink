# MS4 · Stock — stock-service

Responsable : Amin · Port : 8084 · Base : MySQL `damlink_stock` (XAMPP) · Nom Eureka : STOCK-SERVICE
Contrat : [docs/contracts/stock-service.md](../../docs/contracts/stock-service.md) (fait foi).

## Rôle
Inventaire des produits sanguins qualifiés par centre de stockage, contrôle des péremptions, commandes des hôpitaux, réservation FEFO tout ou rien, délivrance, quarantaine et destruction, journal des mouvements, détection du stock critique.
Ne fait pas : patients, compatibilité receveur, transfusions (MS5) ; analyses (MS3) ; recherche de donneurs (MS7). Aucune substitution de groupe sanguin.

## Lancer
Prérequis : MySQL (XAMPP, `root` sans mot de passe), RabbitMQ, Keycloak, Eureka, Config Server.
`.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"` depuis ce dossier, ou configuration IntelliJ partagée « stock-service :8084 » (`.run/`, profil `dev`).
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
| PATCH | `/orders/{id}/status` | STOCK_MANAGER ; HOSPITAL (propriétaire, `CANCELLED`) | 200, 400, 401, 403, 404, 409 |
| GET | `/centers` | tout utilisateur authentifié | 200, 401 |

Erreurs : Problem Details avec `code` stable (contrat §5) : `INSUFFICIENT_STOCK`, `UNIT_NOT_DELIVERABLE`, `UNIT_ALREADY_RESERVED`, `CONCURRENT_UPDATE`, `INVALID_STATUS_TRANSITION`, `UNIT_EXPIRED`, `HOSPITAL_CLAIM_MISSING`, `FORBIDDEN`, `NOT_FOUND`, `VALIDATION_ERROR`, `MALFORMED_JSON`, `REMOTE_UNAVAILABLE`.

## Événements
| Produit / consommé | Événement | File | Effet |
|---|---|---|---|
| produit (S-2) | `stock.level.critical` | — | franchissement vers le bas du seuil d'un groupe dans un centre ; en S-1, point d'extension `StockLevelNotifier` (log WARN) |
| consommé (S-2) | `bag.qualified` | `stock-service.bag.qualified` (+ `.dlq`) | entrée en stock : `UnitService.addQualifiedUnit(...)` est prête |
| consommé (S-2) | `transfusion.recorded` | `stock-service.transfusion.recorded` (+ `.dlq`) | unité `DELIVERED -> TRANSFUSED` |

## Appels synchrones et repli
`transfusion-service` `GET /api/v1/hospitals/{id}` à la création d'une commande (contrat §8), hors transaction. Interrupteur `damlink.stock.hospital-verification.enabled=false` tant que MS5 n'existe pas : commande acceptée avec un WARN. À `true` avant le branchement du client Feign (S-2), la commande est refusée (503 `REMOTE_UNAVAILABLE`).

## Paramètres (Config Server)
`config-repo/stock-service.properties`, lus par `config/StockProperties` (`@ConfigurationProperties("damlink.stock")`, `@Validated`, valeurs par défaut du contrat si le Config Server est absent) :
`critical-threshold.<GROUPE>`, `expiry-check-cron` (`0 0 * * * *`), `default-center-id` (1), `shelf-life-days.<TYPE>` (42 / 365 / 5), `hospital-verification.enabled` (false).
`damlink.stock.scheduling.enabled` (défaut `true`) active la tâche de péremption ; `false` dans le profil de test.

## Règles métier et tests associés
`.\mvnw.cmd clean test` : 134 tests, sans aucun autre composant démarré (H2 en mémoire, Keycloak et RabbitMQ simulés).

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
