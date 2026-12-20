# Infrastructure DamLink v1

> Version 1.1 — 18/12/2026 (lot B7b) — coordinateur infrastructure : Amin. Version 1.0 : infra-v1, 09/12/2026.
> Changements de la 1.1 : 6 microservices (MS6 retiré le 09/12), MS7 sans PostGIS, 403 de rôle sans corps, relais des 4xx, accès à l'Actuator.
> Détail des règles : [guide de développement](../../GUIDE-DEVELOPPEMENT.md) (§2, §7, §10, §11, §12, §19). Fiches fonctionnelles : [conception v2](conception-v2.md).

## Schéma

```mermaid
flowchart LR
    subgraph Clients
        NG["Front Angular (non développé)<br/>damlink-web :4200"]
        PM["Postman<br/>docs/postman/"]
    end

    GW["gateway-service :8090<br/>/api/v1/** · lb:// · JWT"]

    subgraph Services["Microservices (resource servers)"]
        MS1["MS1 donor-service :8081"]
        MS2["MS2 collection-service :8082"]
        MS3["MS3 lab-service :8083"]
        MS4["MS4 stock-service :8084"]
        MS5["MS5 transfusion-service :8085"]
        MS7["MS7 geo-service :8087"]
        TPL["template-service :8099<br/>(vérifications)"]
    end

    subgraph Bases["Une base par service"]
        H2[("H2 fichier<br/>MS1 · MS2 · MS3 · template")]
        MY[("MySQL XAMPP<br/>MS4 · MS5")]
        PG[("PostgreSQL 17<br/>cube + earthdistance<br/>MS7")]
    end

    KC["Keycloak 26 :8089<br/>realm damlink"]
    EU["Eureka :8761"]
    CS["Config Server :8888"]
    CR[/"config-repo/"/]
    RMQ{{"RabbitMQ :5672<br/>exchange damlink.events<br/>DLX damlink.events.dlx"}}

    NG -->|"Bearer JWT"| GW
    PM -->|"Bearer JWT"| GW
    NG -.->|"login PKCE"| KC
    PM -.->|"password grant"| KC

    GW -->|"lb://"| MS1 & MS2 & MS3 & MS4 & MS5 & MS7 & TPL

    GW -.->|"validation JWT"| KC
    Services -.->|"validation JWT"| KC

    GW -->|"inscription / registre"| EU
    Services -->|"inscription / registre"| EU
    CS --> EU
    Services -->|"spring.config.import"| CS
    CS --> CR

    Services <-->|"événements"| RMQ

    MS1 & MS2 & MS3 & TPL --- H2
    MS4 & MS5 --- MY
    MS7 --- PG
```

## Ports

| Composant | Port | Nom Eureka | Remarque |
|---|---|---|---|
| Front Angular `damlink-web` | 4200 | — | non développé ; port réservé (CORS de la Gateway déjà réglé) |
| `gateway-service` | 8090 | GATEWAY-SERVICE | seul point d'entrée : `http://localhost:8090/api/v1/...` |
| Keycloak 26 | 8089 | — | realm `damlink`, 7 rôles de realm, clients `damlink-web`, `damlink-postman`, `damlink-gateway` |
| `eureka-server` | 8761 | — | tableau de bord http://localhost:8761 |
| `config-server` | 8888 | CONFIG-SERVER | profil native, lit `config-repo/` |
| RabbitMQ | 5672 / 15672 | — | console http://localhost:15672 (guest/guest en local) |
| MS1 `donor-service` | 8081 | DONOR-SERVICE | H2 fichier |
| MS2 `collection-service` | 8082 | COLLECTION-SERVICE | H2 fichier |
| MS3 `lab-service` | 8083 | LAB-SERVICE | H2 fichier |
| MS4 `stock-service` | 8084 | STOCK-SERVICE | MySQL `damlink_stock` |
| MS5 `transfusion-service` | 8085 | TRANSFUSION-SERVICE | MySQL `damlink_transfusion` |
| MS7 `geo-service` | 8087 | GEO-SERVICE | PostgreSQL 17 `damlink_geo` + extensions `cube` / `earthdistance` |
| `template-service` | 8099 | TEMPLATE-SERVICE | modèle, lancé seulement pour les vérifications |

Le port 8086 (MS6, retiré du périmètre) n'est pas réattribué.

## Routage de la Gateway

7 routes : les 6 services et le modèle.

