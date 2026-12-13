# Contrat — <service-name> (<MSx> · <Nom>)

> **Statut : brouillon | relu | validé** (garder une seule valeur)
> Responsable : <nom> · Port : <port> · Base : <base> · Nom Eureka : <NOM-EUREKA>
> Version : 1.0 — <date>

Mode d'emploi : copier ce fichier en `docs/contracts/<service>.md`, remplacer chaque `<...>` et chaque exemple (ici tirés de MS4 Stock) par ceux du service. On code contre le contrat validé ; toute modification passe par une nouvelle ligne dans l'historique (§11) et est annoncée aux services voisins.

---

## 1. Rôle et limites

**Fait** : <2–3 phrases reprises de la fiche de conception>.
**Ne fait pas** : <ce qui appartient à un autre service>.

> Exemple : « Inventaire des produits qualifiés par centre, péremption, commandes des hôpitaux, réservation et délivrance. Ne gère ni les patients ni les transfusions (MS5). »

## 2. Entités

Une table par entité. Les données d'un autre service sont référencées par identifiant uniquement (pas de `@ManyToOne` inter-services).

### `<Entity>`

| Champ | Type | Contraintes | Remarque |
|---|---|---|---|
| `id` | `Long` | PK, généré | |
| `code` | `String` | unique, non nul, format `DL-AAAA-NNNNNN` | code de poche |
| `bloodGroup` | `BloodGroup` | non nul | enum commune du guide §6.2 |
| `status` | `UnitStatus` | non nul | `AVAILABLE`, `RESERVED`, … |
| `hospitalId` | `Long` | non nul | référence MS5, sans jointure |
| `version` | `Long` | `@Version` | verrou optimiste |

## 3. DTO

Records Java. Une entité n'est jamais exposée.

### `Create<Entity>Request`

```java
public record CreateOrderRequest(@NotNull BloodGroup bloodGroup, @NotNull ProductType productType,
                                 @Min(1) @Max(50) int quantity, @NotNull Urgency urgency) {}
```

```json
{ "bloodGroup": "O_NEG", "productType": "RED_CELLS", "quantity": 2, "urgency": "HIGH" }
```

### `<Entity>Response`

```java
public record OrderResponse(Long id, Long hospitalId, BloodGroup bloodGroup, ProductType productType,
                            int quantity, Urgency urgency, OrderStatus status, Instant createdAt) {}
```

```json
{ "id": 12, "hospitalId": 1, "bloodGroup": "O_NEG", "productType": "RED_CELLS", "quantity": 2,
  "urgency": "HIGH", "status": "PENDING", "createdAt": "2026-12-08T09:15:00Z" }
```

## 4. Endpoints

Base : `http://localhost:8090/api/v1` (via la Gateway). Erreurs au format Problem Details (guide §9).

| Méthode | URI | Rôles | Contrôle de propriété | Codes | Corps (requête → réponse) |
|---|---|---|---|---|---|
| POST | `/orders` | HOSPITAL | `hospitalId` = claim `hospital_id` | 201, 400, 401, 403, 409, 503 | `CreateOrderRequest` → `OrderResponse` + `Location` |
| GET | `/orders/{id}` | HOSPITAL, STOCK_MANAGER, interne | un HOSPITAL ne lit que les commandes de son `hospital_id` | 200, 401, 403, 404 | — → `OrderResponse` |

## 5. Règles métier → code d'erreur stable

| Règle | HTTP | `code` |
|---|---|---|
| Créneau complet | 409 | `SLOT_FULL` |
| Stock insuffisant pour la commande | 409 | `INSUFFICIENT_STOCK` |
| Transition de statut interdite | 409 | `INVALID_STATUS_TRANSITION` |
| Ressource d'un autre utilisateur | 403 | `FORBIDDEN` |

## 6. Événements produits

Enveloppe commune : voir [events.md](events.md). Publication **après commit**.

| Clé de routage | Moment de publication | Consommateurs |
|---|---|---|
| `order.delivered` | après le passage de la commande au statut `DELIVERED` | MS6 |

Payload :

```json
{ "orderId": 12, "hospitalId": 1, "centerId": 1, "deliveredAt": "2026-12-08T14:00:00Z", "unitCodes": ["DL-2026-000042"] }
```

## 7. Événements consommés

| File | Événement | Effet | Idempotence |
|---|---|---|---|
| `stock-service.bag.qualified` | `bag.qualified` (MS3) | crée l'unité `AVAILABLE` avec sa date de péremption | `eventId` dans `processed_events`, même transaction ; unité déjà présente → ignorée |

## 8. Appels Feign

| Service appelé (nom Eureka) | Endpoint | Pourquoi | Repli |
|---|---|---|---|
| `transfusion-service` | `GET /api/v1/hospitals/{id}` | vérifier l'hôpital avant d'accepter une commande | commande refusée, 503 `REMOTE_UNAVAILABLE` |

## 9. Paramètres Config Server

Fichier `config-repo/<service>.properties`, lus avec `@ConfigurationProperties`.

| Propriété | Valeur par défaut | Rôle |
|---|---|---|
| `damlink.<module>.critical-threshold.O_NEG` | `10` | seuil critique de stock pour O- |

## 10. Données de démonstration

Voir [demo-data.md](demo-data.md). Déclarer ici ce que le `DataInitializer` (profil `dev`) insère, avec les identifiants alignés sur demo-data.md.

## 11. Historique des versions

| Date | Version | Auteur | Changement |
|---|---|---|---|
| <AAAA-MM-JJ> | 1.0 | <nom> | création du contrat |
