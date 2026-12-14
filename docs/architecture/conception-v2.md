# DamLink — Conception des microservices (v2)

> Copie de travail exportée le 08/12/2026 depuis https://claude.ai/artifact/KihhYqZEUPJ5Aw45eJ7Gvw (la version en ligne fait foi).

2026-11-19 · @amin

DamLink suit le parcours d'une poche de sang, du donneur jusqu'au patient transfusé. La conception retenue compte **sept microservices** : cinq suivent les étapes du parcours (Donneurs, Collectes, Laboratoire, Stock, Transfusion) et deux services transverses traitent la qualité de service (Réclamations & Feedback) et les urgences géographiques. Chaque service possède ses données, sa base et ses règles métier. Mise à jour du 08/12/2026 : Réclamations et Feedback sont fusionnés en un seul microservice, MS6.

## 1. Historique des validations

La conception actuelle intègre les retours de la professeure sur les versions précédentes. Le sujet, le parcours de la poche et cinq microservices sont validés ; seuls les services jugés trop légers ont été remplacés.

| Microservice proposé | Décision | Raison |
|---|---|---|
| Donneurs, Collectes, Laboratoire, Stock | Validés | Capacités métier claires du parcours |
| Géo-urgence (commun) | Validé | Technologie avancée justifiée par une vraie fonction |
| Transfusion | Validé | Fin du parcours : patient, transfusion, traçabilité donneur → patient |
| Demandes | Refusé | Simple couche devant le Stock ; les commandes des hôpitaux sont intégrées au Stock |
| Notifications | Refusé | Aucune donnée ni décision métier propre |
| Personnel | Refusé | Remplacé, sur proposition de la professeure, par Réclamations et Feedback |
| Réclamations, Feedback (deux services) | Retenus le 25/11 | Proposés par la professeure |
| **Réclamations & Feedback (un service)** | **Fusion décidée par l'équipe le 08/12** | Même acteur (agent qualité), même finalité (qualité de service) et une boucle qui les relie en permanence ; séparés, Feedback restait léger et les deux services échangeaient des événements entre eux |

**Numérotation** : MS1 à MS5 sont les étapes de la poche, MS6 le service qualité (Réclamations & Feedback), MS7 le service commun Géo-urgence (anciennement MS8). Six services individuels pour six membres, plus un service commun.

## 2. Vue d'ensemble

Cinq microservices suivent la poche étape par étape ; deux services transverses réagissent aux événements du parcours. Chaque service répond à une seule question métier.

