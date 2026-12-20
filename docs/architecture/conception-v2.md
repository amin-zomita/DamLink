# DamLink — Conception des microservices (v2)

> Copie de travail exportée le 08/12/2026 depuis https://claude.ai/artifact/KihhYqZEUPJ5Aw45eJ7Gvw (la version en ligne fait foi).

> **Note du 18/12/2026 (lot B7b) : cette copie s'écarte de la version en ligne**, qui n'a pas été mise à jour, sur les points suivants. Pour ces points, cette copie, le guide et les contrats décrivent le projet réel.
> - **MS6 est retiré du périmètre** (décision d'équipe du 09/12/2026) : 6 microservices, 3 appels synchrones, 8 événements. Sa fiche et tout ce qui s'y rapporte sont conservés en annexe, en fin de document.
> - **Rôle `QUALITY_AGENT`** : conservé pour la trace d'une unité (MS5) et le détail d'un rendez-vous (MS2).
> - **MS7** : PostgreSQL 17 avec `cube` / `earthdistance` au lieu de PostGIS ; fiche alignée sur les endpoints réels (ni sites proches, ni carte des stocks en v1).
> - **`transfusion.reaction.reported`** : MS3 est le seul consommateur ; MS1 ne le consomme pas.
> - **Éligibilité** : MS2 appelle `GET /donors/me/eligibility` de MS1 ; le repli est décrit tel qu'il est codé (§6).
> - **Rôles** de quelques endpoints et acquittement des messages : alignés sur le code.
>
> Les contrats ([docs/contracts/](../contracts/)) donnent la liste complète des endpoints, des codes et des payloads.

2026-11-19 · @amin

DamLink suit le parcours d'une poche de sang, du donneur jusqu'au patient transfusé. La conception compte **six microservices** : cinq suivent les étapes du parcours (Donneurs, Collectes, Laboratoire, Stock, Transfusion) et un service commun traite les urgences géographiques. Chaque service possède ses données, sa base et ses règles métier.

## 1. Historique des validations

La conception actuelle intègre les retours de la professeure sur les versions précédentes. Le sujet, le parcours de la poche et cinq microservices sont validés ; seuls les services jugés trop légers ont été remplacés.

| Microservice proposé | Décision | Raison |
|---|---|---|
| Donneurs, Collectes, Laboratoire, Stock | Validés | Capacités métier claires du parcours |
| Géo-urgence (commun) | Validé | Technologie avancée justifiée par une vraie fonction |
| Transfusion | Validé | Fin du parcours : patient, transfusion, traçabilité donneur → patient |
| Demandes | Refusé | Simple couche devant le Stock ; les commandes des hôpitaux sont intégrées au Stock |
| Notifications | Refusé | Aucune donnée ni décision métier propre |
| Personnel | Refusé | Remplacé, sur proposition de la professeure, par le service devenu MS6, retiré depuis (annexe) |
| MS6 | Retiré le 09/12/2026 | Décision d'équipe (annexe) |

**Numérotation** : MS1 à MS5 sont les étapes de la poche, MS7 le service commun Géo-urgence (anciennement MS8). Le numéro MS6 n'est pas réattribué.

## 2. Vue d'ensemble

Cinq microservices suivent la poche étape par étape ; un service commun réagit aux événements du parcours. Chaque service répond à une seule question métier.

[schéma d'architecture : voir [infrastructure.md](infrastructure.md) ; celui du document en ligne montre encore MS6]

Les appels synchrones (OpenFeign) et les événements sont détaillés en section 5.

| # | Microservice | Question à laquelle il répond | Acteur principal | Base | Port |
|---|---|---|---|---|---|
| MS1 | donor-service — Donneurs | Qui est le donneur, et peut-il donner ? | Donneur | H2 | 8081 |
| MS2 | collection-service — Collectes | Quand et où le sang est-il prélevé ? | Agent de collecte | H2 | 8082 |
| MS3 | lab-service — Laboratoire | Le sang est-il sûr ? | Laborantin | H2 | 8083 |
| MS4 | stock-service — Stock | Où est chaque produit, et quel hôpital l'a commandé ? | Gestionnaire de stock | MySQL | 8084 |
| MS5 | transfusion-service — Transfusion | Qui a reçu le produit, et cela s'est-il bien passé ? | Hôpital | MySQL | 8085 |
| MS7 | geo-service — Géo-urgence (commun) | Quels donneurs compatibles sont proches d'une pénurie ? | Système, gestionnaire de stock | PostgreSQL 17 + `cube` / `earthdistance` | 8087 |

## 3. Acteurs et rôles Keycloak

Sept rôles dans le realm `damlink`. Ils servent au front (menus affichés) et aux microservices (401 sans jeton, 403 sans le rôle requis).

| Acteur | Rôle Keycloak | Ce qu'il fait |
|---|---|---|
| Donneur | `DONOR` | S'inscrit, prend rendez-vous, consulte son éligibilité et les alertes qui le concernent |
| Agent de collecte | `COLLECTION_AGENT` | Gère les créneaux, accueille les donneurs, enregistre les prélèvements et les ajournements |
| Laborantin | `LAB_TECHNICIAN` | Saisit les résultats, qualifie ou rejette les poches |
| Gestionnaire de stock | `STOCK_MANAGER` | Suit l'inventaire, prépare et délivre les commandes des hôpitaux, met une unité en quarantaine, clôture les alertes |
| Hôpital | `HOSPITAL` | Commande des produits, enregistre les transfusions et les réactions |
| Agent qualité | `QUALITY_AGENT` | Consulte la trace d'une unité transfusée (MS5) et le détail d'un rendez-vous (MS2) |
| Administrateur | `ADMIN` | Gère les campagnes, les sites et les hôpitaux ; accède à l'Actuator protégé |

Le front Angular (non développé) se connectera en OpenID Connect et enverra le jeton JWT à chaque requête. La Gateway et chaque microservice valident ce jeton ; les appels OpenFeign le transmettent.

## 4. Fiches des microservices

Toutes les routes passent par la Gateway sous `/api/v1`. Chaque service documente son API dans Swagger, renvoie ses erreurs au format Problem Details (400, 404, 409) et ne référence les données des autres services que par leur identifiant.

### MS1 · Donneurs — `donor-service` (H2, port 8081)

**Responsabilité** : identité du donneur, groupe sanguin, historique des dons et éligibilité (délai entre deux dons, ajournements). **Ne fait pas** : ni rendez-vous ni poches.

- **Données** : `Donor` (nom, CIN, e-mail, groupe sanguin, ville, position, dernier don, prochaine date d'éligibilité, statut) · `Deferral` (motif, période, permanent)
- **Règles** : CIN et e-mail uniques (409) · délai minimal entre deux dons, paramétré dans le Config Server · un donneur ajourné n'est pas éligible

| Méthode | URI | Rôle | Codes |
|---|---|---|---|
| POST | `/donors` | DONOR | 201, 400, 409 |
| GET | `/donors/me` | DONOR | 200, 404 |
| GET | `/donors/me/eligibility` | DONOR (appelé par MS2, jeton relayé) | 200, 404, 409 |
| GET | `/donors?bloodGroup=&city=` | COLLECTION_AGENT, ADMIN | 200 |
| GET | `/donors/{id}/eligibility` | COLLECTION_AGENT, ADMIN ; DONOR pour lui-même | 200, 403, 404 |
| POST | `/donors/{id}/deferrals` | COLLECTION_AGENT | 201, 404 |

### MS2 · Collectes — `collection-service` (H2, port 8082)

**Responsabilité** : campagnes, sites de collecte, créneaux, rendez-vous et acte de prélèvement. **Ne fait pas** : ne décide pas de l'éligibilité (il la demande à MS1).

- **Données** : `Campaign` · `CollectionSite` · `Slot` (capacité) · `Appointment` (statut : en attente, confirmé, annulé, effectué, absent) · `Donation` (code de poche unique, volume, date)
- **Règles** : créneau complet (409) · un seul rendez-vous à venir par donneur (409) · prélèvement uniquement sur un rendez-vous confirmé (409)

| Méthode | URI | Rôle | Codes |
|---|---|---|---|
| POST | `/campaigns` | ADMIN | 201, 400 |
| GET | `/sites/{id}/slots?date=` | Tous | 200, 404 |
| POST | `/appointments` | DONOR | 201, 409 |
| GET | `/appointments/{id}` | DONOR (le sien), COLLECTION_AGENT, QUALITY_AGENT | 200, 403, 404 |
| PATCH | `/appointments/{id}/status` | DONOR, COLLECTION_AGENT | 200, 409 |
| POST | `/donations` | COLLECTION_AGENT | 201, 409 |

### MS3 · Laboratoire — `lab-service` (H2, port 8083)

**Responsabilité** : résultats des tests de chaque poche et décision : qualifiée ou rejetée, avec motif. **Ne fait pas** : ne stocke pas les poches.

- **Données** : `Analysis` (code de poche, groupe confirmé, statut, motif de rejet) · `TestResult` (VIH, VHB, VHC, syphilis, hémoglobine)
- **Règles** : décision impossible si un résultat manque (409) · une analyse décidée n'est plus modifiable (409)

| Méthode | URI | Rôle | Codes |
|---|---|---|---|
| GET | `/analyses?status=PENDING` | LAB_TECHNICIAN | 200 |
| GET | `/analyses/{id}` | LAB_TECHNICIAN | 200, 404 |
| PUT | `/analyses/{id}/results` | LAB_TECHNICIAN | 200, 400, 409 |
| PATCH | `/analyses/{id}/decision` | LAB_TECHNICIAN | 200, 409 |

### MS4 · Stock — `stock-service` (MySQL, port 8084)

**Responsabilité** : inventaire des produits qualifiés par centre, péremption, commandes des hôpitaux, réservation et délivrance. **Ne fait pas** : ne gère ni les patients ni les transfusions.

- **Données** : `StorageCenter` · `BloodUnit` (code, groupe, type de produit, péremption, statut : disponible, réservé, délivré, transfusé, en quarantaine, périmé, détruit ; champ `version` pour le verrou optimiste) · `HospitalOrder` (hôpital, groupe, quantité, urgence, statut) · `OrderLine` · `StockMovement`
- **Règles** : stock insuffisant (409) · une unité périmée ou en quarantaine ne peut pas être délivrée (409) · une unité n'est jamais réservée deux fois (verrou optimiste) · seuil critique par groupe, paramétré dans le Config Server

| Méthode | URI | Rôle | Codes |
|---|---|---|---|
| GET | `/units?bloodGroup=&status=` | STOCK_MANAGER | 200 |
| GET | `/units/{code}` | STOCK_MANAGER ; HOSPITAL pour une unité qui lui a été délivrée (appelé par MS5) | 200, 403, 404 |
| POST | `/orders` | HOSPITAL | 201, 409 |
| GET | `/orders/{id}` | HOSPITAL (la sienne), STOCK_MANAGER | 200, 403, 404 |
| PATCH | `/orders/{id}/status` | STOCK_MANAGER ; HOSPITAL pour annuler la sienne | 200, 409 |
| PATCH | `/units/{code}/status` | STOCK_MANAGER | 200, 409 |

### MS5 · Transfusion — `transfusion-service` (MySQL, port 8085)

**Responsabilité** : hôpitaux, patients (anonymisés), transfusions et réactions indésirables ; traçabilité unité → patient. **Ne fait pas** : ne gère pas l'inventaire.

- **Données** : `Hospital` · `Patient` (référence anonyme, groupe sanguin) · `Transfusion` (patient, code d'unité, date, infirmier) · `AdverseReaction` (type, gravité, description)
- **Règles** : groupe de l'unité incompatible avec le patient (409) · unité non délivrée à cet hôpital (409) · une unité n'est transfusée qu'une fois (409)

| Méthode | URI | Rôle | Codes |
|---|---|---|---|
| POST | `/hospitals` | ADMIN | 201, 409 |
| GET | `/hospitals/{id}` | HOSPITAL (le sien), STOCK_MANAGER, ADMIN | 200, 403, 404 |
| POST | `/patients` | HOSPITAL | 201, 400 |
| POST | `/transfusions` | HOSPITAL | 201, 409 |
| GET | `/patients/{id}/transfusions` | HOSPITAL | 200, 403, 404 |
| POST | `/transfusions/{id}/reactions` | HOSPITAL | 201, 404 |
| GET | `/transfusions/units/{code}/trace` | ADMIN, QUALITY_AGENT | 200, 404 |

### MS7 · Géo-urgence — `geo-service` (PostgreSQL 17 + `cube` / `earthdistance`, port 8087, commun)

**Responsabilité** : recherche spatiale des donneurs compatibles et éligibles autour d'un centre en pénurie, alertes d'urgence. C'est le service de technologie avancée. **Ne fait pas** : ne possède pas les profils ; il garde une copie de lecture alimentée par les événements de MS1. Les sites de collecte proches et la carte des stocks, prévus à l'origine, ne sont pas dans la v1.

- **Données** : `DonorLocation` (identifiant, groupe, éligible, latitude, longitude) · `EmergencyAlert` (centre, groupe, rayon, statut) · `AlertRecipient` (donneurs trouvés)
- **Règles** : seuls les donneurs éligibles et compatibles sont retenus · rayon par défaut de 10 km, paramétré dans le Config Server · une seule alerte ouverte par centre et par groupe

| Méthode | URI | Rôle | Codes |
|---|---|---|---|
| GET | `/geo/donors/nearby?lat=&lon=&radiusKm=&bloodGroup=` | STOCK_MANAGER, COLLECTION_AGENT, ADMIN | 200, 400 |
| GET | `/geo/alerts?status=OPEN` | STOCK_MANAGER, COLLECTION_AGENT, ADMIN | 200 |
| GET | `/geo/alerts/{id}` | STOCK_MANAGER, COLLECTION_AGENT, ADMIN | 200, 404 |
| GET | `/geo/alerts/me` | DONOR | 200 |
| PATCH | `/geo/alerts/{id}/status` | STOCK_MANAGER, ADMIN | 200, 409 |

Comme il n'y a pas de service de notifications, le donneur consulte lui-même les alertes qui le concernent (`/geo/alerts/me`).

## 5. Communication entre microservices

La règle de choix : un appel **synchrone (OpenFeign + Resilience4j)** seulement quand l'action en cours ne peut pas continuer sans la réponse ; tout ce qui est la conséquence d'un fait déjà accompli passe en **asynchrone (RabbitMQ, exchange topic `damlink.events`)**. Les services sont découverts par Eureka (`lb://...`) et le jeton JWT est relayé dans les appels Feign.

### Appels synchrones (3)

| Appelant → appelé | Endpoint appelé | Pourquoi synchrone |
|---|---|---|
| MS2 Collectes → MS1 Donneurs | GET /donors/me/eligibility | Le rendez-vous n'est confirmé que si le donneur est éligible ; MS2 reçoit aussi le `donorId` |
| MS4 Stock → MS5 Transfusion | GET /hospitals/{id} | Une commande n'est acceptée que pour un hôpital existant (interrupteur, désactivé par défaut) |
| MS5 Transfusion → MS4 Stock | GET /units/{code} | La transfusion n'est enregistrée que si l'unité a été délivrée à cet hôpital et qu'elle est compatible |

### Événements asynchrones (8)

| Événement | Producteur | Consommateurs | Effet |
|---|---|---|---|
| donor.registered, donor.updated | MS1 | MS7 | Mise à jour de la copie de localisation des donneurs |
| donor.eligibility.changed | MS1 | MS7 | Le donneur entre ou sort des recherches d'urgence |
| donation.collected | MS2 | MS3, MS1 | MS3 crée l'analyse ; MS1 calcule la prochaine date d'éligibilité |
| bag.qualified | MS3 | MS4 | L'unité entre en stock avec sa date de péremption |
| bag.rejected | MS3 | MS1 | Ajournement du donneur si le motif est médical |
| stock.level.critical | MS4 | MS7 | MS7 recherche les donneurs compatibles proches et crée une alerte |
| transfusion.recorded | MS5 | MS4 | L'unité passe au statut « transfusée » |
| transfusion.reaction.reported | MS5 | MS3 | MS3 marque l'analyse de l'unité à réexaminer |

MS1 ne consomme pas `transfusion.reaction.reported` : MS5 ne connaît pas le donneur et un consommateur n'appelle aucun service. L'ajournement après une réaction est saisi par un agent de collecte.

**Fiabilité des événements** : files durables, acquittement après traitement, trois tentatives puis file d'erreurs (DLQ). Les consommateurs sont idempotents : chaque événement porte un `eventId`, mémorisé par le consommateur pour ne jamais traiter deux fois le même message.

## 6. Résilience

Chaque appel synchrone a un timeout et un circuit breaker (Resilience4j) avec un comportement de repli défini. Les événements déjà publiés attendent dans RabbitMQ tant que leur consommateur est arrêté. Limite : sans Outbox, un événement est perdu si RabbitMQ lui-même est arrêté au moment de la publication.

### Si le service appelé ne répond pas

| Appel | Comportement de repli |
|---|---|
| Collectes → Donneurs | Le rendez-vous est créé « en attente de vérification », sans `donorId`. Il ne peut être ni confirmé ni suivi d'un prélèvement : le donneur annule et reprend rendez-vous quand MS1 répond |
| Stock → Transfusion (hôpital) | La commande est refusée avec un message clair (503) : on n'accepte pas une commande pour un hôpital non vérifié |
| Transfusion → Stock (unité) | La transfusion n'est pas enregistrée (503) : une transfusion ne doit jamais être tracée sans contrôle de compatibilité |

Une réponse 4xx du service appelé n'est pas une panne : elle est relayée ou traduite en erreur métier, jamais en 503.

### Si un microservice tombe

| Service arrêté | Ce qui continue | Ce qui attend |
|---|---|---|
| MS1 Donneurs | Stock, transfusions | Inscriptions ; les rendez-vous passent en attente de vérification |
| MS2 Collectes | Laboratoire, stock, transfusions | Nouveaux rendez-vous et prélèvements |
| MS3 Laboratoire | Collectes | Les donation.collected attendent dans la file |
| MS4 Stock | Collectes, laboratoire | Commandes et transfusions ; les bag.qualified attendent |
| MS5 Transfusion | Tout le parcours amont | Enregistrement des transfusions, et nouvelles commandes si la vérification de l'hôpital est activée |
| MS7 Géo-urgence | Tout le parcours | Les stock.level.critical attendent dans la file |

Le stock et les transfusions privilégient la **cohérence** : on refuse plutôt que de risquer une erreur. La prise de rendez-vous privilégie la **disponibilité** : elle est enregistrée même si MS1 est arrêté, et le contrôle se fait plus tard. C'est l'application directe du théorème CAP vu en cours.

## 7. Architecture technique

Le front Angular appellera uniquement la Gateway, qui route vers les microservices découverts par Eureka. Le démarrage de l'ensemble avec Docker Compose, prévu par la stack imposée, n'est pas réalisé : les composants se lancent en local (README racine).

| Composant | Technologie | Port | Rôle |
|---|---|---|---|
| Front-end | Angular (non développé) | 4200 | Interface des 7 rôles |
| API Gateway | Spring Cloud Gateway | 8090 | Point d'entrée unique, routage lb://, validation du jeton JWT |
| Eureka | Spring Cloud Netflix Eureka | 8761 | Registre et découverte des services |
| Config Server | Spring Cloud Config | 8888 | Paramètres métier : délai entre deux dons, ajournement après rejet, seuils de stock, durées de conservation, rayon d'alerte |
| Keycloak | Keycloak 26 | 8089 | Authentification OpenID Connect, 7 rôles (realm `damlink`) |
| RabbitMQ | RabbitMQ + console de gestion | 5672, 15672 | Bus d'événements, files d'erreurs |
| MS1 à MS5, MS7 | Spring Boot 3.5, Spring Data, OpenFeign, Resilience4j, springdoc | 8081 à 8085, 8087 | Logique métier, une base chacun |

Ports : la Gateway passe de 8080 à 8090 et Keycloak de 8180 à 8089, comme dans les ateliers (8080 est occupé sur certains postes, et la même instance Keycloak peut héberger le realm `damlink`).

### Routes de la Gateway et bases

| Microservice | Préfixes routés | Base | Justification de la base |
|---|---|---|---|
| MS1 Donneurs | /api/v1/donors/** | H2 | Imposée par la présentation du projet |
| MS2 Collectes | /api/v1/campaigns/**, /sites/**, /slots/**, /appointments/**, /donations/** | H2 | Imposée |
| MS3 Laboratoire | /api/v1/analyses/** | H2 | Imposée |
| MS4 Stock | /api/v1/units/**, /orders/**, /centers/** | MySQL | Réservations concurrentes : base transactionnelle et verrou optimiste |
| MS5 Transfusion | /api/v1/hospitals/**, /patients/**, /transfusions/** | MySQL | Traçabilité à conserver durablement |
| MS7 Géo-urgence | /api/v1/geo/** | PostgreSQL 17 + `cube` / `earthdistance` | Index spatial (GiST), recherche dans un rayon ; PostGIS était prévu mais inutilisable sur le poste |

## 8. Pourquoi ce découpage est solide

Chaque microservice passe les quatre critères d'une capacité métier autonome : ses données n'appartiennent à aucun autre service, il a son propre acteur, il applique ses propres règles et d'autres services en dépendent ou réagissent à ses événements.

| Microservice | Données propres | Acteur propre | Règles propres (exemple) | Lié à |
|---|---|---|---|---|
| MS1 Donneurs | Donneurs, ajournements | Donneur | Délai minimal entre deux dons | MS2, MS3, MS7 |
| MS2 Collectes | Campagnes, créneaux, rendez-vous, prélèvements | Agent de collecte | Créneau complet | MS1, MS3 |
| MS3 Laboratoire | Analyses, résultats | Laborantin | Pas de décision sans tous les résultats | MS1, MS2, MS4, MS5 |
| MS4 Stock | Unités, commandes, mouvements | Gestionnaire de stock | Jamais deux réservations de la même unité | MS3, MS5, MS7 |
| MS5 Transfusion | Hôpitaux, patients, transfusions, réactions | Hôpital | Compatibilité de groupe obligatoire | MS3, MS4 |
| MS7 Géo-urgence | Positions, alertes | Système, gestionnaire de stock | Donneurs éligibles et compatibles uniquement | MS1, MS4 |

## 9. Points à décider par l'équipe

- Attribuer chaque microservice à un responsable (validé le 08/12 : Amin, chef d'équipe, prend MS4 Stock et coordonne l'infrastructure ; MS1 : Ismail Hajali, MS2 : Nidhal Gouader, MS3 : Mohamed Nasri, MS5 : Anis Bouattay, confirmé le 20/12)
- Désigner un coordinateur pour le service commun MS7 et pour l'infrastructure partagée (Gateway, Eureka, Config Server, Keycloak, RabbitMQ)
- Décider de Docker : la stack prévoit Docker Compose, mais Docker n'est pas installé sur tous les postes ; développement en local d'abord, Docker Compose pour la démonstration finale
- Mettre à jour les livrables après validation : présentation, schéma d'architecture et version en ligne de ce document

---

## Annexe — Historique : MS6 Réclamations & Feedback (retiré le 09/12/2026)

> Contenu d'origine de la conception du 08/12/2026, conservé pour mémoire. **Rien de ce qui suit n'est implémenté.** Le service, sa configuration et sa route Gateway ont été supprimés ; la mise en quarantaine d'une unité se fait par `PATCH /units/{code}/status` (MS4).

### A. Décisions et numérotation

La conception du 08/12 comptait sept microservices, dont deux services transverses : Réclamations & Feedback (qualité de service) et Géo-urgence. Mise à jour du 08/12/2026 : Réclamations et Feedback sont fusionnés en un seul microservice, MS6.

| Microservice proposé | Décision | Raison |
|---|---|---|
| Personnel | Refusé | Remplacé, sur proposition de la professeure, par Réclamations et Feedback |
| Réclamations, Feedback (deux services) | Retenus le 25/11 | Proposés par la professeure |
| **Réclamations & Feedback (un service)** | **Fusion décidée par l'équipe le 08/12** | Même acteur (agent qualité), même finalité (qualité de service) et une boucle qui les relie en permanence ; séparés, Feedback restait léger et les deux services échangeaient des événements entre eux |
| Réclamations & Feedback | **Retiré le 09/12** | Décision d'équipe |

Numérotation d'alors : MS1 à MS5 les étapes de la poche, MS6 le service qualité, MS7 le service commun (anciennement MS8) ; six services individuels pour six membres, plus un service commun.

| # | Microservice | Question à laquelle il répond | Acteur principal | Base | Port |
|---|---|---|---|---|---|
| MS6 | quality-service — Réclamations & Feedback | Quel problème a été signalé, comment a-t-il été résolu, et les usagers sont-ils satisfaits ? | Agent qualité ; donneur et hôpital | MongoDB | 8086 |

Rôles prévus : l'agent qualité (`QUALITY_AGENT`) prend en charge et résout les réclamations et suit les indicateurs de satisfaction ; le donneur et l'hôpital donnent leur avis et déposent des réclamations.

### B. Fiche MS6 · Réclamations & Feedback — `quality-service` (MongoDB, port 8086)

**Responsabilité** : la qualité de service vue par les usagers, de bout en bout. Deux volets dans un même service : les **réclamations** formelles des donneurs et des hôpitaux, suivies par un agent qualité jusqu'à leur résolution (rendez-vous non honoré, attente excessive, unité non conforme, commande incomplète) ; les **avis de satisfaction** recueillis après une expérience réelle (don effectué, commande livrée, réclamation résolue), agrégés en indicateurs par site, campagne et centre. **Ne fait pas** : ne modifie pas les données des autres services ; il émet des événements.

Organisation interne : deux modules, `complaint` et `feedback`, qui partagent la sécurité, la configuration et la connexion au bus. Ils se parlent par appels internes : la boucle qualité ne passe plus par RabbitMQ.

**Données** (collections MongoDB) :

- `complaints` : référence (REC-2026-0001), auteur (identifiant et type : donneur ou hôpital), catégorie (accueil, rendez-vous, qualité d'un produit, commande, autre), objet concerné (type et identifiant), description, priorité, statut, agent assigné, date limite, origine (manuelle ou avis négatif) ; **embarqués** dans le document : messages, historique des statuts, résolution ; champ `version` pour le verrou optimiste
- `feedback_invitations` : auteur, contexte (don, commande, réclamation), référence, date d'expiration, utilisée ou non
- `feedbacks` : auteur, contexte, références (site, campagne, centre, commande ou réclamation), note globale de 1 à 5, notes par critère, commentaire, date. Critères selon le contexte : un don est noté sur l'accueil, l'attente, la propreté et le personnel ; une commande sur le délai, la conformité et la communication ; une réclamation sur la rapidité et la qualité de la réponse
- `processed_events` : identifiants des événements déjà traités (idempotence)

**Pourquoi MongoDB** : une réclamation est un dossier autonome avec ses messages et son historique, lu et mis à jour d'un bloc (un document, écriture atomique) ; les avis n'ont pas la même structure selon le contexte ; les indicateurs des deux volets se calculent avec le pipeline d'agrégation. Deux index uniques partiels garantissent « une seule réclamation ouverte par auteur et par objet » et « un seul avis par invitation ».

**Règles — réclamations** :

- circuit imposé : ouverte → en cours → résolue ou rejetée → clôturée ; toute autre transition est refusée (409)
- résolution ou rejet impossibles sans texte de résolution (409)
- un auteur ne réclame que sur un objet qui le concerne : son propre rendez-vous (vérifié auprès de Collectes), une commande de son hôpital (vérifié auprès de Stock), sinon 403
- une seule réclamation ouverte par auteur et par objet (409)
- date limite selon la priorité (critique 24 h, haute 48 h, normale 5 jours, valeurs du Config Server) ; une tâche planifiée fait monter la priorité d'une réclamation en retard
- une réclamation sur la qualité d'une unité est automatiquement critique et déclenche sa mise en quarantaine (`complaint.unit.reported`)

**Règles — avis** :

- un avis n'est accepté qu'avec une invitation valide, donc après une expérience réelle, sinon 403
- un seul avis par invitation (409) ; avis modifiable pendant 7 jours, puis figé (409) ; notes entre 1 et 5 (400)
- **boucle qualité, interne au service** : une note globale inférieure ou égale à 2 ouvre automatiquement une réclamation (origine « avis négatif ») ; une réclamation résolue crée une invitation à noter son traitement

| Méthode | URI | Rôle | Codes |
|---|---|---|---|
| POST | /complaints | DONOR, HOSPITAL | 201, 400, 403, 409 |
| GET | /complaints/me | DONOR, HOSPITAL | 200 |
| GET | /complaints?status=&priority=&category= | QUALITY_AGENT | 200 |
| GET | /complaints/{id} | Auteur, QUALITY_AGENT | 200, 403, 404 |
| PATCH | /complaints/{id}/assignment | QUALITY_AGENT | 200, 409 |
| PATCH | /complaints/{id}/status | QUALITY_AGENT ; auteur pour la clôture | 200, 409 |
| POST | /complaints/{id}/messages | Auteur, QUALITY_AGENT | 201, 403 |
| GET | /complaints/stats | QUALITY_AGENT, ADMIN | 200 |
| GET | /feedbacks/invitations/me | DONOR, HOSPITAL | 200 |
| POST | /feedbacks | DONOR, HOSPITAL | 201, 400, 403, 409 |
| GET | /feedbacks/me | DONOR, HOSPITAL | 200 |
| PUT | /feedbacks/{id} | Auteur | 200, 403, 409 |
| GET | /feedbacks?context=&siteId= | QUALITY_AGENT, ADMIN | 200 |
| GET | /feedbacks/stats?siteId=&campaignId= | QUALITY_AGENT, ADMIN | 200 |

### C. Appels synchrones et événements retirés

| Appelant → appelé | Endpoint appelé | Pourquoi synchrone |
|---|---|---|
| MS6 Réclamations & Feedback → MS2 Collectes | GET /appointments/{id} | Un donneur ne réclame que sur son propre rendez-vous |
| MS6 Réclamations & Feedback → MS4 Stock | GET /orders/{id} | Un hôpital ne réclame que sur sa propre commande |

| Événement | Producteur | Consommateur | Effet |
|---|---|---|---|
| donation.collected (toujours publié, sans MS6) | MS2 | MS6 | MS6 crée l'invitation à donner un avis |
| order.delivered (supprimé) | MS4 | MS6 | Invitation de l'hôpital à noter la commande |
| complaint.unit.reported (supprimé) | MS6 | MS4 | L'unité concernée est mise en quarantaine |

**La boucle qualité était interne à MS6** : un avis très négatif ouvre une réclamation, et une réclamation résolue crée une invitation à noter son traitement. Les événements plus anciens `feedback.negative` et `complaint.resolved` avaient déjà disparu du bus lors de la fusion : c'étaient de simples appels entre les modules `feedback` et `complaint` du même service, dans la même base.

### D. Résilience, route et base

- **Repli Réclamations → Collectes ou Stock** : la réclamation est enregistrée « à vérifier » ; l'agent qualité contrôle l'objet concerné avant de la prendre en charge.
- **MS6 arrêté** : tout le parcours continue ; les donation.collected et order.delivered qui lui sont destinés attendent, les invitations sont créées au redémarrage. Réclamations et avis continuent quand MS1 est arrêté, et les avis quand MS4 est arrêté.
- **CAP** : Réclamations & Feedback privilégie la **disponibilité** : une réclamation ou un avis traité en retard n'a pas de conséquence grave.
- **Config Server** : délais de traitement des réclamations.

| Microservice | Préfixes routés | Base | Justification de la base |
|---|---|---|---|
| MS6 Réclamations & Feedback | /api/v1/complaints/**, /feedbacks/** | MongoDB | Dossiers autonomes avec messages et historique embarqués, avis de structure variable, agrégations |

### E. Pourquoi Réclamations et Feedback formaient un seul service

| Microservice | Données propres | Acteur propre | Règles propres (exemple) | Lié à |
|---|---|---|---|---|
| MS6 Réclamations & Feedback | Réclamations, invitations, avis | Agent qualité | Circuit de traitement imposé ; un avis par expérience réelle | MS2, MS4 |

| Critère | Constat |
|---|---|
| Finalité métier | Une seule capacité : la qualité de service perçue par les donneurs et les hôpitaux |
| Acteur | Le même agent qualité traite les réclamations et suit les indicateurs de satisfaction |
| Couplage | Les deux volets se déclenchaient l'un l'autre en permanence (avis négatif → réclamation → invitation) : deux événements réseau en moins, plus de cohérence à terme entre eux |
| Taille | Séparé, Feedback était un service léger, le type de service que la professeure a déjà refusé ; fusionnés, MS6 a un vrai périmètre (14 endpoints, deux cycles de vie, tâche planifiée, agrégations) |
| Équipe | Six services individuels pour six membres, plus le service commun : la répartition devient naturelle |
| Ce qu'on garde séparé | Deux modules internes (`complaint`, `feedback`) avec leurs propres collections et règles : le code reste lisible et chacun peut évoluer sans casser l'autre |

Le service restait conforme aux quatre critères : ses données n'appartiennent qu'à lui, il a son acteur (l'agent qualité), ses règles (circuit de traitement, invitation obligatoire) et il est relié au parcours par deux appels synchrones et trois événements.

### F. Points de décision devenus sans objet

La fusion réglait la répartition : six services individuels (MS1 à MS6) pour six membres, et un service commun (MS7 Géo-urgence). Restaient à valider :

- Informer la professeure de la fusion Réclamations & Feedback et de la nouvelle numérotation (MS7 = Géo-urgence)
- Confirmer MongoDB pour MS6 (à la place de MySQL + MongoDB)