| Route (service) | Cible | Préfixes |
|---|---|---|
| `donor-service` (MS1) | `lb://donor-service` | `/api/v1/donors/**` |
| `collection-service` (MS2) | `lb://collection-service` | `/api/v1/campaigns/**`, `/api/v1/sites/**`, `/api/v1/slots/**`, `/api/v1/appointments/**`, `/api/v1/donations/**` |
| `lab-service` (MS3) | `lb://lab-service` | `/api/v1/analyses/**` |
| `stock-service` (MS4) | `lb://stock-service` | `/api/v1/units/**`, `/api/v1/orders/**`, `/api/v1/centers/**` |
| `transfusion-service` (MS5) | `lb://transfusion-service` | `/api/v1/hospitals/**`, `/api/v1/patients/**`, `/api/v1/transfusions/**` (dont `/transfusions/units/{code}/trace`) |
| `geo-service` (MS7) | `lb://geo-service` | `/api/v1/geo/**` |
| `template-service` | `lb://template-service` | `/api/v1/template/**` (vérifications) |

Un préfixe appartient à un seul service : un service n'expose aucun endpoint sous le préfixe d'un autre.

## Parcours d'une requête

1. **Jeton.** Le front (non développé) obtiendra un jeton auprès de Keycloak (client public `damlink-web`, Standard flow + PKCE) ; Postman utilise le password grant du client `damlink-postman`. Le jeton porte `sub`, `preferred_username`, les rôles de realm (`realm_access.roles`) et, pour les hôpitaux, `hospital_id`.
2. **Gateway.** La requête arrive sur `http://localhost:8090/api/v1/...` avec `Authorization: Bearer <jeton>`. La Gateway valide la signature et l'émetteur (`issuer-uri` du realm `damlink`) : sans jeton valide, **401**. Elle n'applique aucune règle de rôle sur l'API ; seul son Actuator est filtré (voir plus bas).
3. **Routage `lb://`.** Le préfixe (`/api/v1/units/**`, …) désigne une route `lb://<service>` ; le LoadBalancer choisit une instance dans le registre Eureka. Aucune instance inscrite → **503**. Le chemin n'est pas réécrit et l'en-tête `Authorization` est transmis tel quel. En développement, un service démarré devient routable en quelques secondes (délais réduits, guide §7.3).
4. **Service.** Le service revalide le jeton (resource server), convertit les rôles de realm (`KeycloakRealmRoleConverter`), applique `@PreAuthorize` (**403 sans corps** si le rôle ne convient pas, réponse de Spring Security) puis les contrôles de propriété (`sub`, `hospital_id`) dans la couche service (**403** Problem Details, `code` `FORBIDDEN` ; `DONOR_NOT_OWNED` dans MS1). Les erreurs métier sortent au format Problem Details avec un `code` stable.
5. **Feign.** Si le service doit appeler un autre service pour continuer, il passe par OpenFeign avec le **nom Eureka** de la cible, en **relayant le jeton** de l'utilisateur (intercepteur), sous Resilience4j (circuit breaker, délai, repli défini). Trois appels existent : MS2 → MS1, MS5 → MS4 et MS4 → MS5 (ce dernier désactivé par défaut, `damlink.stock.hospital-verification.enabled=false`). **Toute réponse 4xx de l'appelé est une réponse, pas une panne** : le repli la relaie ou la traduit en erreur métier 4xx, jamais en 503. Les 400, 401, 403, 404 et 409 ne comptent pas comme des échecs du circuit (`ignore-exceptions`). Seuls une panne, un délai dépassé, une erreur 5xx ou un circuit ouvert déclenchent le repli de panne : 503 dans MS4 et MS5, rendez-vous `PENDING_VERIFICATION` dans MS2.
6. **Événements.** Ce qui est la conséquence d'un fait accompli part en événement sur `damlink.events` (après commit) ; chaque consommateur a sa file, idempotente (`processed_events`), avec 3 tentatives puis DLQ via `damlink.events.dlx`. Un consommateur n'appelle jamais un autre service.

8 événements et 10 files : [events.md](../contracts/events.md) §3.

## Accès à l'Actuator

Mêmes règles dans la Gateway, les 6 services et le modèle.

| Endpoint | Accès |
|---|---|
| `/actuator/health`, `/actuator/info` | public |
| tout autre `/actuator/**` : `metrics` partout, `gateway/routes` sur la Gateway | rôle `ADMIN` (401 sans jeton, 403 avec un autre rôle) |

La Gateway ne route pas l'Actuator des services : on l'interroge directement sur le port de chaque service.

## Paramètres

- Communs (Eureka, Actuator, issuer Keycloak, RabbitMQ, Feign, Resilience4j) : `config-repo/application.properties`.
- Métier : `config-repo/<service>.properties`, préfixe `damlink.<module>.*`.
- La Gateway n'importe pas le Config Server : sa configuration est dans son propre `application.properties`.

## Vérifications

Preuves I-0 à I-5 : [docs/verification/infrastructure/](../verification/infrastructure/README.md) (relevées avant le retrait de MS6, d'où 8 routes). Preuves d'intégration B1 à B7b : [docs/verification/integration/](../verification/integration/). Collection Postman : [docs/postman/infrastructure.postman_collection.json](../postman/infrastructure.postman_collection.json).