[schéma d'architecture : voir le document en ligne]

Les flèches suivent la poche d'une étape à l'autre ; les pointillés relient chaque service au bus RabbitMQ. Les appels synchrones (OpenFeign) sont détaillés en section 5.

| # | Microservice | Question à laquelle il répond | Acteur principal | Base | Port |
|---|---|---|---|---|---|
| MS1 | donor-service — Donneurs | Qui est le donneur, et peut-il donner ? | Donneur | H2 | 8081 |
| MS2 | collection-service — Collectes | Quand et où le sang est-il prélevé ? | Agent de collecte | H2 | 8082 |
| MS3 | lab-service — Laboratoire | Le sang est-il sûr ? | Laborantin | H2 | 8083 |
| MS4 | stock-service — Stock | Où est chaque produit, et quel hôpital l'a commandé ? | Gestionnaire de stock | MySQL | 8084 |
| MS5 | transfusion-service — Transfusion | Qui a reçu le produit, et cela s'est-il bien passé ? | Hôpital | MySQL | 8085 |
| MS6 | quality-service — Réclamations & Feedback | Quel problème a été signalé, comment a-t-il été résolu, et les usagers sont-ils satisfaits ? | Agent qualité ; donneur et hôpital | MongoDB | 8086 |
| MS7 | geo-service — Géo-urgence (commun) | Quels donneurs compatibles sont proches d'une pénurie ? | Système, administrateur | PostgreSQL + PostGIS | 8087 |

## 3. Acteurs et rôles Keycloak

Sept rôles dans le realm `damlink`. Ils servent au front (menus affichés) et aux microservices (401 sans jeton, 403 sans le rôle requis).

| Acteur | Rôle Keycloak | Ce qu'il fait |
|---|---|---|
| Donneur | `DONOR` | S'inscrit, prend rendez-vous, donne son avis, dépose une réclamation |
| Agent de collecte | `COLLECTION_AGENT` | Gère les créneaux, accueille les donneurs, enregistre les prélèvements |
| Laborantin | `LAB_TECHNICIAN` | Saisit les résultats, qualifie ou rejette les poches |
| Gestionnaire de stock | `STOCK_MANAGER` | Suit l'inventaire, prépare et délivre les commandes des hôpitaux |
| Hôpital | `HOSPITAL` | Commande des produits, enregistre les transfusions, donne son avis, dépose une réclamation |
| Agent qualité | `QUALITY_AGENT` | Prend en charge et résout les réclamations, suit les indicateurs de satisfaction |
| Administrateur | `ADMIN` | Gère les campagnes, les centres, les hôpitaux et les paramètres |

Le front Angular se connecte en OpenID Connect et envoie le jeton JWT à chaque requête. La Gateway et chaque microservice valident ce jeton ; les appels OpenFeign le transmettent.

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
| GET | `/donors?bloodGroup=&city=` | COLLECTION_AGENT, ADMIN | 200 |
| GET | `/donors/{id}/eligibility` | COLLECTION_AGENT, interne | 200, 404 |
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
| GET | `/appointments/{id}` | DONOR, COLLECTION_AGENT, interne | 200, 403, 404 |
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
| GET | `/units/{code}` | STOCK_MANAGER, interne | 200, 404 |
| POST | `/orders` | HOSPITAL | 201, 409 |
| GET | `/orders/{id}` | HOSPITAL, STOCK_MANAGER, interne | 200, 403, 404 |
| PATCH | `/orders/{id}/status` | STOCK_MANAGER | 200, 409 |
| PATCH | `/units/{code}/status` | STOCK_MANAGER | 200, 409 |

### MS5 · Transfusion — `transfusion-service` (MySQL, port 8085)

**Responsabilité** : hôpitaux, patients (anonymisés), transfusions et réactions indésirables ; traçabilité donneur → unité → patient. **Ne fait pas** : ne gère pas l'inventaire.

- **Données** : `Hospital` · `Patient` (référence anonyme, groupe sanguin) · `Transfusion` (patient, code d'unité, date, infirmier) · `AdverseReaction` (type, gravité, description)
- **Règles** : groupe de l'unité incompatible avec le patient (409) · unité non délivrée à cet hôpital (409) · une unité n'est transfusée qu'une fois (409)

| Méthode | URI | Rôle | Codes |
|---|---|---|---|
| POST | `/hospitals` | ADMIN | 201, 409 |
| GET | `/hospitals/{id}` | Tous, interne | 200, 404 |
| POST | `/patients` | HOSPITAL | 201, 400 |
| POST | `/transfusions` | HOSPITAL | 201, 409 |
| GET | `/patients/{id}/transfusions` | HOSPITAL | 200, 403, 404 |
| POST | `/transfusions/{id}/reactions` | HOSPITAL | 201, 404 |
| GET | `/transfusions/units/{code}/trace` | ADMIN, QUALITY_AGENT | 200, 404 |

### MS6 · Réclamations & Feedback — `quality-service` (MongoDB, port 8086)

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

### MS7 · Géo-urgence — `geo-service` (PostgreSQL + PostGIS, port 8087, commun)

**Responsabilité** : recherche spatiale des donneurs compatibles et éligibles autour d'un centre en pénurie, sites de collecte proches, carte des stocks. C'est le service de technologie avancée. **Ne fait pas** : ne possède pas les profils ; il garde une copie de lecture alimentée par les événements de MS1.

- **Données** : `DonorLocation` (identifiant, groupe, éligible, position `geography(Point)`) · `Place` (centre, site ou hôpital, position) · `UrgentAlert` (centre, groupe, rayon, donneurs trouvés, statut)
- **Règles** : seuls les donneurs éligibles et compatibles sont retenus · rayon par défaut de 10 km, paramétré dans le Config Server · une seule alerte active par centre et par groupe

| Méthode | URI | Rôle | Codes |
|---|---|---|---|
| GET | `/geo/donors/nearby?lat=&lng=&radiusKm=&bloodGroup=` | ADMIN, COLLECTION_AGENT | 200, 400 |
| GET | `/geo/sites/nearby?lat=&lng=&radiusKm=` | Tous | 200, 400 |
| GET | `/geo/alerts?status=ACTIVE` | ADMIN, COLLECTION_AGENT | 200 |
| GET | `/geo/alerts/me` | DONOR | 200 |
| PATCH | `/geo/alerts/{id}/status` | ADMIN | 200, 409 |

Comme il n'y a plus de service de notifications, le donneur consulte les alertes qui le concernent dans le front (`/geo/alerts/me`).

## 5. Communication entre microservices

La règle de choix : un appel **synchrone (OpenFeign + Resilience4j)** seulement quand l'action en cours ne peut pas continuer sans la réponse ; tout ce qui est la conséquence d'un fait déjà accompli passe en **asynchrone (RabbitMQ, exchange topic `damlink.events`)**. Les services sont découverts par Eureka (`lb://...`) et le jeton JWT est relayé dans les appels Feign.

### Appels synchrones (5)

| Appelant → appelé | Endpoint appelé | Pourquoi synchrone |
|---|---|---|
| MS2 Collectes → MS1 Donneurs | GET /donors/{id}/eligibility | Le rendez-vous n'est confirmé que si le donneur est éligible |
| MS4 Stock → MS5 Transfusion | GET /hospitals/{id} | Une commande n'est acceptée que pour un hôpital existant |
| MS5 Transfusion → MS4 Stock | GET /units/{code} | La transfusion n'est enregistrée que si l'unité a été délivrée à cet hôpital et qu'elle est compatible |
| MS6 Réclamations & Feedback → MS2 Collectes | GET /appointments/{id} | Un donneur ne réclame que sur son propre rendez-vous |
| MS6 Réclamations & Feedback → MS4 Stock | GET /orders/{id} | Un hôpital ne réclame que sur sa propre commande |

### Événements asynchrones (10)

| Événement | Producteur | Consommateurs | Effet |
|---|---|---|---|
| donor.registered, donor.updated | MS1 | MS7 | Mise à jour de la copie de localisation des donneurs |
| donor.eligibility.changed | MS1 | MS7 | Le donneur entre ou sort des recherches d'urgence |
| donation.collected | MS2 | MS3, MS1, MS6 | MS3 crée l'analyse ; MS1 calcule la prochaine date d'éligibilité ; MS6 crée l'invitation à donner un avis |
| bag.qualified | MS3 | MS4 | L'unité entre en stock avec sa date de péremption |
| bag.rejected | MS3 | MS1 | Ajournement du donneur si nécessaire |
| stock.level.critical | MS4 | MS7 | MS7 recherche les donneurs compatibles proches et crée une alerte |
| order.delivered | MS4 | MS6 | Invitation de l'hôpital à noter la commande |
| transfusion.recorded | MS5 | MS4 | L'unité passe au statut « transfusée » |
| transfusion.reaction.reported | MS5 | MS3, MS1 | MS3 réexamine l'analyse de l'unité ; MS1 évalue un ajournement du donneur |
| complaint.unit.reported | MS6 | MS4 | L'unité concernée est mise en quarantaine |

**Fiabilité des événements** : files durables, acquittement manuel, trois tentatives puis file d'erreurs (DLQ). Les consommateurs sont idempotents : chaque événement porte un `eventId`, mémorisé par le consommateur pour ne jamais traiter deux fois le même message.

**La boucle qualité est désormais interne à MS6** : un avis très négatif ouvre une réclamation, et une réclamation résolue crée une invitation à noter son traitement. Les anciens événements `feedback.negative` et `complaint.resolved` disparaissent du bus : ce sont maintenant de simples appels entre les modules `feedback` et `complaint` du même service, dans la même base.

## 6. Résilience

Chaque appel synchrone a un timeout et un circuit breaker (Resilience4j) avec un comportement de repli défini. Les événements attendent dans RabbitMQ tant que leur consommateur est arrêté : aucune panne ne fait perdre de données.

### Si le service appelé ne répond pas

| Appel | Comportement de repli |
|---|---|
| Collectes → Donneurs | Le rendez-vous est créé « en attente de vérification » ; l'éligibilité est revérifiée à l'accueil, avant tout prélèvement |
| Stock → Transfusion (hôpital) | La commande est refusée avec un message clair (503) : on n'accepte pas une commande pour un hôpital non vérifié |
| Transfusion → Stock (unité) | La transfusion n'est pas enregistrée (503) : une transfusion ne doit jamais être tracée sans contrôle de compatibilité |
| Réclamations → Collectes ou Stock | La réclamation est enregistrée « à vérifier » ; l'agent qualité contrôle l'objet concerné avant de la prendre en charge |

### Si un microservice tombe

| Service arrêté | Ce qui continue | Ce qui attend |
|---|---|---|
| MS1 Donneurs | Stock, transfusions, réclamations, avis | Inscriptions ; les rendez-vous passent en attente de vérification |
| MS2 Collectes | Laboratoire, stock, transfusions | Nouveaux rendez-vous et prélèvements |
| MS3 Laboratoire | Collectes | Les donation.collected attendent dans la file |
| MS4 Stock | Collectes, laboratoire, avis | Commandes et transfusions ; les bag.qualified attendent |
| MS5 Transfusion | Tout le parcours amont | Enregistrement des transfusions et nouvelles commandes |
| MS6 Réclamations & Feedback | Tout le parcours | Les donation.collected et order.delivered qui lui sont destinés attendent : les invitations sont créées au redémarrage |
| MS7 Géo-urgence | Tout le parcours | Les stock.level.critical attendent dans la file |

Le stock et les transfusions privilégient la **cohérence** : on refuse plutôt que de risquer une erreur. Réclamations & Feedback privilégie la **disponibilité** : une réclamation ou un avis traité en retard n'a pas de conséquence grave. C'est l'application directe du théorème CAP vu en cours.

## 7. Architecture technique

La stack imposée est respectée : le front Angular appelle uniquement la Gateway, qui route vers les microservices découverts par Eureka ; l'ensemble démarre avec Docker Compose.

| Composant | Technologie | Port | Rôle |
|---|---|---|---|
| Front-end | Angular | 4200 | Interface des 7 rôles |
| API Gateway | Spring Cloud Gateway | 8090 | Point d'entrée unique, routage lb://, validation du jeton JWT |
| Eureka | Spring Cloud Netflix Eureka | 8761 | Registre et découverte des services |
| Config Server | Spring Cloud Config | 8888 | Paramètres métier : délai entre deux dons, seuils de stock, délais de traitement des réclamations, rayon d'alerte |
| Keycloak | Keycloak 26 | 8089 | Authentification OpenID Connect, 7 rôles (realm `damlink`) |
| RabbitMQ | RabbitMQ + console de gestion | 5672, 15672 | Bus d'événements, files d'erreurs |
| MS1 à MS7 | Spring Boot 3.5, Spring Data, OpenFeign, Resilience4j, springdoc | 8081 à 8087 | Logique métier, une base chacun |

Ports : la Gateway passe de 8080 à 8090 et Keycloak de 8180 à 8089, comme dans les ateliers (8080 est occupé sur certains postes, et la même instance Keycloak peut héberger le realm `damlink`).

### Routes de la Gateway et bases

| Microservice | Préfixes routés | Base | Justification de la base |
|---|---|---|---|
| MS1 Donneurs | /api/v1/donors/** | H2 | Imposée par la présentation du projet |
| MS2 Collectes | /api/v1/campaigns/**, /sites/**, /slots/**, /appointments/**, /donations/** | H2 | Imposée |
| MS3 Laboratoire | /api/v1/analyses/** | H2 | Imposée |
| MS4 Stock | /api/v1/units/**, /orders/**, /centers/** | MySQL | Réservations concurrentes : base transactionnelle et verrou optimiste |
| MS5 Transfusion | /api/v1/hospitals/**, /patients/**, /transfusions/** | MySQL | Traçabilité à conserver durablement |
| MS6 Réclamations & Feedback | /api/v1/complaints/**, /feedbacks/** | MongoDB | Dossiers autonomes avec messages et historique embarqués, avis de structure variable, agrégations |
| MS7 Géo-urgence | /api/v1/geo/** | PostgreSQL + PostGIS | Index spatial, recherche dans un rayon |

## 8. Pourquoi ce découpage est solide

Chaque microservice passe les quatre critères d'une capacité métier autonome : ses données n'appartiennent à aucun autre service, il a son propre acteur, il applique ses propres règles et d'autres services en dépendent ou réagissent à ses événements.

| Microservice | Données propres | Acteur propre | Règles propres (exemple) | Lié à |
|---|---|---|---|---|
| MS1 Donneurs | Donneurs, ajournements | Donneur | Délai minimal entre deux dons | MS2, MS3, MS5, MS7 |
| MS2 Collectes | Campagnes, créneaux, rendez-vous, prélèvements | Agent de collecte | Créneau complet | MS1, MS3, MS6 |
| MS3 Laboratoire | Analyses, résultats | Laborantin | Pas de décision sans tous les résultats | MS2, MS4, MS5 |
| MS4 Stock | Unités, commandes, mouvements | Gestionnaire de stock | Jamais deux réservations de la même unité | MS3, MS5, MS6, MS7 |
| MS5 Transfusion | Hôpitaux, patients, transfusions, réactions | Hôpital | Compatibilité de groupe obligatoire | MS1, MS3, MS4 |
| MS6 Réclamations & Feedback | Réclamations, invitations, avis | Agent qualité | Circuit de traitement imposé ; un avis par expérience réelle | MS2, MS4 |
| MS7 Géo-urgence | Positions, alertes | Système, administrateur | Donneurs éligibles et compatibles uniquement | MS1, MS4 |

### Pourquoi Réclamations et Feedback forment un seul service

| Critère | Constat |
|---|---|
| Finalité métier | Une seule capacité : la qualité de service perçue par les donneurs et les hôpitaux |
| Acteur | Le même agent qualité traite les réclamations et suit les indicateurs de satisfaction |
| Couplage | Les deux volets se déclenchaient l'un l'autre en permanence (avis négatif → réclamation → invitation) : deux événements réseau en moins, plus de cohérence à terme entre eux |
| Taille | Séparé, Feedback était un service léger, le type de service que la professeure a déjà refusé ; fusionnés, MS6 a un vrai périmètre (14 endpoints, deux cycles de vie, tâche planifiée, agrégations) |
| Équipe | Six services individuels pour six membres, plus le service commun : la répartition devient naturelle |
| Ce qu'on garde séparé | Deux modules internes (`complaint`, `feedback`) avec leurs propres collections et règles : le code reste lisible et chacun peut évoluer sans casser l'autre |

Le service reste conforme aux quatre critères : ses données n'appartiennent qu'à lui, il a son acteur (l'agent qualité), ses règles (circuit de traitement, invitation obligatoire) et il est relié au parcours par deux appels synchrones et trois événements.

## 9. Points à décider par l'équipe

La fusion règle la répartition : six services individuels (MS1 à MS6) pour six membres, et un service commun (MS7 Géo-urgence). Restent à valider ensemble :

- Informer la professeure de la fusion Réclamations & Feedback et de la nouvelle numérotation (MS7 = Géo-urgence)
- Attribuer chaque microservice à un responsable (validé le 08/12 : Amin, chef d'équipe, prend MS4 Stock et coordonne l'infrastructure ; les autres services restent à attribuer)
- Désigner un coordinateur pour le service commun MS7 et pour l'infrastructure partagée (Gateway, Eureka, Config Server, Keycloak, RabbitMQ)
- Confirmer MongoDB pour MS6 (à la place de MySQL + MongoDB)
- Décider de Docker : la stack prévoit Docker Compose, mais Docker n'est pas installé sur tous les postes ; développement en local d'abord, Docker Compose pour la démonstration finale
- Mettre à jour les livrables après validation : présentation, schéma d'architecture, README et squelette du dépôt
