# DamLink : rapport complet du projet

> Mini-projet AWD MT-41 : réseau de don de sang et de gestion des poches.
> Rapport rédigé le 26/12/2026 et mis à jour le 27/12/2026 (lot D validé) sur la branche `feature/docker`, à partir des documents et du code du dépôt. Chaque affirmation renvoie à sa source ; ce qui n'est pas implémenté est signalé comme tel.
> Chef d'équipe, coordinateur de l'infrastructure et responsable de MS4 Stock : Amin.
> Aucun jeton, secret ni mot de passe dans ce document : les comptes de démonstration sont décrits dans [keycloak/README.md](../../keycloak/README.md).

## Sommaire

1. [Objectif initial et cahier des charges](#1-objectif-initial-et-cahier-des-charges)
2. [Architecture globale](#2-architecture-globale)
3. [Présentation des microservices](#3-présentation-des-microservices)
4. [Technologies et frameworks](#4-technologies-et-frameworks)
5. [Scénario métier de bout en bout](#5-scénario-métier-de-bout-en-bout)
6. [Processus d'intégration et organisation Git](#6-processus-dintégration-et-organisation-git)
7. [Implémentation Docker](#7-implémentation-docker)
8. [Résultats des tests et problèmes](#8-résultats-des-tests-et-problèmes)
9. [État actuel et recommandations](#9-état-actuel-et-recommandations)
10. [Annexe : questions probables du jury](#10-annexe--questions-probables-du-jury)

---

## 1. Objectif initial et cahier des charges

### 1.1 Le besoin

DamLink suit **le parcours d'une poche de sang, du donneur jusqu'au patient transfusé** ([README](../../README.md)). Le système doit répondre, à chaque étape, à une question métier précise ([conception, §2](../architecture/conception-v2.md)) :

| Étape | Question métier | Acteur principal |
|---|---|---|
| Donneurs | Qui est le donneur, et peut-il donner ? | Donneur |
| Collectes | Quand et où le sang est-il prélevé ? | Agent de collecte |
| Laboratoire | Le sang est-il sûr ? | Laborantin |
| Stock | Où est chaque produit, et quel hôpital l'a commandé ? | Gestionnaire de stock |
| Transfusion | Qui a reçu le produit, et cela s'est-il bien passé ? | Hôpital |
| Géo-urgence (service commun) | Quels donneurs compatibles sont proches d'une pénurie ? | Système, gestionnaire de stock |

L'histoire racontée en démonstration tient en une phrase ([DEMO-FINALE.md](../DEMO-FINALE.md)) : **un hôpital vide le stock O négatif, le système alerte le bon donneur, son don remonte le stock et la poche finit chez le patient, tracée de bout en bout.**

### 1.2 Cahier des charges technique

La stack du projet, reprise des ateliers AWD (Workshops 1 à 6) et fixée dans le [guide de développement](../../GUIDE-DEVELOPPEMENT.md) (§3) :

- Java 17 (Temurin), Spring Boot **3.5.6**, Spring Cloud **2025.0.0**, Maven wrapper ;
- un projet Maven indépendant par service, sans pom parent (guide §4) ;
- API Gateway, annuaire Eureka, Config Server, Keycloak (OpenID Connect), RabbitMQ ;
- communication synchrone par OpenFeign + Resilience4j, asynchrone par RabbitMQ ;
- bases : H2 imposée par la présentation du projet pour MS1, MS2, MS3 ; MySQL pour MS4 et MS5 et PostgreSQL pour MS7, choisis et justifiés par l'équipe (conception §7, détail au §4.7) ;
- un front Angular et un démarrage par Docker Compose étaient prévus (conception §7 et §9).

La conception a été validée en plusieurs itérations avec la professeure ([conception, §1](../architecture/conception-v2.md)) : les services « Demandes », « Notifications » et « Personnel » ont été refusés car trop légers (une simple couche devant le Stock, ou aucune donnée ni décision métier propre).

### 1.3 L'équipe et les responsabilités

Équipe de 6. Responsables confirmés le 20/12/2026 ([ETAT-PROJET, décisions](../pilotage/ETAT-PROJET.md)) :

| Microservice | Responsable |
|---|---|
| MS1 `donor-service` (Donneurs) | Ismail Hajali |
| MS2 `collection-service` (Collectes) | Nidhal Gouader |
| MS3 `lab-service` (Laboratoire) | Mohamed Nasri |
| MS4 `stock-service` (Stock) | Amin (chef d'équipe) |
| MS5 `transfusion-service` (Transfusion) | Anis Bouattay |
| MS7 `geo-service` (Géo-urgence, commun) | service commun de l'équipe ; contrat rédigé par Amin ([geo-service.md](../contracts/geo-service.md)) |
| Infrastructure (Eureka, Config Server, Gateway, realm Keycloak, RabbitMQ, modèle de service) | Amin, coordinateur (guide §2.2) |

Le sixième membre de l'équipe n'est pas nommé dans les documents du dépôt.

### 1.4 Le retrait de MS6

La conception du 08/12 comptait un service MS6 « Réclamations & Feedback » (`quality-service`, MongoDB, port 8086), issu de la fusion de deux services proposés par la professeure ([conception, annexe](../architecture/conception-v2.md)). **Il a été retiré du périmètre le 09/12/2026 par décision d'équipe** (guide v1.2). Les documents ne donnent pas d'autre motif que cette décision d'équipe. Conséquences :

- le numéro MS6 et le port 8086 ne sont pas réattribués ; Géo-urgence garde le numéro MS7 ;
- deux appels synchrones (MS6 → MS2, MS6 → MS4) et deux événements (`order.delivered`, `complaint.unit.reported`) ont disparu : il reste **3 appels synchrones et 8 événements** ;
- les restes (dossier, configuration, route Gateway) ont été supprimés au lot B7b ;
- le rôle Keycloak `QUALITY_AGENT` et l'utilisateur `quality1` sont **conservés** : ils servent à la trace d'une unité dans MS5 et au détail d'un rendez-vous dans MS2.

---

## 2. Architecture globale

### 2.1 Schéma

```mermaid
flowchart LR
    client["Client<br/>(Postman, Swagger ;<br/>front Angular non livré)"]
    kc["Keycloak 26 :8089<br/>realm damlink, 7 rôles"]
    gw["gateway-service :8090<br/>point d'entrée unique<br/>validation du JWT"]
    eureka["eureka-server :8761<br/>annuaire"]
    config["config-server :8888<br/>config-repo/ (native)"]
    rabbit{{"RabbitMQ :5672<br/>exchange topic damlink.events<br/>DLX damlink.events.dlx"}}

    client -- "1. jeton (OpenID Connect)" --> kc
    client -- "2. /api/v1/... + Bearer JWT" --> gw
    gw -. "clés de signature" .-> kc
    gw -- "lb://nom-eureka" --> ms1 & ms2 & ms3 & ms4 & ms5 & ms7

    subgraph Services["Microservices (resource servers)"]
        ms1["MS1 donor-service :8081"]
        ms2["MS2 collection-service :8082"]
        ms3["MS3 lab-service :8083"]
        ms4["MS4 stock-service :8084"]
        ms5["MS5 transfusion-service :8085"]
        ms7["MS7 geo-service :8087"]
    end

    ms1 --- db1[("H2 fichier")]
    ms2 --- db2[("H2 fichier")]
    ms3 --- db3[("H2 fichier")]
    ms4 --- db4[("MySQL<br/>damlink_stock")]
    ms5 --- db5[("MySQL<br/>damlink_transfusion")]
    ms7 --- db7[("PostgreSQL 17<br/>damlink_geo<br/>cube / earthdistance")]

    ms2 -- "Feign : éligibilité" --> ms1
    ms4 -- "Feign : hôpital" --> ms5
    ms5 -- "Feign : unité" --> ms4

    Services <-. "événements" .-> rabbit
    Services -. "inscription" .-> eureka
    Services -. "configuration" .-> config
```

Les flèches pleines entre services sont les **trois seuls appels synchrones** (guide §11.1). Tout le reste passe par RabbitMQ (§4.4).

### 2.2 Composants

| Composant | Port | Nom Eureka | Base / rôle | Source |
|---|---|---|---|---|
| `eureka-server` | 8761 | — (ne s'inscrit pas lui-même) | annuaire des services | [README](../../README.md) |
| `config-server` | 8888 | CONFIG-SERVER | profil `native`, lit `config-repo/` | guide §7.2 |
| `gateway-service` | 8090 | GATEWAY-SERVICE | point d'entrée unique, 7 routes `lb://` | guide §2.1 |
| Keycloak 26 | 8089 | — | realm `damlink`, 7 rôles, 3 clients | guide §10.1 |
| RabbitMQ | 5672 / 15672 | — | bus d'événements, console de gestion | guide §12.1 |
| MS1 `donor-service` | 8081 | DONOR-SERVICE | H2 fichier | guide §2.1 |
| MS2 `collection-service` | 8082 | COLLECTION-SERVICE | H2 fichier | guide §2.1 |
| MS3 `lab-service` | 8083 | LAB-SERVICE | H2 fichier | guide §2.1 |
| MS4 `stock-service` | 8084 | STOCK-SERVICE | MySQL `damlink_stock` (XAMPP, MariaDB 10.4.32) | guide §2.1, ETAT-PROJET |
| MS5 `transfusion-service` | 8085 | TRANSFUSION-SERVICE | MySQL `damlink_transfusion` | guide §2.1 |
| MS7 `geo-service` | 8087 | GEO-SERVICE | PostgreSQL 17 `damlink_geo` + `cube` / `earthdistance` | guide §2.1 |
| `_template-service` | 8099 | `template-service` | modèle de service, lancé pour les vérifications seulement | README |
| Front Angular `damlink-web` | 4200 | — | **non développé** (`frontend/damlink-web` ne contient qu'un `.gitkeep`) | README |

Routes de la Gateway (fichier `infrastructure/gateway-service/src/main/resources/application.properties`) : un préfixe appartient à un seul service.

| Service | Préfixes routés |
|---|---|
| MS1 | `/api/v1/donors/**` |
| MS2 | `/api/v1/campaigns/**`, `/sites/**`, `/slots/**`, `/appointments/**`, `/donations/**` |
| MS3 | `/api/v1/analyses/**` |
| MS4 | `/api/v1/units/**`, `/orders/**`, `/centers/**` |
| MS5 | `/api/v1/hospitals/**`, `/patients/**`, `/transfusions/**` |
| MS7 | `/api/v1/geo/**` |
| modèle | `/api/v1/template/**` |

Les ports 8080 et 8180 de la première conception ont été remplacés par 8090 et 8089, comme dans les ateliers : 8080 est souvent occupé, et une même instance Keycloak peut héberger le realm `damlink` (conception §7).

### 2.3 Principes d'architecture

Les dix règles d'or du guide (§1) guident tout le projet. Les trois premières structurent l'architecture :

1. **Une base par service.** Personne ne lit ni n'écrit dans la base d'un autre service : on passe par son API (Feign) ou on réagit à ses événements. *Pourquoi* : chaque service peut évoluer, être redémarré ou changer de technologie de stockage sans casser les autres. C'est ce qui permet d'avoir trois moteurs de base différents dans un même système.
2. **Référence par identifiant.** Jamais de `@ManyToOne` vers une donnée d'un autre service : on stocke son `id` ou son code métier (par exemple `hospitalId`, `donationId`, `bagCode`). *Pourquoi* : une jointure entre bases est impossible ; un identifiant ne crée aucun couplage au schéma de l'autre.
3. **Contrat d'abord.** Chaque responsable publie le contrat de son service (endpoints, DTO, codes HTTP, événements) dans `docs/contracts/` avant d'écrire du code ; les autres codent contre ce contrat. *Pourquoi* : six personnes travaillent en parallèle ; le contrat évite d'attendre l'autre (on simule l'appelé avec des mocks) et rend les écarts détectables.

Autres principes : **synchrone seulement si l'action ne peut pas continuer sans la réponse** ; **un consommateur d'événement n'appelle jamais un autre service** ; **tout passe par la Gateway** ; **401 et 403 ne deviennent jamais 503, une erreur métier n'est jamais 500** ; **aucun secret dans Git** (guide §1).

Le découpage est justifié par quatre critères (conception §8) : chaque service a ses propres données, son propre acteur, ses propres règles, et d'autres services en dépendent ou réagissent à ses événements.

---

## 3. Présentation des microservices

Les endpoints complets, DTO, codes d'erreur et payloads sont dans les contrats ; ce chapitre en donne l'essentiel. Tous les endpoints sont sous `/api/v1` via la Gateway et exigent un jeton.

### 3.1 MS1 · Donneurs — `donor-service`

- **Responsable** : Ismail Hajali. **Base** : H2 fichier. **Contrat** : [donor-service.md](../contracts/donor-service.md).
- **Rôle** : identité du donneur, groupe sanguin, historique des dons et éligibilité (délai entre deux dons, ajournements). Ne gère ni rendez-vous ni poches.
- **Statuts** : `ELIGIBLE`, `NOT_ELIGIBLE`, `DEFERRED`, `INACTIVE`.
- **Fonctionnalités** :
  - inscription et profil du donneur connecté (`/donors/me`) ; CIN et e-mail uniques (409) ;
  - éligibilité : délai minimal entre deux dons (`damlink.donor.min-days-between-donations=56`) et ajournements temporaires ou permanents ;
  - **rattachement de l'identité** : les données de démonstration sont liées au `preferred_username` ; au premier appel `/me`, le `sub` Keycloak est enregistré, puis le service travaille par `sub` ; un `sub` différent ensuite donne 409 `DONOR_IDENTITY_MISMATCH` ([demo-data.md §4](../contracts/demo-data.md)) ;
  - la suppression est une **désactivation** (`INACTIVE`, historique conservé) qui publie `donor.eligibility.changed` avec `eligible=false` (décision du 17/12) ;
  - contrôle périodique des fins de délai et d'ajournement (1 minute après le démarrage, puis toutes les heures).
- **Endpoints principaux** (9) : `POST /donors`, `GET|PUT /donors/me`, `GET /donors/me/eligibility`, `GET /donors`, `GET /donors/{id}/eligibility`, `POST /donors/{id}/deferrals`, `PUT|DELETE /donors/{id}`.
- **Événements produits** : `donor.registered`, `donor.updated`, `donor.eligibility.changed`.
- **Événements consommés** : `donation.collected` (dernier don, prochaine date d'éligibilité) ; `bag.rejected` (ajournement de 180 jours si `reasonCategory` = `MEDICAL`, rien si `TECHNICAL`).
- **Appelé par** MS2 (`GET /donors/me/eligibility`, jeton du donneur relayé).

### 3.2 MS2 · Collectes — `collection-service`

- **Responsable** : Nidhal Gouader. **Base** : H2 fichier. **Contrat** : [collection-service.md](../contracts/collection-service.md).
- **Rôle** : campagnes, sites de collecte, créneaux, rendez-vous et acte de prélèvement. Ne décide pas de l'éligibilité : il la demande à MS1.
- **Statuts d'un rendez-vous** : `PENDING_VERIFICATION`, `CONFIRMED`, `CANCELLED`, `NO_SHOW`, `COMPLETED`.
- **Règles** : créneau complet (409 `SLOT_FULL`) ; un seul rendez-vous actif par donneur (409 `ACTIVE_APPOINTMENT_EXISTS`) ; prélèvement seulement sur un rendez-vous confirmé (409 `APPOINTMENT_NOT_CONFIRMED`) ; donneur non éligible : 409 `DONOR_NOT_ELIGIBLE`, sans création de rendez-vous.
- **Code de poche** : MS2 génère le `bagCode` au format `DL-AAAA-NNNNNN`, dans la plage `001000` à `899999`, sans remise à zéro annuelle (lot B5) ; ce code est repris à l'identique par MS3, MS4 et MS5.
- **Endpoints principaux** (11) : `POST|GET /campaigns`, `POST|GET /sites`, `POST /slots`, `GET /sites/{id}/slots`, `POST /appointments`, `GET /appointments/me`, `GET /appointments/{id}`, `PATCH /appointments/{id}/status`, `POST /donations`.
- **Appel Feign** : MS1 `GET /donors/me/eligibility`. Repli si MS1 est en panne : rendez-vous créé en `PENDING_VERIFICATION` sans `donorId`, non confirmable (409 `DONOR_ID_UNRESOLVED`). C'est un choix de **disponibilité** : le donneur peut toujours réserver.
- **Événement produit** : `donation.collected`. **Aucun événement consommé.**
- **Données de démonstration** : aucune (sites, campagnes et créneaux se créent par l'API).

### 3.3 MS3 · Laboratoire — `lab-service`

- **Responsable** : Mohamed Nasri. **Base** : H2 fichier. **Contrat** : [lab-service.md](../contracts/lab-service.md).
- **Rôle** : résultats des tests de chaque poche (VIH, VHB, VHC, syphilis, hémoglobine) et décision : qualifiée ou rejetée. Ne stocke pas les poches.
- **Statuts** : `PENDING`, `QUALIFIED`, `REJECTED`.
- **Règles** : décision impossible si un résultat manque (409 `RESULTS_MISSING`) ; qualification refusée si un test est positif (409 `POSITIVE_RESULT`) ; une analyse décidée n'est plus modifiable (409 `ANALYSIS_ALREADY_DECIDED`) ; `collectedAt` obligatoire (409 `COLLECTED_AT_MISSING`, lot B5) ; un rejet `TECHNICAL` est refusé si un test est positif (409 `MEDICAL_REASON_REQUIRED`).
- **Endpoints** (5) : `GET /analyses`, `GET /analyses/{id}`, `POST /analyses`, `PUT /analyses/{id}/results`, `PATCH /analyses/{id}/decision`.
- **Événements consommés** : `donation.collected` (création automatique de l'analyse) ; `transfusion.reaction.reported` (l'analyse de la poche est marquée à réexaminer).
- **Événements produits** : `bag.qualified`, `bag.rejected` (avec `reasonCategory`).
- **Aucun appel Feign.**

### 3.4 MS4 · Stock — `stock-service` (responsable : Amin)

- **Base** : MySQL `damlink_stock`. **Contrat** : [stock-service.md](../contracts/stock-service.md).
- **Rôle** : inventaire des produits qualifiés par centre, péremptions, commandes des hôpitaux, réservation, délivrance, quarantaine et destruction, journal des mouvements, alerte de stock critique. Ne gère ni patients ni transfusions.
- **Deux automates d'états** :
  - unité : `AVAILABLE`, `RESERVED`, `DELIVERED`, `TRANSFUSED`, `QUARANTINED`, `EXPIRED`, `DESTROYED` ; toute transition non prévue donne 409 `INVALID_STATUS_TRANSITION` ;
  - commande : `PENDING` → `RESERVED` → `DELIVERED`, ou `REJECTED` / `CANCELLED`.
- **Règles clés** :
  - **réservation FEFO** (*First Expired, First Out*) : les unités qui périment en premier partent en premier, **tout ou rien** (409 `INSUFFICIENT_STOCK`, jamais de réservation partielle) ;
  - une unité n'est jamais réservée deux fois : verrou optimiste `@Version` (409 `CONCURRENT_UPDATE`) et unicité de `order_line.unit_id` (409 `UNIT_ALREADY_RESERVED`) ;
  - une unité en quarantaine ou périmée bloque la délivrance (409 `UNIT_NOT_DELIVERABLE`) ;
  - tâche de péremption toutes les heures (`damlink.stock.expiry-check-cron`) ;
  - chaque changement d'état est inscrit dans `stock_movement`, journal jamais modifié ni supprimé ;
  - seuils critiques par groupe dans le Config Server (O_NEG = 10, O_POS = 20, etc.).
- **Endpoints** (10) : `GET /units`, `GET /units/summary`, `GET /units/{code}`, `GET /units/{code}/movements`, `PATCH /units/{code}/status`, `POST /orders`, `GET /orders`, `GET /orders/{id}`, `PATCH /orders/{id}/status`, `GET /centers`.
- **Contrôle de propriété** : un `HOSPITAL` ne voit que ses commandes (claim `hospital_id`), et ne peut que les annuler ; `hospitalId` est pris dans le jeton, jamais dans la requête.
- **Appel Feign** : MS5 `GET /hospitals/{id}` avant d'accepter une commande (interrupteur `damlink.stock.hospital-verification.enabled`, activé depuis B8). MS5 en panne : commande refusée en 503 `REMOTE_UNAVAILABLE` (choix de **cohérence**). L'appel est fait **avant** la transaction, pour ne pas garder une connexion MySQL ouverte pendant un appel réseau.
- **Événement produit** : `stock.level.critical`, publié une seule fois au franchissement du seuil vers le bas, puis réarmé quand le niveau remonte ; aucune publication au démarrage.
- **Événements consommés** : `bag.qualified` (création de l'unité `AVAILABLE`) ; `transfusion.recorded` (`DELIVERED` → `TRANSFUSED`).

### 3.5 MS5 · Transfusion — `transfusion-service`

- **Responsable** : Anis Bouattay. **Base** : MySQL `damlink_transfusion`. **Contrat** : [transfusion-service.md](../contracts/transfusion-service.md).
- **Rôle** : hôpitaux, patients anonymisés, transfusions, réactions indésirables, traçabilité unité → patient. Ne gère pas l'inventaire et ne connaît pas le donneur.
- **Règles** : groupe incompatible (409 `INCOMPATIBLE_BLOOD_GROUP`, compatibilité ABO/Rhésus) ; unité non délivrée à cet hôpital (409 `UNIT_NOT_AVAILABLE_FOR_HOSPITAL`) ; unité déjà transfusée (409 `UNIT_ALREADY_TRANSFUSED`) ; unité périmée (409 `UNIT_EXPIRED`).
- **Endpoints** (7) : `POST /hospitals`, `GET /hospitals/{id}`, `POST /patients`, `GET /patients/{id}/transfusions`, `POST /transfusions`, `POST /transfusions/{id}/reactions`, `GET /transfusions/units/{code}/trace` (`ADMIN`, `QUALITY_AGENT`).
- **Appel Feign** : MS4 `GET /units/{code}` avec le jeton de l'hôpital relayé. MS4 en panne : transfusion refusée (503) ; une transfusion ne doit jamais être tracée sans contrôle.
- **Événements produits** : `transfusion.recorded`, `transfusion.reaction.reported`. **Aucun événement consommé.**
- **Données de démonstration** : hôpitaux 1 « CHU démo Tunis » et 2 « Hôpital démo Sfax ».

### 3.6 MS7 · Géo-urgence — `geo-service` (service commun)

- **Base** : PostgreSQL 17 `damlink_geo` avec les extensions `cube` et `earthdistance`. **Contrat** : [geo-service.md](../contracts/geo-service.md).
- **Rôle** : recherche spatiale des donneurs **compatibles et éligibles** autour d'un centre en pénurie, et alertes d'urgence. C'est le service de « technologie avancée » de la conception. Il ne possède pas les profils : il garde une **copie de lecture** (`donor_locations`) alimentée par les événements de MS1.
- **Règles** : rayon par défaut 10 km (`damlink.geo.default-radius-km`), maximum 100 km ; table de compatibilité des globules rouges codée en dur (règle médicale stable, pas un paramètre) ; une seule alerte ouverte par centre et par groupe ; un événement `donor.*` plus ancien que le dernier appliqué est ignoré.
- **Technique de recherche** : index GiST sur `ll_to_earth(latitude, longitude)` ; filtre `earth_box` (boîte englobante qui utilise l'index) puis `earth_distance` (retire les coins). La Terre est modélisée comme une sphère : environ 3,01 km au lieu de 3,00 km pour donor1, sans effet sur les règles.
- **Endpoints** (5) : `GET /geo/donors/nearby`, `GET /geo/alerts`, `GET /geo/alerts/{id}`, `PATCH /geo/alerts/{id}/status`, `GET /geo/alerts/me` (le donneur voit les alertes qui le concernent, identifié par son jeton, jamais par un paramètre).
- **Événements consommés** : `donor.registered`, `donor.updated`, `donor.eligibility.changed`, `stock.level.critical`. **Aucun événement produit, aucun appel Feign.**
- Comme il n'y a pas de service de notifications, le donneur consulte lui-même ses alertes.

### 3.7 Vue d'ensemble des échanges

**Appels synchrones (3)** — guide §11.1 :

| Appelant → appelé | Endpoint | Pourquoi synchrone | Repli si l'appelé est en panne |
|---|---|---|---|
| MS2 → MS1 | `GET /donors/me/eligibility` | le rendez-vous n'est confirmé que si le donneur est éligible | 201 `PENDING_VERIFICATION`, sans `donorId` |
| MS4 → MS5 | `GET /hospitals/{id}` | une commande n'est acceptée que pour un hôpital existant et actif | 503 `REMOTE_UNAVAILABLE` |
| MS5 → MS4 | `GET /units/{code}` | une transfusion n'est enregistrée que pour une unité délivrée à cet hôpital | 503 `STOCK_SERVICE_UNAVAILABLE` |

**Événements (8 événements, 9 clés de routage, 10 files)** — [events.md](../contracts/events.md) :

| Événement | Producteur | Consommateurs | Effet |
|---|---|---|---|
| `donor.registered`, `donor.updated` | MS1 | MS7 | mise à jour de la copie de localisation |
| `donor.eligibility.changed` | MS1 | MS7 | le donneur entre ou sort des recherches d'urgence |
| `donation.collected` | MS2 | MS3, MS1 | MS3 crée l'analyse ; MS1 recalcule l'éligibilité |
| `bag.qualified` | MS3 | MS4 | l'unité entre en stock |
| `bag.rejected` | MS3 | MS1 | ajournement si le motif est médical |
| `stock.level.critical` | MS4 | MS7 | recherche de donneurs et création d'une alerte |
| `transfusion.recorded` | MS5 | MS4 | l'unité passe `TRANSFUSED` |
| `transfusion.reaction.reported` | MS5 | MS3 | l'analyse de la poche est à réexaminer |

```mermaid
flowchart LR
    MS1[MS1 Donneurs] -- "donor.registered / updated / eligibility.changed" --> MS7[MS7 Géo-urgence]
    MS2[MS2 Collectes] -- "donation.collected" --> MS3[MS3 Laboratoire]
    MS2 -- "donation.collected" --> MS1
    MS3 -- "bag.qualified" --> MS4[MS4 Stock]
    MS3 -- "bag.rejected" --> MS1
    MS4 -- "stock.level.critical" --> MS7
    MS5[MS5 Transfusion] -- "transfusion.recorded" --> MS4
    MS5 -- "transfusion.reaction.reported" --> MS3
```

MS1 ne consomme pas `transfusion.reaction.reported` (décision du 14/12) : MS5 ne connaît pas le donneur, et un consommateur n'a pas le droit d'appeler un autre service pour le retrouver. L'ajournement après une réaction est saisi à la main par un agent.

---

## 4. Technologies et frameworks

Versions lues dans les `pom.xml` : `spring-boot-starter-parent` **3.5.6**, `java.version` **17**, `spring-cloud.version` **2025.0.0** dans les 10 projets ; springdoc **2.8.13** (lignée compatible Boot 3.5). La 4.x proposée par Spring Initializr est refusée (guide §3) : les ateliers et la stack du module sont en 3.x.

### 4.1 Spring Boot et un projet Maven par service

Chaque service est un projet Maven indépendant, avec son wrapper `mvnw` et sans pom parent. *Pourquoi* : un service doit pouvoir être construit, testé et lancé seul, par son responsable, dans sa propre fenêtre IntelliJ. Une bibliothèque commune couplerait les déploiements ; les enums partagées (`BloodGroup`, types de produits) sont donc **recopiées à l'identique** (guide §6.3).

Structure commune (guide §5.1) : packages `com.damlink.<module>` avec `config/`, `controller/`, `service/`, `repository/`, `domain/`, `dto/` (records Java), `mapper/`, `client/`, `messaging/`, `exception/`, `security/`. Injection par constructeur, SLF4J, aucune entité exposée par un contrôleur. Un modèle, `services/_template-service`, sert de point de départ.

### 4.2 Spring Cloud Gateway, Eureka et Config Server

- **Gateway** (`spring-cloud-starter-gateway-server-webflux`) : seul point d'entrée ; routage `lb://<nom-eureka>` ; **première barrière** de validation du JWT. Elle n'applique pas les règles de rôle de l'API : chaque service les applique lui-même (**défense en profondeur**, guide §10.3). Elle accepte le préflight CORS depuis le port 4200 du futur front ([preuves I-1+I-2](../verification/infrastructure/README.md)).
- **Eureka** : les services se trouvent par leur nom, jamais par une URL fixe. Des délais de développement réduits (renouvellement et relecture du registre toutes les 5 s, cache de réponses désactivé côté serveur) font passer le temps entre « Started » et le premier appel réussi via la Gateway de 19,8 s à **1,5 s** (preuve I-5). Ces valeurs sont marquées « à ne pas reprendre en production » (guide §7.3).
- **Config Server** (profil `native`, dossier `config-repo/`) : valeurs communes (Eureka, Actuator, RabbitMQ, issuer Keycloak, Feign, Resilience4j) dans `application.properties`, et **paramètres métier** préfixés `damlink.<module>.*` dans `<service>.properties`, lus par `@ConfigurationProperties`. *Pourquoi* : un seuil de stock ou un délai entre dons se change sans recompiler. L'import est `optional:` : un service démarre aussi sans Config Server, mais sans les réglages RabbitMQ de nouvelle tentative et de DLQ ; il faut donc toujours le démarrer avant les services.

### 4.3 OpenFeign et Resilience4j

Réglages communs dans [config-repo/application.properties](../../config-repo/application.properties) :

| Réglage | Valeur | Rôle |
|---|---|---|
| `connect-timeout` / `read-timeout` | 2 s / 3 s | ne pas attendre indéfiniment un service lent |
| `timelimiter` | 4 s | borne l'appel complet |
| fenêtre du circuit | 10 appels, seuil d'échec 50 % | ouverture du circuit en cas de panne répétée |
| attente circuit ouvert | 10 s | laisser le service se rétablir |
| `ignore-exceptions` | 400, 401, 403, 404, 409 de Feign | un refus n'est pas une panne |

Principes (guide §11.2) :

- client `@FeignClient(name = "<nom-eureka>")`, DTO distants recopiés dans `client/dto` avec les seuls champs utiles ;
- **un seul circuit breaker par client** : l'audit avait trouvé dans MS5 une double couche qui faisait perdre l'en-tête `Authorization` (problème B4) ;
- le `FeignAuthInterceptor` **relaie le jeton** de l'utilisateur ; un endpoint « interne » accepte donc le rôle de l'utilisateur à l'origine de l'appel, avec contrôle de propriété (guide §10.4) ;
- la `FallbackFactory` traduit les erreurs : un **4xx de l'appelé est une réponse, pas une panne** ; il est relayé (statut et `code`), et seuls la panne, le timeout, le 5xx et le circuit ouvert déclenchent le repli (503 ou `PENDING_VERIFICATION`).

*Pourquoi `ignore-exceptions`* : sans lui, une série de refus légitimes (403, 404) ouvrirait le circuit et bloquerait les utilisateurs autorisés. La preuve qu'une série de refus n'ouvre pas le circuit et qu'une vraie panne l'ouvre est dans [B6-circuits.txt](../verification/integration/B6-circuits.txt). Limite : un 4xx hors de cette liste (422 par exemple) est bien relayé mais compte comme un échec du circuit.

### 4.4 RabbitMQ

Topologie et fiabilité (guide §12, [events.md §2](../contracts/events.md)) :

- **un exchange topic durable `damlink.events`**, déclaré par tous les services ; une déclaration identique est sans effet, il n'y a donc pas d'ordre de démarrage imposé ;
- **clé de routage = type d'événement** ; une file par couple (consommateur, événement), nommée `<service>.<événement>` ;
- **enveloppe commune** : `eventId` (UUID), `type`, `version`, `occurredAt`, `source`, `payload` ;
- **publication après commit** : le service publie un événement applicatif Spring, et un `@TransactionalEventListener(phase = AFTER_COMMIT)` l'envoie à RabbitMQ. On ne publie jamais un fait qui n'a pas été enregistré ;
- **3 tentatives** (attentes de 1 s puis 2 s), puis **DLQ** : exchange `damlink.events.dlx` et file `<file>.dlq`. Pas de boucle infinie, et le message fautif reste consultable ;
- **idempotence** : chaque consommateur enregistre l'`eventId` dans `processed_events` **dans la même transaction** que son traitement et ignore un `eventId` déjà vu. RabbitMQ garantit « au moins une fois » : un message peut être livré deux fois, il ne doit produire qu'un effet ;
- **le payload transporte tout ce dont le consommateur a besoin** : un consommateur n'a pas de jeton utilisateur et doit pouvoir traiter un message même si les autres services sont arrêtés ;
- **règle d'évolution** : on ajoute des champs sans changer de version ; retirer ou renommer un champ impose `version: 2` ([events.md §5](../contracts/events.md)). Exemple appliqué : `reasonCategory` ajouté à `bag.rejected` en version 1.

Limite assumée : sans *pattern Outbox*, un événement est perdu si RabbitMQ est arrêté au moment de la publication (l'échec est journalisé en ERROR, la donnée reste enregistrée).

### 4.5 Keycloak et sécurité

Realm `damlink`, créé par le script rejouable `keycloak/setup-realm.cmd` (guide §10.1) :

- **7 rôles de realm** : `DONOR`, `COLLECTION_AGENT`, `LAB_TECHNICIAN`, `STOCK_MANAGER`, `HOSPITAL`, `QUALITY_AGENT`, `ADMIN`. Des rôles **de realm** et non de client (contrairement à l'atelier 6), car ils sont partagés par tous les services ;
- **3 clients** : `damlink-web` (public, Standard flow + PKCE, pour Angular), `damlink-postman` (confidentiel, Direct access grants, développement), `damlink-gateway` (confidentiel, Service accounts) ;
- **mapper** : attribut utilisateur `hospitalId` → claim `hospital_id` (nombre) dans le jeton ;
- **9 utilisateurs de démonstration**, un par rôle, plus `donor2` et `hospital2` pour les contre-exemples.

Dans chaque service (resource server, guide §10.2 et annexe A3) :

- `KeycloakRealmRoleConverter` transforme `realm_access.roles` en autorités `ROLE_*` : sans lui, `hasRole` ne fonctionne pas ;
- `@PreAuthorize` **sur chaque méthode de contrôleur** ;
- **contrôle de propriété dans le service**, pas dans le contrôleur : un `DONOR` ne voit que ses données (`sub`), un `HOSPITAL` que celles de son `hospital_id` ;
- sessions sans état, CSRF désactivé (API à jeton) ;
- Actuator : `health` et `info` publics, le reste (`metrics`, `gateway/routes`) réservé à `ADMIN`.

Norme commune des refus (guide §9) :

| Cas | Réponse |
|---|---|
| jeton absent, expiré ou invalide | 401, sans corps (Spring Security) |
| rôle insuffisant | 403, sans corps (Spring Security) |
| ressource d'un autre utilisateur | 403 Problem Details, `code` stable (`FORBIDDEN`, `DONOR_NOT_OWNED`, `HOSPITAL_CLAIM_MISSING`) |

Un `GlobalExceptionHandler` n'attrape jamais `AccessDeniedException` : sinon un refus de rôle deviendrait une 500.

### 4.6 Erreurs : Problem Details et codes stables

Toutes les erreurs applicatives sortent au format **Problem Details (RFC 9457)** avec une propriété `code` stable, que le futur front utilisera pour afficher un message (guide §9) : `SLOT_FULL`, `INSUFFICIENT_STOCK`, `UNIT_NOT_DELIVERABLE`, `VALIDATION_ERROR` (avec la liste `errors`), `MALFORMED_JSON`, `REMOTE_UNAVAILABLE`, etc.

Règles : 400 pour une entrée invalide, 404 pour une ressource absente, 409 pour une règle métier violée, 503 seulement quand un service appelé est injoignable. **Une erreur métier n'est jamais 500.** Le lot B8 a par exemple corrigé un tri sur un champ inconnu (`?sort=foo`) qui donnait 500 : il donne désormais 400 `VALIDATION_ERROR`, et le tri est limité à une liste blanche inscrite dans les contrats.

### 4.7 Bases de données

| Base | Services | Pourquoi |
|---|---|---|
| H2 en mode fichier | MS1, MS2, MS3 | imposée par la présentation du projet ; légère, aucune installation ; mode fichier pour garder les données entre deux démarrages |
| MySQL (XAMPP, MariaDB 10.4.32) | MS4, MS5 | MS4 : réservations concurrentes, base transactionnelle et verrou optimiste ; MS5 : traçabilité à conserver durablement |
| PostgreSQL 17 + `cube` / `earthdistance` | MS7 | recherche dans un rayon avec un index spatial GiST |

Choix notables :

- **H2 et arrêt propre** : un arrêt brutal de la JVM peut faire perdre les dernières écritures H2 (constaté en I-4). Les services H2 sont donc lancés par `java -jar` et arrêtés par Ctrl+C, avec « Graceful shutdown complete » dans le journal (guide §8 et §19.4).
- **PostGIS écarté** : il était prévu, mais son installation était impossible sur le poste. `cube` / `earthdistance`, livrées avec PostgreSQL, donnent la même fonction pour un rayon de quelques kilomètres, sans changer l'API (contrat MS7, version 1.2 du 10/12).
- `ddl-auto=update` en développement pour MySQL ; extensions et index de MS7 créés au démarrage par `db/geo-indexes.sql`.

### 4.8 Tests

Exigences par niveau (guide §13.1) : test unitaire de **chaque règle métier** (un cas accepté, un cas refusé) ; par endpoint, succès, 400 ou 404, **401 sans jeton**, **403 avec un mauvais rôle** ; idempotence des consommateurs ; publication seulement après succès ; comportement de repli des clients Feign.

Le **profil de test** (guide §13.2) permet à `mvnw test` de passer **sans aucun autre composant démarré** :

- `application-test.properties` **surcharge** la configuration principale (Eureka et Config Server désactivés, H2 en mémoire, listeners RabbitMQ non démarrés) ; il est interdit de créer un `src/test/resources/application.properties`, qui remplacerait silencieusement celui de `src/main` (problème M7 de l'audit) ;
- la méta-annotation `@ServiceIntegrationTest` simule `JwtDecoder` (jetons fournis par `jwt()` de spring-security-test) et `RabbitTemplate` ;
- MS7 teste sur H2 en `MODE=PostgreSQL` ; la vraie requête de proximité est testée sous un profil `it`, lancé à la main.

Outils : JUnit 5, Mockito, `MockMvc`, `@DataJpaTest`, Swagger UI (`/swagger-ui.html` avec le bouton Authorize) et Postman (collections dans `docs/postman/`, sans secret).

---

## 5. Scénario métier de bout en bout

Le scénario du guide §19.3 est raconté dans [DEMO-FINALE.md](../DEMO-FINALE.md) à partir de la pénurie. Il a été rejoué en entier le 19/12/2026 via la Gateway, sans aucun appel direct à un port de service : [B8-scenario.txt](../verification/integration/B8-scenario.txt) (essai 2 : 0 KO, démarrage complet en 93 s).

Données de départ ([demo-data.md](../contracts/demo-data.md)) : centres CNTS Tunis (1) et CRTS Sfax (2) ; 39 unités de démonstration `DL-2026-900001` à `DL-2026-900039` ; O_NEG disponible = **11** pour un seuil de **10** ; `donor1` O_NEG à environ 3 km du centre de Tunis, éligible ; `donor2` A_POS, ajourné.

| # | Étape | Acteur | Ce qui se passe | Résultat attendu et obtenu |
|---|---|---|---|---|
| 1 | La pénurie | `hospital1`, puis `stock1` | commande de 2 poches O_NEG (MS4 vérifie l'hôpital auprès de MS5), puis réservation FEFO | 201 `PENDING` avec `hospitalId` 1 pris dans le jeton ; 200 `RESERVED` (`DL-2026-900004`, `DL-2026-900005`) ; O_NEG passe à 9 |
| 1 bis | L'alerte | système | `stock.level.critical` → MS7 cherche les donneurs O_NEG éligibles à moins de 10 km | une alerte `OPEN` ; `donor1` la voit à 3,01 km ; `donor2` reçoit `[]` |
| 2 | Le rendez-vous | `donor1` | MS2 demande l'éligibilité à MS1 avec le jeton du donneur | 201 `CONFIRMED`, `donorId` 1 |
| 3 | Le prélèvement | `agent1` | `donation.collected` → MS3 crée l'analyse ; MS1 rend le donneur inéligible 56 jours ; MS7 le retire des recherches | 201, `bagCode` `DL-2026-001000` ; `eligible` false |
| 4 | Le laboratoire | `lab1` | 4 tests négatifs, puis qualification → `bag.qualified` | 200, 200 ; unité `AVAILABLE` dans MS4 ; O_NEG revient à 10, seuil réarmé |
| 5 | La transfusion | `stock1`, puis `hospital1` | délivrance de la commande, puis transfusion (MS5 contrôle l'unité auprès de MS4) → `transfusion.recorded` | 200, 201 ; unité `TRANSFUSED` ; journal `AVAILABLE` → `RESERVED` → `DELIVERED` → `TRANSFUSED` |
| 6a | Sécurité | divers | sans jeton ; mauvais rôle ; commande d'un autre hôpital | 401 ; 403 ; 403 `FORBIDDEN` |
| 6b | Quarantaine | `stock1` | une unité réservée mise en quarantaine bloque la délivrance | 409 `UNIT_NOT_DELIVERABLE`, puis 200 après levée |
| 6c | Panne de MS5 | — | MS5 arrêté proprement, nouvelle commande, puis relance | 503 `REMOTE_UNAVAILABLE` (aucune commande créée), puis 201 environ 24 s après la relance |
| 7 | Conclusion | `stock1` | clôture de l'alerte, deux fois | 200, puis 409 `INVALID_STATUS_TRANSITION` ; 10 files avec 1 consommateur, 10 DLQ vides |

Contrôles complémentaires de la même répétition (partie C de la preuve) : **0 ligne ERROR** dans les journaux des 9 composants ; **aucune réponse 500** ; les seules réponses 5xx sont le 503 voulu de l'étape 6c et son relais par la Gateway. La partie D montre chaque événement publié puis consommé, avec son `eventId`.

Ce scénario illustre le compromis **CAP** de la conception (§6) : le stock et les transfusions privilégient la **cohérence** (on refuse plutôt que de risquer une erreur), la prise de rendez-vous privilégie la **disponibilité** (elle est enregistrée même si MS1 est arrêté, et le contrôle se fait plus tard).

---

## 6. Processus d'intégration et organisation Git

### 6.1 Chronologie

| Date (2026) | Étape | Source |
|---|---|---|
| 19/11 | Conception des microservices (v2), retours de la professeure intégrés | [conception-v2.md](../architecture/conception-v2.md) |
| 08/12 | Guide de développement v1.0 ; responsables attribués | guide, conception §9 |
| 09/12 | MS6 retiré (guide v1.2) ; infrastructure I-0 à I-5 ; catalogue des événements créé | ETAT-PROJET, [preuves infrastructure](../verification/infrastructure/README.md) |
| 09-10/12 | MS4 et MS7 développés par phases (PR 7 à 12 sur `develop`) ; services des coéquipiers dans leurs branches | [RAPPORT-BRANCHES.md](../verification/git/RAPPORT-BRANCHES.md) |
| 11/12 | Intégration de MS1 dans une copie de travail hors Git | [PROJECT_STATUS.md](../../PROJECT_STATUS.md) (historique) |
| 13/12 | Audit A, mise en place du pilotage (B0), début de la phase B | [AUDIT-PHASE-A.md](../verification/audit/AUDIT-PHASE-A.md) |
| 13-19/12 | Lots B1 à B8 | [SYNTHESE-B.md](../verification/integration/SYNTHESE-B.md) |
| 19/12 | G1 : analyse des branches (lecture seule) | RAPPORT-BRANCHES.md |
| 20/12 | Lot C : publication, tag `v1.0`, déplacement vers `Desktop\DamLink-Platform` | [C-publication.txt](../verification/integration/C-publication.txt), [C-deplacement.txt](../verification/integration/C-deplacement.txt) |
| 21/12 | G2 : nettoyage Git | [G2-EXECUTION.md](../verification/git/G2-EXECUTION.md) |
| 26/12 | Lot D (Docker) sur la branche `feature/docker` : Dockerfiles, compose, profil `docker`, realm importé | §7 |
| 27/12 | Docker inutilisable sur le poste : tests d'exécution dans GitHub Codespaces. **Lot D validé** : 43/43, 34/34, 58/58 | §7, [RAPPORT-DOCKER.md](RAPPORT-DOCKER.md) |

### 6.2 Le point de départ : l'audit de la phase A

Le 13/12, un audit complet en lecture seule a été mené sur la version intégrée : lecture du code et des documents, `clean test` des 10 projets, démarrage réel de 9 composants et rejeu du scénario §19.3 ([AUDIT-PHASE-A.md](../verification/audit/AUDIT-PHASE-A.md)).

**Verdict : non prêt pour la démonstration de bout en bout**, alors que les 10 projets compilaient et que **347 tests passaient sans aucun échec**. Le scénario cassait aux étapes 1 (identité du donneur) et 5 (transfusion). L'audit a recensé **30 problèmes** : 5 bloquants, 9 majeurs, 12 mineurs, 4 cosmétiques. Exemples :

- **B1** : MS2 calculait le `donorId` par un *hash* du `sub` Keycloak (`donorId=128416381` constaté) ;
- **B4** : MS5 ne relayait pas le jeton vers MS4, qui répondait 401, transformé en 503 ;
- **B5** : le DTO de MS5 attendait `hospitalId` et `expirationDate`, alors que MS4 envoie `deliveredToHospitalId` et `expiryDate` ;
- **M1** : MS1 ne produisait ni ne consommait aucun événement.

**Leçon principale**, écrite dans l'audit : *aucun test ne détectait B1 à B5*, car chaque service simulait l'autre avec ses propres DTO. Des tests unitaires verts ne prouvent pas que des services s'intègrent : il faut aussi un scénario réel, via la Gateway.

### 6.3 La méthode : Agent Supervisor

Pour traiter l'audit, le projet a adopté le 13/12 une méthode de pilotage décrite dans [CLAUDE.md](../../CLAUDE.md) :

- un **superviseur** (orchestrateur) planifie, délègue, centralise et vérifie ; il ne refait jamais un lot marqué « validé » ;
- quatre **agents spécialisés** (`.claude/agents/`) : `auditor` (constats en lecture seule), `service-fixer` (correction d'un seul service), `integration-tester` (scénarios réels via la Gateway), `docs-keeper` (contrats et documentation) ;
- **un lot = une session = un commit local** au format *Conventional Commits* en français ;
- un lot n'est **« validé »** que si trois conditions sont réunies : `clean test` vert pour chaque projet touché ; non-régression de MS4 et MS7 ; vérification fonctionnelle prouvée dans `docs/verification/integration/<lot>-*.txt` ;
- les décisions sont tracées avec leur date et leur auteur dans [ETAT-PROJET.md](../pilotage/ETAT-PROJET.md) ; le contrat est modifié **avant** le code ;
- aucun push sans l'accord explicite d'Amin ; aucun secret dans un fichier suivi.

*Pourquoi* : découper en lots bornés rend chaque correction vérifiable et réversible ; exiger une preuve fonctionnelle évite de confondre « le code compile » et « le système marche ».

### 6.4 Les lots

| Lot | Objectif | Résultat | Commit | Preuve |
|---|---|---|---|---|
| A | Audit en lecture seule | 30 problèmes classés | inclus dans B0 | AUDIT-PHASE-A.md |
| B0 | Mise en place du pilotage | `CLAUDE.md`, agents, `docs/pilotage/` | `bf39bee` | — |
| B1 | Identité du donneur (B1, B2, B3) | endpoint `GET /donors/me/eligibility` ; rattachement `preferred_username` → `sub` ; MS2 obtient le `donorId` via MS1 | `68a992c`, `ad0e63f` | `B1-*.txt` |
| B2 | MS5 ↔ MS4 (B4, B5, M4) | un seul circuit breaker, jeton relayé, DTO alignés ; hôpitaux de démo ; appel MS4 → MS5 avec interrupteur | `e5c4180` | `B2-*.txt` |
| B3 | Routage Gateway (M2, M3) | `/api/v1/slots/**` routé ; trace de MS5 déplacée sous `/transfusions/units/{code}/trace` ; 46 endpoints joignables | `07a8b96` | `B3-*.txt` |
| B4 | Événements de MS1 (M1) | 3 événements produits, 2 consommés, 10 files | `f2027e7` | `B4-*.txt` |
| B5 | `collectedAt` et `bagCode` (M6, M8) | code `DL-AAAA-NNNNNN` généré par MS2, repris par MS3 et MS4 | `8869996` | `B5-*.txt` |
| B6 | Sécurité et tests (M5, M7) | `@PreAuthorize` partout, profil de test, `ignore-exceptions` des 4xx | `f2e97ee`, `d70b5b9` | `B6-*.txt` |
| B7a | Replis 4xx, codes d'erreur, Actuator, `reasonCategory`, désactivation | tout 4xx relayé ; codes stables ; `bag.rejected` enrichi | `bb1ca38` | `B7a-*.txt` |
| B7b | Documentation, retrait des restes de MS6 | contrats au format du modèle, guide v1.3, Actuator Gateway | `f0ba1dc` | `B7b-*.txt`, SYNTHESE-B.md |
| B8 | Scénario §19.3 complet et non-régression | 7 étapes OK via la Gateway ; 921 tests | `d7c7b41` | `B8-*.txt`, DEMO-FINALE.md |
| G1 | Analyse des branches Git | classement justifié et commandes exactes de G2 | commit « docs(git): analyse des branches (G1) » | RAPPORT-BRANCHES.md |
| C | Publication et déplacement | PR 15 et 16, tag `v1.0`, nouveau dossier de travail | `1b62415`, `c288564`, `bd992aa`, `456a876` | `C-*.txt` |
| G2 | Nettoyage Git | 16 branches archivées par tag puis supprimées | branche `docs/g2-final` | G2-EXECUTION.md |

Bilan de l'audit après la phase B ([SYNTHESE-B.md](../verification/integration/SYNTHESE-B.md)) : **27 problèmes corrigés sur 30**, 3 acceptés avec justification (m5 : refactorisation des packages de MS2 et MS5, sans effet fonctionnel et risquée juste avant B8 ; c3 : chemins absolus dans des preuves datées ; c4 : fichier IntelliJ local).

### 6.5 Organisation Git

**Dépôt** : `amin-zomita/DamLink` sur GitHub. Modèle de branches (guide §17, [RAPPORT-BRANCHES §5](../verification/git/RAPPORT-BRANCHES.md)) :

| Référence | Rôle | Règle |
|---|---|---|
| `main` | versions livrées et démontrables | reçoit seulement des PR depuis `develop` ; chaque livraison est taguée |
| `develop` | intégration | reçoit seulement des PR ; protégée sur GitHub depuis le 20/12 |
| `feature/<msX>-<sujet>` | travail éphémère | créée depuis `develop`, supprimée après fusion |
| `infra-v1`, `v1.0` | versions | tags annotés, jamais déplacés |
| `archive/<branche>` | mémoire d'une branche supprimée | tag poussé **avant** la suppression |

**Commits** : *Conventional Commits*, message en français, par exemple `feat(stock): réservation d'unités avec verrou optimiste`, `docs(pilotage): lot C validé`. Types : `feat`, `fix`, `test`, `docs`, `refactor`, `chore`.

**Règles d'hygiène** : jamais de `push --force`, jamais de réécriture d'historique, aucune suppression de branche sans approbation écrite d'Amin et sans tag d'archive préalable.

### 6.6 La publication (lot C) : réunir deux historiques sans rien perdre

Le problème, constaté par G1 : le code de MS1, MS2, MS3 et MS5 n'existait ni dans `develop` ni dans `main`. Il était dans des branches de coéquipiers non fusionnées (PR 2, 4, 13 et 14 ouvertes) et dans une version intégrée corrigée **hors Git** (l'audit note « pas de `.git` »). `main` ne contenait que le squelette du dépôt.

La solution retenue par Amin le 20/12 préserve **les deux historiques**, au lieu de tout recopier en un seul commit :

1. branche `integration/v1` créée depuis `origin/develop` ;
2. **fusion d'historiques non liés** (`--allow-unrelated-histories -X theirs`) de la version intégrée : commit `1b62415`, dont les deux parents sont `ff674cb` (`develop`) et `bbed300` (version intégrée) ; 6 fichiers obsolètes retirés (restes de MS6 et `.gitkeep`) ; contrôle : l'arbre obtenu est identique à celui de la version intégrée ;
3. **fusion `-s ours` des 5 branches des coéquipiers** (commit `c288564`) : leurs commits entrent dans l'historique **avec leurs auteurs**, mais leur contenu (versions antérieures, déjà reprises et corrigées) ne change aucun fichier ; contrôle : `git diff --stat` vide ; les auteurs sont aussi crédités par des lignes `Co-authored-by` ;
4. `clean test` des 10 projets : 921 tests, 0 échec ;
5. push autorisé par Amin ; **PR 15** vers `develop` (`bd992aa`), puis **PR 16** de `develop` vers `main` (`456a876`), fusionnées avec un commit de fusion (ni squash, ni rebase) ;
6. tag annoté **`v1.0`** sur `456a876`.

Puis le dépôt a été cloné dans `C:\Users\Amine\Desktop\DamLink-Platform`, devenu l'unique dossier de travail ; les chemins vers les anciens dossiers ont été retirés de 6 fichiers utiles. Les tests (921) et le démarrage (8 applications UP, scénario de la démo) ont été rejoués dans ce nouveau dossier ([C-deplacement.txt](../verification/integration/C-deplacement.txt)).

### 6.7 Le nettoyage (lot G2)

Exécuté le 21/12 avec l'approbation écrite d'Amin ([G2-EXECUTION.md](../verification/git/G2-EXECUTION.md)) :

1. contrôle que les 16 branches à supprimer sont toutes contenues dans `develop` ;
2. création et push de **16 tags `archive/<branche>`**, vérifiés un par un sur GitHub **avant** toute suppression ;
3. suppression de 15 branches distantes et d'une branche locale ; retrait du worktree `Desktop\DamLink-ms7` ;
4. non-régression : 921 tests, 0 échec ; 8 applications UP.

Il ne reste sur GitHub que `main` et `develop`. Chaque commit d'une branche supprimée reste atteignable par son tag.

### 6.8 État Git au 26/12

État des références au 27/12/2026 :
- `develop` et `origin/develop` sont sur `23d2f20` (fusion de la PR 18, `docs/g2-final`) ;
- `feature/docker`, créée depuis ce commit, porte le lot D et est poussée sur `origin` avec l'accord d'Amin. Sa PR vers `develop` est à fusionner par Amin ;
- `origin/main` pointe sur `c2a9645` ;
- les tags `v1.0` (`456a876`) et `v1.0.1` (`c2a9645`) sont publiés sur `origin`.

[ETAT-PROJET.md](../pilotage/ETAT-PROJET.md) a été corrigé pendant le lot D : il présentait encore la release v1.0.1 comme à faire.

---

## 7. Implémentation Docker

Le démarrage de l'ensemble avec Docker Compose faisait partie de la stack prévue (conception §7 et §9), mais il n'était pas réalisé en v1 : Docker n'était pas installé sur tous les postes, et tous les composants se lançaient en local (guide §3, [README](../../README.md)). Ce lot, engagé le 26/12/2026 sur la branche `feature/docker` créée depuis `develop`, a pour objectif de conteneuriser l'infrastructure et les six microservices sans modifier le code des services. Le détail de l'architecture Docker, des commandes et des résultats des tests figure dans [RAPPORT-DOCKER.md](RAPPORT-DOCKER.md).

### 7.1 Ce que l'atelier enseigne, et ce que DamLink en retient

L'atelier Docker (`Desktop\atelier-docker`) montre une démarche en trois temps :
1. un `Dockerfile` par microservice (image Java, `EXPOSE`, `ENTRYPOINT java -jar`) ;
2. `docker build` et `docker run -p`, puis la publication sur Docker Hub ;
3. Docker Compose pour lancer plusieurs conteneurs, avec cette règle clé : **dans un conteneur, `localhost` désigne le conteneur lui-même**. Les services s'appellent donc par leur nom de service.

DamLink applique ces trois notions, et y ajoute ce qu'exige une application de 13 conteneurs :
- un **build en deux étapes** : Maven et JDK pour construire, puis un JRE Alpine seul pour exécuter. L'image tourne sous un utilisateur non root ;
- un **`HEALTHCHECK`** dans chaque image, et des **dépendances par état de santé** (`depends_on: condition: service_healthy`) qui reproduisent l'ordre de démarrage de la démo ;
- **deux réseaux** : `damlink-net` pour les services, et `damlink-data`, **interne**, réservé aux bases. Aucun port de base n'est publié ;
- **huit volumes nommés**, pour que les données survivent à `docker compose down` ;
- **aucun secret dans Git** : les valeurs sont dans `.env`, ignoré par Git et généré par `docker/init-env.ps1` ou `.sh`. `.env.example` sert de modèle.

### 7.2 Les choix qui permettent de ne pas toucher au code

- **Profil Spring `docker`** : les adresses propres aux conteneurs (`eureka-server`, `rabbitmq`, `mariadb`, `postgres`, `keycloak`) sont dans `config-repo/application-docker.properties` et `<service>-docker.properties`. Le Config Server les sert quand le service démarre avec `SPRING_PROFILES_ACTIVE=dev,docker`. **Aucun fichier Java, `pom.xml` ni `application.properties` de service n'est modifié**, et le lancement natif reste identique.
- **Keycloak** :
  - le realm `damlink` est importé au premier démarrage, depuis un export du Keycloak natif **nettoyé de tout secret**. Les secrets clients et le mot de passe de démo sont remplacés par des variables de `.env` ;
  - `KC_HOSTNAME=http://localhost:8089` garde le même émetteur `iss` qu'en natif ;
  - les services lisent les clés publiques par le réseau interne (`jwk-set-uri=http://keycloak:8080/...`).
- **Bases** :
  - MS1, MS2 et MS3 gardent H2, dans un volume par service ;
  - MS4 et MS5 ont chacun leur base dans `mariadb` (comme XAMPP), avec un utilisateur `damlink` aux droits limités ;
  - MS7 garde PostgreSQL avec `cube` et `earthdistance`, sans PostGIS : son code reste inchangé.

### 7.3 Où la pile a été testée, et pourquoi

- **Sur le poste d'Amin**, Docker Desktop 29 (backend Docker VMM, WSL 2 indisponible) **construit** les 9 images DamLink en 176 s, mais **ne démarre aucun conteneur**, pas même `hello-world`. Le diagnostic, tiré des journaux de Docker Desktop et de Windows :
  - le service `vmcompute` (Hyper-V Host Compute Service) et le pilote `hvsocket` sont absents ;
  - Docker Desktop ne peut donc pas ouvrir son socket Hyper-V (« listening on vsock:4099 : réseau inactif ») ;
  - plusieurs redémarrages n'y ont rien changé.

  C'est une limite de l'installation de Windows sur ce poste, pas du projet.
- **Décision d'Amin (27/12)** : exécuter la pile dans **GitHub Codespaces**, une machine Linux hébergée par GitHub avec Docker, de 4 cœurs et 16 Go, décrite par `.devcontainer/devcontainer.json`.
  - Les images, le `docker-compose.yml`, `config-repo` et le realm sont **exactement ceux du dépôt** : seule la machine qui exécute Docker change.
  - Linux est d'ailleurs la plateforme native de Docker.
  - Les scripts de vérification existent en deux versions qui suivent la même logique : `.ps1` pour Windows, `.sh` pour Linux.
- **Résultats** (preuves dans `docs/verification/integration/`) :

  | Preuve | Résultat | Contenu |
  |---|---|---|
  | `D-verification.txt` | 43/43 | 13 conteneurs healthy, 8 applications dans Eureka, matrice de sécurité 401/403/200 de chaque service, 10 files RabbitMQ avec consommateur, DLQ vides |
  | `D-scenario.txt` | 34/34 | scénario DEMO-FINALE complet via la Gateway (voir ci-dessous) |
  | `D-persistance.txt` | 58/58 | arrêt propre des services H2, puis données intactes après redémarrage (voir ci-dessous) |

  - **Scénario** : pénurie, alerte de MS7 en 1 s, rendez-vous, prélèvement, analyse, entrée en stock, transfusion, quarantaine, et panne de MS5 (503, puis 201 17 s après son retour). Aucune erreur 500.
  - **Persistance** : `docker compose stop` arrête proprement MS1, MS2 et MS3 (code de sortie 143). Après `down` puis `up`, le realm, MS1, MS2, MS4 (40/40) et MS7 (1/1) sont intacts.
- **Un premier passage avait donné 56/57.** Deux défauts des **scripts de vérification** ont été corrigés avant validation :
  - le contrôle d'arrêt propre ne lisait que la fin du journal ;
  - le total paginé de MS4 et MS7 était lu au mauvais endroit, ce qui donnait un faux positif « null = null ».

  Aucun service n'a été modifié.

Le détail (fichiers, réseaux, volumes, variables, commandes, dépannage) est dans [RAPPORT-DOCKER.md](RAPPORT-DOCKER.md) et [docker/README.md](../../docker/README.md).

---

## 8. Résultats des tests et problèmes

### 8.1 Tests automatisés

Commande : `.\mvnw.cmd clean test` dans chaque projet, **sans aucun autre composant démarré**. Évolution du nombre de tests :

| Projet | Audit A (13/12) | Avant B8 | Après B8 (19/12) | Relancé le 21/12 | Échecs |
|---|---:|---:|---:|---:|---:|
| `eureka-server` | 1 | 1 | 1 | 1 | 0 |
| `config-server` | 2 | 2 | 2 | 2 | 0 |
| `gateway-service` | 4 | 43 | 43 | 43 | 0 |
| `_template-service` | 14 | 24 | 24 | 24 | 0 |
| MS1 `donor-service` | 25 | 150 | 188 | 188 | 0 |
| MS2 `collection-service` | 5 | 137 | 137 | 137 | 0 |
| MS3 `lab-service` | 46 | 86 | 110 | 110 | 0 |
| MS4 `stock-service` | 165 | 202 | 247 | 247 | 0 |
| MS5 `transfusion-service` | 8 | 82 | 82 | 82 | 0 |
| MS7 `geo-service` | 77 | 87 | 87 | 87 | 0 |
| **Total** | **347** | **814** | **921** | **921** | **0** |

Sources : [AUDIT-PHASE-A.md §3](../verification/audit/AUDIT-PHASE-A.md), [B8-tests.txt](../verification/integration/B8-tests.txt), [G2-EXECUTION.md §6](../verification/git/G2-EXECUTION.md). Le même total de 921 a été obtenu avant la publication ([C-publication.txt](../verification/integration/C-publication.txt)), dans le nouveau dossier ([C-deplacement.txt](../verification/integration/C-deplacement.txt)) et trois fois pendant le lot D, les 26 et 27/12 ([D-tests.txt](../verification/integration/D-tests.txt)) : le lot D ne change rien aux tests.

Remarques :

- la couverture a été multipliée par 2,65 pendant la phase B, surtout pour les services faibles à l'audit (MS2 : de 5 à 137 ; MS5 : de 8 à 82, avec des tests 401/403/200 par endpoint) ;
- pour MS4, l'attribut `tests` de Surefire vaut 0 sur deux classes `@Nested` : leurs cas sont comptés par les éléments `testcase` (209 + 38 = 247) ;
- [CLAUDE.md](../../CLAUDE.md) citait, comme seuil de non-régression, les valeurs de l'audit (165 tests pour MS4, 77 pour MS7) ; il a été corrigé pendant le lot D (247 et 87).

### 8.2 Vérifications fonctionnelles

| Vérification | Résultat | Preuve |
|---|---|---|
| Infrastructure I-0 à I-5 : routes, CORS, realm rejouable, idempotence, DLQ, délai de découverte, persistance H2, clone neuf | conforme | [infrastructure/README.md](../verification/infrastructure/README.md) |
| Routage : 46 endpoints de l'inventaire joignables via la Gateway, chacun avec le jeton du rôle prévu | 46 / 46 | [B3-routage.txt](../verification/integration/B3-routage.txt) |
| Sécurité par service : 401 sans jeton, 403 mauvais rôle, 200 bon rôle | conforme | [B6-securite.txt](../verification/integration/B6-securite.txt) |
| Circuits : des refus n'ouvrent pas le circuit, une vraie panne l'ouvre | conforme | [B6-circuits.txt](../verification/integration/B6-circuits.txt) |
| RabbitMQ : 10 files avec 1 consommateur, 10 DLQ vides après le scénario | conforme | [B8-scenario.txt](../verification/integration/B8-scenario.txt) |
| Scénario §19.3 complet via la Gateway, 0 ERROR, 0 réponse 500 | 0 KO | B8-scenario.txt |
| Commandes de DEMO-FINALE.md jouées telles quelles | codes attendus partout | B8-scenario.txt, partie E |
| Exécution réelle du 21/12 : 8 applications UP, health 200 sur 9 ports, 401 sans jeton via la Gateway | conforme ; **aucun appel avec jeton rejoué** (Keycloak ne répondait pas) | G2-EXECUTION.md §6 |
| Lot D, pile Docker (Codespaces) : conteneurs, Eureka, sécurité, RabbitMQ | 43/43 | [D-verification.txt](../verification/integration/D-verification.txt) |
| Lot D, scénario DEMO-FINALE contre la pile Docker | 34/34, 0 réponse 500 | [D-scenario.txt](../verification/integration/D-scenario.txt) |
| Lot D, arrêt propre des H2 et persistance après `down` puis `up` | 58/58 | [D-persistance.txt](../verification/integration/D-persistance.txt) |

Les preuves des phases de développement de MS4 (S-1, S-2) sont dans [docs/verification/stock-service/](../verification/stock-service/), celles de MS7 (G-1, G-2) dans [docs/verification/geo-service/](../verification/geo-service/).

### 8.3 Limites connues

D'après [ETAT-PROJET.md](../pilotage/ETAT-PROJET.md) et les contrats :

- **MySQL (XAMPP, MariaDB 10.4.32)** s'est figé une fois le 20/12 au premier démarrage (verrou interne InnoDB, sans lien établi avec le code) ; non reproduit ensuite. Procédure de démarrage, d'arrêt et de dépannage dans [DEMO-FINALE.md](../DEMO-FINALE.md).
- **Incident du 21/12, résolu** : IntelliJ lançait les services avec Java 26 ; après un arrêt forcé de MySQL, `damlink_stock` a été corrompue. Résolu en repassant à Java 17 et en recréant `damlink_stock` et `damlink_transfusion`.
- **Gateway et Keycloak injoignable** : la Gateway répond 500 au lieu de 503. Défaut antérieur au lot D, constaté pendant celui-ci ; sa correction est un lot séparé futur.
- **Docker sur le poste d'Amin** : les images s'y construisent, mais les conteneurs ne démarrent pas (Hyper-V incomplet) ; la pile s'exécute dans GitHub Codespaces (§7.3).
- **Pas de pattern Outbox** : un événement est perdu si RabbitMQ est arrêté au moment de la publication.
- **Sans Config Server**, les réglages RabbitMQ de nouvelle tentative et de DLQ sont absents : il faut toujours le démarrer avant les services.
- **Service appelé injoignable** : la réponse arrive après le TimeLimiter de 4 s.
- **`ignore-exceptions`** ne couvre que 400, 401, 403, 404 et 409.
- **Désactivation d'un donneur** : pas de réactivation en v1, rendez-vous existants non annulés.
- **Rendez-vous `PENDING_VERIFICATION`** : pas de re-vérification automatique auprès de MS1 ; le donneur annule et reprend rendez-vous.
- **Seuil critique par groupe, tous produits confondus** : du plasma peut masquer un manque de globules rouges du même groupe (contrat MS4 §6).
- **MS7** : compatibilité des globules rouges uniquement ; pas de sites de collecte proches ni de carte des stocks en v1.
- **Données de démonstration** : les analyses de démo de MS3 portent les `donationId` 1 à 4, comme les premiers dons réels de MS2 ; suivre une poche par son `bagCode`. Les données doivent être remises à zéro après chaque répétition (`docs/demo/remise-a-zero.ps1`).

### 8.4 Problèmes et décisions ouverts

- N5, N6 : commentaires et Javadoc périmés (MS3, MS4, MS7, modèle), sans effet fonctionnel.
- La version en ligne de la conception n'est pas mise à jour ; les écarts sont listés en tête de [conception-v2.md](../architecture/conception-v2.md).
- Décision ouverte 1 : `CollectionSite.type` et `Donation.collectedBy`, proposés dans `feature/ms2-contrat` et jamais codés ; abandon à confirmer (non bloquant).
- Décision ouverte 2 : le fichier `multi-master.info` de XAMPP, hors du dépôt, ouvre 4 canaux de réplication parasites ; aucun lien établi avec les blocages ; décision à Amin.
- Lot futur proposé : faire répondre la Gateway en 503 (et non 500) quand Keycloak est injoignable. Cela demande de modifier `gateway-service`, donc un lot de `PLAN-ACTION.md`.
- Mineur m5 accepté : packages de MS2 et MS5 (`entity/`, `enums/`, `feign/`) et Lombok hors entités, écarts à la structure du guide sans effet fonctionnel.

---

## 9. État actuel et recommandations

### 9.1 État actuel

| Élément | État |
|---|---|
| Infrastructure (Eureka, Config Server, Gateway, realm Keycloak, RabbitMQ) | en place |
| MS1, MS2, MS3, MS4, MS5, MS7 | API, règles métier, sécurité, événements et tests en place ; contrats validés |
| Modèle `_template-service` | en place |
| Événements | 8 événements, 10 files, chacune avec sa DLQ |
| Scénario §19.3 | complet, de bout en bout via la Gateway |
| Tests | 921 verts, 0 échec |
| Version publiée | tags `v1.0` (`456a876`) et `v1.0.1` (`c2a9645`, `main`) publiés sur `origin` (§6.8) |
| Front Angular | **non développé** : `frontend/damlink-web` ne contient qu'un `.gitkeep` ; l'API s'utilise avec Postman ou Swagger |
| Docker | **lot D validé** le 27/12 : 13 conteneurs, scénario complet et persistance prouvés dans GitHub Codespaces (§7.3) ; PR `feature/docker` → `develop` à fusionner par Amin |

### 9.2 Recommandations

Elles découlent des limites ci-dessus. Aucune n'est implémentée.

**Sécurité pour une mise en production**

- Retirer le client `damlink-postman` (Direct access grants) et les utilisateurs de démonstration ; n'utiliser que le flux Authorization Code + PKCE de `damlink-web`.
- Sortir tous les identifiants techniques (RabbitMQ, bases) des fichiers de configuration et les fournir par variables d'environnement ou un gestionnaire de secrets ; MySQL ne doit plus être utilisé avec `root` sans mot de passe.
- Lancer Keycloak en mode production (et non `start-dev`), avec HTTPS de bout en bout.
- Remplacer `ddl-auto=update` par des migrations versionnées (Flyway ou Liquibase).

**Fiabilité**

- Mettre en place le **pattern Outbox** pour ne plus perdre d'événement quand RabbitMQ est arrêté.
- Revenir aux délais Eureka par défaut en production (guide §7.3).
- Ajouter la re-vérification automatique des rendez-vous `PENDING_VERIFICATION` et la réactivation d'un donneur.
- Remplacer H2 par une base serveur pour MS1, MS2 et MS3 si le système dépasse le cadre du module.

**Observabilité**

- Traçage distribué (Micrometer Tracing) pour suivre une requête à travers la Gateway, Feign et RabbitMQ.
- Centralisation des journaux et des métriques Actuator (par exemple Prometheus et Grafana), avec des alertes sur les DLQ non vides.

**Industrialisation**

- **Intégration continue** (par exemple GitHub Actions) : `clean test` des 10 projets à chaque PR, puisque `develop` et `main` n'acceptent déjà que des PR.
- Automatiser le scénario §19.3 (collection Postman exécutée par Postman CLI) comme test de non-régression d'intégration : l'audit a montré que les tests unitaires seuls ne détectent pas les écarts entre services.
- Exécuter `docker compose up` et `docker/verifier-pile.sh` dans l'intégration continue (GitHub Actions, sous Linux) : ce sont les mêmes scripts que dans Codespaces.
- Publier les images sur Docker Hub (`DOCKERHUB_NAMESPACE`, `docker compose push`) : c'est prêt, mais pas fait sans le compte et l'accord d'Amin.

**Fonctionnel**

- Développer le **front Angular** : guide §2.2 prévoit que chaque membre code les écrans des rôles de son service, et qu'un membre assemble le squelette (routage, connexion Keycloak, intercepteur JWT).
- Seuils critiques par type de produit ; compatibilité plasma dans MS7 ; fonctions de MS7 non livrées (sites proches, carte des stocks).

---

## 10. Annexe : questions probables du jury

**1. Pourquoi une architecture microservices plutôt qu'un monolithe ?**
Chaque étape du parcours de la poche est une capacité métier autonome, avec ses données, son acteur et ses règles (conception §8). Six membres peuvent développer en parallèle contre des contrats, chaque service se construit, se teste et se redémarre seul, et chacun choisit la base adaptée (H2, MySQL, PostgreSQL). Le prix à payer : la cohérence entre services devient asynchrone, et il faut des mécanismes de résilience.

**2. Une base par service : comment garder la cohérence sans transaction distribuée ?**
Par des événements : un service enregistre son fait, puis le publie après commit ; les autres réagissent. La cohérence est **à terme** (*eventual consistency*). Pour qu'elle soit fiable : 3 tentatives puis DLQ, et consommateurs idempotents grâce à `processed_events`. Là où une incohérence serait dangereuse (commande, transfusion), on utilise un appel synchrone et on refuse en cas de doute.

**3. Comment choisissez-vous entre appel synchrone et événement ?**
Synchrone seulement si l'action ne peut pas continuer sans la réponse : confirmer un rendez-vous exige de savoir si le donneur est éligible. Tout ce qui est la conséquence d'un fait déjà accompli passe par un événement : un don enregistré entraîne une analyse. D'où 3 appels synchrones seulement, et 8 événements.

**4. Que se passe-t-il si MS5 tombe pendant une commande ?**
MS4 ne peut pas vérifier l'hôpital : après le timeout ou avec le circuit ouvert, la commande est refusée en 503 `REMOTE_UNAVAILABLE` et rien n'est créé. Quand MS5 revient, tout repart sans redémarrer d'autre service. C'est l'étape 6c de la démo (B8 : 503, puis 201 environ 24 s après la relance). C'est un choix de cohérence ; à l'inverse, la prise de rendez-vous choisit la disponibilité (`PENDING_VERIFICATION`).

**5. Pourquoi une réponse 403 ou 404 de l'appelé ne doit-elle pas ouvrir le circuit ?**
Parce que ce n'est pas une panne : le service a répondu. Si des refus légitimes comptaient comme des échecs, une série de 403 ouvrirait le circuit et bloquerait aussi les utilisateurs autorisés. Ces exceptions sont dans `ignore-exceptions`, et le repli les relaie (statut et `code`) au lieu de les transformer en 503. La preuve est dans B6-circuits.txt.

**6. Comment évitez-vous qu'un message soit traité deux fois ?**
RabbitMQ garantit « au moins une fois ». Chaque événement porte un `eventId` unique ; le consommateur l'enregistre dans `processed_events` dans **la même transaction** que son traitement, et ignore un `eventId` déjà vu. Si le traitement échoue, la transaction est annulée et l'`eventId` n'est pas enregistré : la nouvelle tentative est donc possible.

**7. Pourquoi publier après le commit, et quelle est la limite ?**
Pour ne jamais annoncer un fait qui n'a pas été enregistré (si la transaction échoue, rien n'est publié). La limite : si RabbitMQ est arrêté juste à ce moment, l'événement est perdu (journalisé en ERROR). Le *pattern Outbox*, qui écrit l'événement dans une table de la même transaction puis l'envoie plus tard, résoudrait ce cas ; il est hors périmètre.

**8. Comment la sécurité est-elle organisée ?**
Keycloak émet un JWT avec les rôles de realm et, pour un hôpital, le claim `hospital_id`. La Gateway valide le jeton ; chaque service le revalide (défense en profondeur), vérifie le rôle par `@PreAuthorize` sur chaque méthode, puis la **propriété** dans la couche service : un hôpital ne lit que ses commandes, un donneur que ses rendez-vous. L'identité vient toujours du jeton, jamais d'un paramètre. Le jeton est relayé dans les appels Feign.

**9. Comment empêchez-vous qu'une poche soit réservée deux fois ?**
Trois mécanismes dans MS4 : le verrou optimiste `@Version` sur l'unité et la commande (409 `CONCURRENT_UPDATE`), une contrainte d'unicité sur `order_line.unit_id` (409 `UNIT_ALREADY_RESERVED`), et une réservation FEFO « tout ou rien » dans une transaction. MySQL a été choisi pour MS4 précisément pour ces réservations concurrentes.

**10. Pourquoi PostgreSQL avec `cube` / `earthdistance` et pas PostGIS ?**
PostGIS était prévu, mais son installation était impossible sur le poste. `cube` et `earthdistance` sont livrées avec PostgreSQL et offrent un index GiST et un calcul de distance sur une sphère, suffisant pour un rayon de 10 km (écart de 0,1 à 0,5 %). L'API et les événements n'ont pas changé.

**11. Pourquoi MS6 a-t-il été retiré, et pourquoi garder le rôle `QUALITY_AGENT` ?**
MS6 a été retiré le 09/12 par décision d'équipe, avant d'être codé ; le périmètre est passé à 6 services, 3 appels synchrones et 8 événements. Le rôle `QUALITY_AGENT` est conservé parce que deux endpoints existants l'utilisent : la trace d'une unité dans MS5 et le détail d'un rendez-vous dans MS2.

**12. Les tests étaient verts à l'audit, et pourtant le scénario cassait. Qu'en avez-vous tiré ?**
347 tests passaient, mais chaque service simulait l'autre avec ses propres DTO : aucun test ne voyait que MS5 attendait `hospitalId` quand MS4 envoyait `deliveredToHospitalId`. D'où la méthode de la phase B : contrat d'abord, puis, pour chaque lot, des tests verts **et** une vérification réelle via la Gateway, prouvée dans un fichier. Le scénario complet B8 est la preuve finale.

**13. Comment avez-vous intégré le travail des coéquipiers sans perdre leur historique ?**
La version corrigée existait hors Git. Elle a été fusionnée dans `develop` par une fusion d'historiques non liés, puis les branches des coéquipiers ont été fusionnées avec la stratégie `-s ours` : leurs commits et leurs auteurs entrent dans l'historique, sans modifier le contenu. Avant toute suppression de branche, un tag `archive/<branche>` a été poussé ; aucun `push --force` ni réécriture d'historique.

**14. Le front n'est pas livré : comment démontrez-vous le système ?**
Toutes les fonctions sont exposées par l'API via la Gateway, documentées dans Swagger (bouton Authorize) et dans les contrats. La démonstration utilise un terminal PowerShell (`docs/demo/terminal-demo.ps1`) qui appelle la Gateway avec de vrais jetons Keycloak, ainsi que les consoles Eureka et RabbitMQ. Le front est la première recommandation fonctionnelle.

**15. Pourquoi Docker, et qu'apporte-t-il à DamLink ?**
Une seule commande, `docker compose up -d --build`, démarre les 13 composants : les bases, RabbitMQ, Keycloak avec son realm, Spring Cloud et les six services. Il n'y a rien à installer à part Docker, et tout part dans l'ordre grâce aux contrôles de santé. Chaque service garde sa propre base, et les bases sont isolées sur un réseau interne. Les données survivent aux redémarrages grâce aux volumes, comme le prouve `D-persistance.txt` (58/58).

**16. Dans un conteneur, comment les services se trouvent-ils ?**
`localhost` désigne le conteneur lui-même ; c'est la notion clé de l'atelier. Les adresses passent donc par les noms de service Docker (`eureka-server`, `rabbitmq`, `mariadb`…). Ces noms sont fournis par le profil Spring `docker` que sert le Config Server, sans toucher au code. Chaque service s'inscrit dans Eureka sous son nom, et la Gateway et Feign continuent d'utiliser `lb://<service>` comme en natif.

**17. Pourquoi la pile a-t-elle été testée dans GitHub Codespaces et pas sur le PC ?**
Sur ce poste, Docker Desktop construit les images mais ne peut démarrer aucun conteneur : des composants Hyper-V de Windows (`vmcompute`, `hvsocket`) sont absents, et plusieurs redémarrages n'y ont rien changé. Codespaces fournit une machine Linux avec Docker, la plateforme native des conteneurs. On y exécute **les mêmes images, le même compose et la même configuration**, construits depuis le même commit. Le résultat est donc représentatif du projet, pas du poste.
