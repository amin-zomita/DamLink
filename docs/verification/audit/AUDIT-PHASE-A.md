# Audit phase A : DamLink intégré (MS1, MS2, MS3, MS5), lecture seule

- **Date** : 13/12/2026
- **Dossier audité** : `C:\Users\Amine\Downloads\DamLink-integrated-MS1` (pas de `.git`)
- **Référence** : `C:\Users\Amine\Desktop\DamLink`, branche `develop` à `ff674cb`, lue sans écriture
- **Poste** : Windows 11, Temurin 17.0.18, Maven Wrapper ; MySQL, PostgreSQL, RabbitMQ 4.4.1 et Keycloak (8089) déjà démarrés
- **Méthode** : lecture des documents et du code, `.\mvnw.cmd -B clean test` sur les 10 projets, démarrage réel de 9 composants, scénario §19.3 rejoué via la Gateway
- **Confidentialité** : aucun jeton, secret ni mot de passe dans ce rapport. Le secret client a été lu en mémoire depuis `Desktop\DamLink\keycloak\secrets.local.txt`, car la copie intégrée n'a pas de `secrets.local.txt`.

---

## 1. Synthèse

**État global : NON PRÊT pour la démonstration de bout en bout. PRESQUE PRÊT côté build** : les 10 projets compilent et 347 tests passent, sans aucun échec.

L'infrastructure, MS4 et MS7 sont identiques à la référence. Les 8 applications démarrent et sont UP dans Eureka. On obtient 401 sans jeton sur chaque service. Le scénario §19.3 casse aux **étapes 1** (identité du donneur) et **5** (transfusion). Les étapes 2, 3, 4, 6 et 7 ne passent qu'avec des contournements manuels.

Les 5 problèmes les plus graves :

1. **B1 (MS2)** : le `donorId` est calculé par un *hash* du `sub` Keycloak (`donorId=128416381` constaté). Tout le parcours (rendez-vous, `donation.collected`, analyse) porte un donneur inexistant.
2. **B4 (MS5 → MS4)** : le jeton n'est pas relayé. MS4 répond **401** (mesuré dans ses métriques) et MS5 le transforme en **503** `STOCK_SERVICE_UNAVAILABLE`. Aucune transfusion n'est possible.
3. **B5 (MS5)** : le DTO local `StockUnitResponse` attend `hospitalId` et `expirationDate`, alors que MS4 envoie `deliveredToHospitalId` et `expiryDate`. Même après correction de B4, la réponse serait toujours 409 `UNIT_NOT_AVAILABLE_FOR_HOSPITAL`.
4. **B2 et B3 (MS1/MS2)** : les données de démo MS1 rattachent `donor1` par son *username*, alors que le code compare le `sub`. On obtient `/donors/me` → 404 et `/donors/1/eligibility` → 403 pour `donor1`. De plus, le DTO MS2 lit un champ `serviceAvailable` que MS1 n'envoie jamais : tout rendez-vous reste `PENDING_VERIFICATION`.
5. **M1 (MS1)** : aucun producteur ni consommateur RabbitMQ (6 flux sur 8 événements). Les files `donor-service.*` sont absentes. MS7 ne fonctionne que sur ses propres données de démo.

---

## 2. Tableau des problèmes

Effort : XS < 1 h · S ≈ ½ j · M ≈ 1 j · L > 2 j.

### 2.1 BLOQUANT

| ID | Service | Fichier:ligne | Constat | Impact | Correction proposée | Effort |
|---|---|---|---|---|---|---|
| B1 | MS2 | `collection-service/.../controller/AppointmentController.java:64-80` | `extractDonorId` lit un claim `donorId`/`donor_id` absent du realm. Sinon il prend `sub` s'il est numérique, sinon `abs(sub.hashCode())+1`. | Le donneur réel n'est jamais identifié : MS1 répond 404, le repli donne `PENDING_VERIFICATION`, et le `donorId` est faux dans `donation.collected`, MS3, MS1 et MS7. Constaté : `donorId=128416381`. | Résoudre l'identité via MS1 : appel Feign `GET /donors/me` avec le jeton relayé (ou nouvel endpoint d'éligibilité `/donors/me/eligibility`). **Décision de contrat MS1/MS2 requise.** | M |
| B2 | MS1 | `donor-service/.../config/DataInitializer.java:28,40` | `keycloakUserId="donor1"`/`"donor2"` (username), alors que `CurrentUser.id()` renvoie le `sub` (UUID). | `GET /donors/me` [donor1] → **404** `DONOR_NOT_FOUND`, `GET /donors/1/eligibility` [donor1] → **403** `DONOR_NOT_OWNED` (constatés). | Appliquer la proposition de demo-data §4 : stocker `preferred_username`, puis rattacher le `sub` au premier appel authentifié. | S |
| B3 | MS2 | `collection-service/.../feign/DonorEligibilityResponse.java:8` (champ `boolean serviceAvailable`) | MS1 renvoie `{donorId, eligible, reason, nextEligibleDate}`, sans `serviceAvailable` : Jackson met `false`. | Toute réponse réelle de MS1 est traitée comme « service indisponible » : jamais `CONFIRMED`, et `POST /donations` répond 409 `APPOINTMENT_NOT_CONFIRMED` sans intervention manuelle. | Retirer `serviceAvailable` du DTO distant. Le repli renvoie un marqueur distinct (champ local non désérialisé, ou exception métier). | S |
| B4 | MS5 | `transfusion-service/.../feign/StockClientGateway.java:20-43`, `config/FeignJwtConfig.java` | Double circuit breaker : Feign est enveloppé par `spring.cloud.openfeign.circuitbreaker.enabled=true` (config-repo), puis par `CircuitBreakerFactory`. L'appel part dans un autre thread, l'en-tête `Authorization` est perdu, et `NoFallbackAvailableException` masque la cause. | MS4 répond **401** sur `/api/v1/units/{code}` (métrique `http.server.requests` status=401, uri=`/api/v1/units/{code}`, 2 appels). MS5 renvoie **503** pour une unité existante et pour une inconnue : 401→503 et 404→503 violent la règle d'or 7. | `spring.cloud.openfeign.circuitbreaker.group.enabled=false` ou propagation du contexte (guide A6). Une seule couche de circuit breaker avec `FallbackFactory` qui distingue 404, 401/403 et panne. Test prouvant que le jeton arrive. | M |
| B5 | MS5 | `transfusion-service/.../dto/StockUnitResponse.java` | Champs `hospitalId`, `expirationDate`, alors que MS4 `UnitResponse` expose `deliveredToHospitalId`, `expiryDate`. | `unit.hospitalId()` vaut toujours null, donc 409 `UNIT_NOT_AVAILABLE_FOR_HOSPITAL` à chaque transfusion. Le contrôle de péremption est ignoré. | Renommer les champs (ou `@JsonProperty`) selon le contrat stock-service §3. | XS |

### 2.2 MAJEUR

| ID | Service | Fichier:ligne | Constat | Impact | Correction proposée | Effort |
|---|---|---|---|---|---|---|
| M1 | MS1 | `services/donor-service` (aucun package `messaging`) | Aucun `RabbitMQConfig`, producteur ni consommateur, ni `processed_events`. | `donor.registered/updated/eligibility.changed` ne sont jamais publiés. `donation.collected`, `bag.rejected` et `transfusion.reaction.reported` ne sont pas consommés par MS1. 3 files sur 11 sont absentes. L'éligibilité n'est jamais recalculée après un don, et `min-days-between-donations` reste sans effet. | Phase 5 MS1 après validation des payloads (events.md §4.1, 4.2, 4.5). | L |
| M2 | Gateway | `infrastructure/gateway-service/src/main/resources/application.properties` (route `collection-service`) | MS2 expose `POST /api/v1/slots`, absent des prédicats de la route. | `POST /api/v1/slots` via la Gateway → **404**. Le créneau a dû être créé sur le port 8082 en direct. | Ajouter `/api/v1/slots/**` à la route (guide §2.1 et contrat MS2 à aligner), ou déplacer l'endpoint sous `/sites/{id}/slots`. | XS |
| M3 | MS5 | `transfusion-service/.../controller/TransfusionController.java:32` | `GET /api/v1/units/{code}/trace` est routé vers MS4 par la Gateway (`/api/v1/units/**`). | → **404** « No static resource » (constaté). | Renommer, par exemple `/api/v1/transfusions/trace/{unitCode}`, et mettre à jour le contrat. | S |
| M4 | MS4/MS5 | `stock-service/.../service/HospitalVerifier.java:29-37`, `config-repo/stock-service.properties` | L'appel MS4 → MS5 `GET /hospitals/{id}` n'est pas implémenté (interrupteur `false`). MS5 n'a pas de `DataInitializer` : `GET /hospitals/1` → **404**. | Un des 3 appels synchrones du guide §11.1 est absent. Les hôpitaux 1 et 2 de demo-data n'existent pas. | `DataInitializer` MS5 (hôpitaux 1 et 2, profil dev), client Feign MS4 avec repli 503, puis `hospital-verification.enabled=true`. | M |
| M5 | MS5, MS2 | `HospitalController.java:26` ; `CampaignController.java:28`, `SiteController.java:28`, `SlotController.java:29` | Méthodes de contrôleur sans `@PreAuthorize`. | `GET /hospitals/1` [donor1] → 404 au lieu de 403. Règle §10.2 non respectée. | Ajouter `@PreAuthorize` (rôles listés au contrat). | XS |
| M6 | MS3 | `lab-service/.../config/DataInitializer.java:35-38` ; `AnalysisService.java:59-60` | Les analyses de démo et celles créées par `POST /analyses` peuvent avoir `collectedAt=null`, alors que MS4 l'exige dans `bag.qualified`. | Qualifier `DL-2026-000002` (analyse de démo « prête ») enverra le message en DLQ. | `collectedAt` obligatoire pour la création manuelle, et renseigné dans le `DataInitializer`. | XS |
| M7 | MS2, MS3, MS5, MS1 | `src/test/resources/application.properties` (MS2, MS3, MS5) | Fichier interdit par §13.2. `@ServiceIntegrationTest` est absent de MS1, MS3 et MS5. MS5 n'a aucun test de contrôleur (401/403). MS1 n'a pas de test prouvant le chargement de la configuration principale. | Les tests passent sans la vraie configuration (masquage silencieux). Définition de « terminé » non remplie. | `application-test.properties` + méta-annotation copiée du modèle, tests 401/403/200 par endpoint, puis une fois `mvnw clean test`. | M |
| M8 | MS2 | `collection-service/.../service/DonationService.java:49` | `bagCode = "BAG-2026-" + 8 caractères hexadécimaux`. | Contraire à demo-data §3 (`DL-AAAA-NNNNNN`). Accepté par MS4 (colonne de 20 caractères), mais incohérent avec MS3, MS4, MS5 et les jeux de démo. | Générateur `DL-<année>-<6 chiffres>` (séquence). | S |
| M9 | Docs | `docs/contracts/collection-service.md` (fin de fichier) ; `events.md` §4.5, §4.8 | Contrat MS2 **tronqué** : il s'arrête dans le JSON de `POST /campaigns`, avec un bloc de code non fermé et une mention d'« appel interne MS6 ». Payload `bag.rejected` « à définir » alors que MS3 le publie. Payload `transfusion.reaction.reported` sans types ni exemple. | Contrat non utilisable comme référence (règle 2 de CLAUDE.md). | Compléter les contrats (phase 0 de rattrapage), relus par les consommateurs. | S |

### 2.3 MINEUR

| ID | Service | Fichier:ligne | Constat | Impact | Correction proposée | Effort |
|---|---|---|---|---|---|---|
| m1 | Config | `config-repo/lab-service.properties:4`, `config-repo/transfusion-service.properties:4`, `donor-service/.../application.properties:1,6,18`, `lab-service/.../application.properties:6,17,38`, `lab-service/.../application-dev.properties:4` | Caractères non ASCII dans des `.properties` (§7.4). | `info.app.description` MS3 mal encodée. | `\u00e9`, etc. | XS |
| m2 | MS1, MS2, MS3, MS5 | `application.properties` locaux | Les valeurs communes (Eureka, RabbitMQ, issuer, Actuator, Feign) sont redéfinies localement. MS1 a `prefer-ip-address=true`, contraire au config-repo. §7.3 : « ne pas les redéfinir ». | Divergences silencieuses quand le Config Server est arrêté. | Réduire au modèle A2. | S |
| m3 | MS2, MS3 | `collection-service/.../application.properties` (URL H2, console) ; `lab-service/.../application.properties` (URL H2) | `DB_CLOSE_ON_EXIT=FALSE;AUTO_RECONNECT=TRUE` sans `MODE=MySQL` (MS2), `DB_CLOSE_ON_EXIT=FALSE` (MS3). Console H2 de MS2 active et `permitAll` hors profil dev. | Risque de perte d'écritures (§8), console exposée. | URL du guide §8 ; console en profil dev seulement (chaîne `@Order(1)`, annexe A3). | XS |
| m4 | MS1, MS2, MS5 | `GlobalExceptionHandler` | Pas de `MALFORMED_JSON` : `POST /donors` avec un JSON invalide → 400 sans `code` (constaté). MS2 et MS5 n'étendent pas `ResponseEntityExceptionHandler`. Format de `errors` variable (map, liste, chaîne). Pas de `spring.mvc.problemdetails.enabled` ni d'`info.app.*` dans MS2. | Codes d'erreur non stables pour le front. | Recopier l'annexe A5. | S |
| m5 | MS2, MS5 | Packages | `entity/`, `enums/`, `feign/` au lieu de `domain/`, `client/` ; pas de `mapper/` (MS2) ; `SecurityConfig` dans `security/` (MS5). Lombok utilisé hors entités (`@RequiredArgsConstructor`, `@Slf4j`). | Écart à la structure §5.1 et à §6.1. | Refactorisation sans changement fonctionnel. | M |
| m6 | MS2, MS5 | `CollectionEventPublisher.java:33-37`, `TransfusionEventPublisher.java:47-51` | Relais après commit sans `catch (AmqpException)`, avec `fallbackExecution=true`. MS5 utilise `new Jackson2JsonMessageConverter()` sans l'`ObjectMapper` de Boot : le format des `Instant` n'a pas été vérifié. | RabbitMQ arrêté : 500 alors que la donnée est enregistrée. Dates possiblement numériques. | Annexe A7 (`RabbitEventRelay`) et convertisseur construit sur l'`ObjectMapper` de Boot. | XS |
| m7 | Démo | `donor-service/.../DataInitializer.java` vs `geo-service/.../DataInitializer.java:45-46` | donor1 (MS1 : 36.8065/10.1815, MS7 : 36.8335/10.1815) ; donor2 (MS1 : Sfax, `DEFERRED` ; MS7 : près de Tunis, éligible). E-mails `@damlink.test` (MS1) vs `@damlink.local` (Keycloak). | Données incohérentes dès que les événements MS1 → MS7 existeront. | Aligner sur demo-data.md et le compléter (section MS1). | XS |
| m8 | MS6 | `gateway-service/.../application.properties` (route `quality-service`), `config-repo/quality-service.properties`, `services/quality-service/.gitkeep`, `docs/architecture/infrastructure.md:23,31,46,61,80`, tableaux du README | Restes de MS6, supprimé le 09/12. | `GET /api/v1/complaints` [quality1] → 503. Documentation trompeuse. | Décision d'équipe (PROJECT_STATUS point 2), puis retrait. | XS |
| m9 | IntelliJ | `.idea/workspace.xml` (RunManager) | Projet unique « DamLink1 » à la racine. Configurations Run temporaires sans *Working directory*, donc les bases H2 sont créées dans `./data` à la racine (présentes : `collection-service`, `donor-service`, `lab-service`, `template-service`). | Deux jeux de bases H2 (racine et `services/<svc>/data`) : données « perdues » selon le mode de lancement (§8). | Une fenêtre par projet, configurations `<service> :<port>` avec `$MODULE_WORKING_DIR$`. | XS |
| m10 | Keycloak | `keycloak/` | Pas de `secrets.local.txt` dans la copie (normal, ignoré par git). | Postman et les vérifications nécessitent de relancer `setup-realm.cmd` ou de recopier le fichier. | Relancer `setup-realm.cmd` après le déplacement. | XS |
| m11 | MS5, MS3 | `transfusion-service/pom.xml:16,77` ; `lab-service/.mvn/wrapper/maven-wrapper.properties` | MS5 : `0.0.1-SNAPSHOT`, springdoc 2.8.6 (guide : 2.8.13), pas de `spring-rabbit-test`. MS3 : Maven 3.9.11 (autres : 3.9.16). MS2 et MS5 sans `.gitattributes`. | Hétérogénéité. | Aligner sur le modèle. | XS |
| m12 | MS2 | `messaging/RabbitMQConfig.java:17` | Constante `appointment.status.updated`, événement hors catalogue (non publié). | Confusion. | Supprimer ou cataloguer. | XS |

### 2.4 COSMÉTIQUE

| ID | Fichier | Constat |
|---|---|---|
| c1 | `GUIDE-DEVELOPPEMENT.md` A4/A8 | `urgency:"HIGH"` dans l'exemple, alors que l'enum MS4 vaut `NORMAL, URGENT, VITAL` (400 `MALFORMED_JSON` obtenu en suivant le guide). |
| c2 | `PROJECT_STATUS.md`, `docs/integration-ms2-ms3-ms5.md` | Indiquent que les tests n'ont pas pu être exécutés : ils passent désormais (voir §3). |
| c3 | `docs/verification/*` | Chemins absolus `Desktop\DamLink` et `Desktop\DamLink-ms7` dans des preuves historiques (sans effet). |
| c4 | `.idea/.name` | « DamLink1 ». |

---

## 3. Résultats des tests (point 5)

Commande `.\mvnw.cmd -B clean test` depuis chaque dossier, **aucun composant DamLink démarré** (seuls MySQL, PostgreSQL, RabbitMQ et Keycloak tournaient pour l'exécution réelle).

| Projet | Tests | Réussis | Échecs / erreurs | Durée |
|---|---:|---:|---:|---:|
| eureka-server | 1 | 1 | 0 | 24 s |
| config-server | 2 | 2 | 0 | 22 s |
| gateway-service | 4 | 4 | 0 | 26 s |
| _template-service | 14 | 14 | 0 | 35 s |
| donor-service (MS1) | 25 | 25 | 0 | 21 s |
| collection-service (MS2) | 5 | 5 | 0 | 38 s |
| lab-service (MS3) | 46 | 46 | 0 | 70 s |
| stock-service (MS4) | 165 | 165 | 0 | 74 s |
| transfusion-service (MS5) | 8 | 8 | 0 | 19 s |
| geo-service (MS7) | 77 | 77 | 0 | 68 s |
| **Total** | **347** | **347** | **0** | ≈ 6 min 40 |

Toutes les exécutions se terminent en BUILD SUCCESS. Limites : la couverture est faible pour MS2 (5 tests d'intégration), MS5 (8 tests unitaires, aucun test de contrôleur) et MS1 (pas de test de contexte complet). Plusieurs tests s'appuient sur un `application.properties` de test (M7). **Aucun test ne détecte B1 à B5** : le Feign est simulé avec des DTO locaux, et `donorId` est fourni par un claim fabriqué dans le test.

## 4. Exécution réelle (point 6)

Démarrage depuis chaque dossier avec `.\mvnw.cmd spring-boot:run` (profil `dev` pour les services), journaux dans `target\run.log`.

> Incident de méthode : le premier lancement du Config Server avec `-Dspring-boot.run.profiles=dev` a écrasé le profil `native` (« Invalid config server configuration »). Il a été relancé sans surcharge. Ce n'est pas un défaut du projet.

### 4.1 Infrastructure et santé

| Contrôle | Résultat |
|---|---|
| Eureka `/eureka/apps` | **8 applications UP** : CONFIG-SERVER, GATEWAY-SERVICE, DONOR, COLLECTION, LAB, STOCK, TRANSFUSION, GEO |
| `/actuator/health` | 200 UP pour 8761, 8888, 8081 à 8085, 8087, 8090. Détails masqués pour MS3 et MS5 (`show-details=never` dans leur config-repo). Composants `db`, `rabbit` et `clientConfigServer` UP sur MS1, MS2, MS4, MS7 |
| `http://localhost:8888/<service>/default` | donor, lab, stock, transfusion, geo : `<service>.properties` + `application.properties`. collection et gateway : `application.properties` seul (`collection-service.properties` ne contient que des commentaires) |
| `/actuator/gateway/routes` | 8 routes : donor, collection, lab, stock, transfusion, **quality** (MS6 supprimé), geo, template. **Absentes** : `/api/v1/slots/**`. **Conflit** : `/units/{code}/trace` (MS5) sous la route stock |
| RabbitMQ | exchanges `damlink.events` (topic, durable) et `damlink.events.dlx` (direct, durable). **8 files sur 11**, chacune avec 1 consommateur et sa `.dlq`. **Absentes** : `donor-service.donation.collected`, `donor-service.bag.rejected`, `donor-service.transfusion.reaction.reported`. Aucune DLQ non vide après le scénario |

### 4.2 Sécurité via la Gateway (8090)

| Appel | Sans jeton | Avec jeton |
|---|---|---|
| `GET /api/v1/donors/me` (MS1) | **401** | donor1 → **404** `DONOR_NOT_FOUND` (B2) |
| `GET /api/v1/donors` (MS1) | — | agent1 → **200** ; donor1 → **403** |
| `GET /api/v1/donors/1/eligibility` (MS1) | — | agent1 → **200** ; donor1 → **403** `DONOR_NOT_OWNED` (B2) |
| `GET /api/v1/campaigns` (MS2) | **401** | agent1 → **200** ; `POST` donor1 → **403** |
| `POST /api/v1/slots` (MS2) | — | agent1 → **404** (M2) ; en direct sur 8082 → 201 |
| `GET /api/v1/analyses` (MS3) | **401** | lab1 → **200** ; donor1 → **403** |
| `GET /api/v1/units` (MS4) | **401** | stock1 → **200** ; hospital1 → **403** |
| `GET /api/v1/hospitals/1` (MS5) | **401** | hospital1 → **404** `HOSPITAL_NOT_FOUND` (M4) ; donor1 → **404** au lieu de 403 (M5) |
| `POST /api/v1/patients` (MS5) | — | donor1 → **403** `ACCESS_DENIED` |
| `GET /api/v1/geo/alerts/me` (MS7) | **401** | donor1 → **200** |
| `GET /api/v1/units/DL-2026-900001/trace` (MS5) | — | admin1 → **404** (M3) |
| `GET /api/v1/complaints` (MS6) | — | quality1 → **503** (m8) |
| `POST /api/v1/donors` JSON invalide | — | donor1 → **400** sans `code` (m4) |

### 4.3 Scénario de bout en bout §19.3 (sans MS6)

| Étape | Résultat | Détail |
|---|---|---|
| 0. Préparation | OK avec contournement | admin1 crée la campagne (201) et le site (201). agent1 crée le créneau **sur le port 8082** (Gateway → 404, M2) |
| 1. donor1 prend rendez-vous (MS2 → MS1) | **KO** | 201, mais `donorId=128416381` (hash du `sub`, B1) et statut `PENDING_VERIFICATION`. Le journal MS2 montre `[404] GET http://donor-service/api/v1/donors/128416381/eligibility` puis le repli. **Le jeton est bien relayé** (404 reçu, et non 401). Même avec le bon id, B2 (403) et B3 (`serviceAvailable=false`) empêcheraient `CONFIRMED` |
| 2. agent1 enregistre le prélèvement → `donation.collected` | OK avec contournement | `PATCH /appointments/1/status` CONFIRMED par agent1 (200), puis `POST /donations` → 201, `bagCode=BAG-2026-D88BE918` (M8). MS3 crée l'analyse 5 (PENDING, `collectedAt` renseigné). MS1 ne réagit pas (M1) |
| 3. lab1 qualifie → `bag.qualified` → MS4 | OK | `PUT /analyses/5/results` 200, `PATCH /analyses/5/decision` QUALIFIED 200. MS4 : « Evenement bag.qualified … traite », unité 40 AVAILABLE à CNTS Tunis, péremption 2027-01-24 |
| 4. hospital1 commande 2 O_NEG, stock1 réserve puis délivre | OK | `POST /orders` 201 (`urgency=URGENT`, c1), RESERVED 200 (FEFO : DL-2026-900004, 900005), DELIVERED 200. `GET /units/{code}` [hospital1] → `DELIVERED`, `deliveredToHospitalId=1`. Vérification de l'hôpital désactivée (M4) |
| 5. hospital1 enregistre la transfusion (MS5 → MS4) → `transfusion.recorded` | **KO** | `POST /patients` 201, puis `POST /transfusions` (DL-2026-900004) → **503** `STOCK_SERVICE_UNAVAILABLE`. MS4 a reçu l'appel **sans jeton : 401** (B4). Unité inconnue → 503 au lieu de 404. hospital2 → 403 `PATIENT_OTHER_HOSPITAL` correct. `transfusion.recorded` n'est donc jamais publié |
| 6. stock1 met en quarantaine puis lève la quarantaine | OK | 2 × `PATCH /units/BAG-2026-D88BE918/status` 200. `/movements` : ENTRY (event:bag.qualified), QUARANTINE, QUARANTINE_LIFTED |
| 7. Stock O_NEG Tunis sous le seuil → `stock.level.critical` → MS7 | OK (déclenché à l'étape 6) | La réservation de l'étape 4 a laissé 10 unités (= seuil), à cause de l'unité ajoutée à l'étape 3. La quarantaine a fait passer le stock à 9 < 10. MS4 publie, MS7 crée l'**alerte 17** (centre 1, O_NEG, 1 destinataire). `/geo/alerts/me` : donor1 → 200 avec l'alerte (3,01 km) ; donor2 → 200 `[]`. Fonctionne grâce aux données de démo **propres à MS7**, et non aux événements MS1 |

Données modifiées par le scénario (bases de démo, aucune supprimée) : MS2 (campagne 1, site 1, créneau 1, rendez-vous 1, don 1), MS3 (analyse 5), MS4 (unité `BAG-2026-D88BE918`, commande 2, unités 900004/900005 DELIVERED, mouvements), MS5 (patient `PAT-AUDIT-131513`), MS7 (alerte 17).

### 4.4 Arrêt (point 7)

Les processus Java en écoute sur 8090, 8081 à 8085, 8087, 8888 et 8761 ont été arrêtés par leur port (`Get-NetTCPConnection` → `Stop-Process`). Après l'arrêt, plus aucun de ces ports n'écoute. Keycloak (8089), MySQL (3306), PostgreSQL (5432) et RabbitMQ (5672) n'ont pas été touchés.

Note : `Stop-Process` est un arrêt brutal. Pour MS1, MS2 et MS3 (H2), le guide §8 recommande Ctrl+C. Les bases concernées sont celles créées par cet audit dans `services/<svc>/data/`.

---

## 5. Matrice d'intégration

### 5.1 Événements

| # | Événement | Producteur | Consommateur(s) | Clé, payload, enums, dates vs events.md | Files + DLQ | Idempotence | Après commit | Statut |
|---|---|---|---|---|---|---|---|---|
| 1 | `donor.registered` / `donor.updated` | MS1 : **absent** | MS7 : présent (`DonorSnapshotPayload`) | Payload proposé par MS7, non confirmé | `geo-service.*` présentes, 1 consommateur | MS7 oui | — | **KO** (pas de producteur) |
| 2 | `donor.eligibility.changed` | MS1 : **absent** | MS7 : présent | idem | présente | MS7 oui | — | **KO** |
| 3a | `donation.collected` MS2 → MS3 | MS2 `CollectionEventPublisher` | MS3 `DonationCollectedConsumer` | Clé OK. Payload 5 champs = events.md §4.3 (`siteId`/`campaignId` de l'exemple §1 absents, documenté). `BloodGroup` identique. `Instant` ISO | `lab-service.donation.collected` + `.dlq` | `processed_events` + `bagCode` | Oui (`AFTER_COMMIT`, sans try/catch, m6) | **OK testé** (analyse 5) ; `donorId` faux (B1) |
| 3b | `donation.collected` MS2 → MS1 | idem | MS1 : **absent** | — | file **absente** | — | — | **KO** |
| 4 | `bag.qualified` MS3 → MS4 | MS3 `AnalysisService.publishDecision` | MS4 `BagQualifiedConsumer` | Champs obligatoires OK. `analysisId`/`donorId` en plus, ignorés. `collectedAt` peut être null (M6) | `stock-service.bag.qualified` + `.dlq` | oui | oui (`RabbitEventRelay`) | **OK testé** |
| 5 | `bag.rejected` MS3 → MS1 | MS3 publie `{analysisId, bagCode, donationId, donorId, reason, rejectedAt}` | MS1 : **absent** | Payload non catalogué (M9) | file **absente** : message perdu (aucune file liée) | — | oui | **KO** |
| 6 | `stock.level.critical` MS4 → MS7 | MS4 | MS7 | 8 champs conformes (fixés le 09/12) | `geo-service.stock.level.critical` + `.dlq` | oui | oui | **OK testé** (alerte 17) |
| 7 | `transfusion.recorded` MS5 → MS4 | MS5 `TransfusionEventPublisher` | MS4 `TransfusionRecordedConsumer` | Statique : 4 champs conformes. `eventId` en `String` (même JSON). Format des `Instant` non vérifié (m6) | `stock-service.transfusion.recorded` + `.dlq` | MS4 oui | oui (sans try/catch) | **Non testé** : bloqué par B4/B5 |
| 8a | `transfusion.reaction.reported` MS5 → MS3 | MS5 | MS3 `TransfusionReactionConsumer` | Statique : MS3 lit `unitCode`, `severity`, `reactionType` (présents). `reportedAt` attendu par MS3 mais absent (toléré) | `lab-service.transfusion.reaction.reported` + `.dlq` | oui | oui | **Non testé** (nécessite une transfusion) |
| 8b | `transfusion.reaction.reported` MS5 → MS1 | MS5 | MS1 : **absent** | — | file **absente** | — | — | **KO** |

### 5.2 Appels synchrones

| Appel | Nom Eureka | Chemin | DTO local | Repli | Relais du jeton | Rôles acceptés par l'appelé | Statut |
|---|---|---|---|---|---|---|---|
| MS2 → MS1 `GET /donors/{id}/eligibility` | `donor-service` OK | OK (`/api/v1/...` dans `@GetMapping`) | **KO** (`serviceAvailable`, `bloodGroup` absents chez MS1, B3) | `PENDING_VERIFICATION` : **prouvé**. 404 non distingué d'une panne. 401/403 relayés via `UpstreamAuthException` | **OK prouvé** (MS1 a répondu 404, et non 401) | DONOR (propriétaire), COLLECTION_AGENT, ADMIN. Propriété par `sub` incompatible avec B1/B2 | **KO** |
| MS4 → MS5 `GET /hospitals/{id}` | — | — | — | Interrupteur `false` : commande acceptée avec un WARN | — | MS5 : tout utilisateur authentifié (M5). Aucun hôpital en base | **Non implémenté** |
| MS5 → MS4 `GET /units/{code}` | `stock-service` OK | `path=/api/v1` + `/units/{code}` OK | **KO** (B5) | 503 pour tout, y compris 401 et 404 (B4) | **KO prouvé** (MS4 : 401) | MS4 : STOCK_MANAGER, HOSPITAL : OK | **KO** |

### 5.3 Configuration et `@ConfigurationProperties`

| Fichier config-repo | Classe | État |
|---|---|---|
| `donor-service.properties` (`damlink.donor.min-days-between-donations=56`) | `DonorProperties` (record, défaut 56) | OK, mais valeur inutilisée tant que M1 n'est pas fait |
| `stock-service.properties` | `StockProperties` | OK (identique à la référence) |
| `geo-service.properties` | `GeoProperties` | OK (identique) |
| `collection-, lab-, transfusion-service.properties` | aucune | Pas de paramètre métier. lab et transfusion masquent la santé (`show-details=never`, commentaires non ASCII) |
| `quality-service.properties` | — | Orphelin (m8) |
| `template-service.properties` | modèle | OK |

### 5.4 Données de démo (demo-data.md)

| Donnée | Attendu | Constaté | État |
|---|---|---|---|
| donor1 / donor2 | MS1 id 1 (O_NEG, près de Tunis) / id 2 (A_POS) | MS1 : ids 1 et 2, bons groupes, mais rattachés par username (B2). MS7 : 1 et 2 avec des coordonnées différentes (m7) | Partiel |
| hospital1 = 1, hospital2 = 2 | Claim `hospital_id` 1/2 ; hôpitaux 1/2 dans MS5 | Claim OK (commande avec `hospitalId=1`). MS5 : **aucun hôpital** (M4) | KO côté MS5 |
| Centres CNTS Tunis (1) / CRTS Sfax (2) | MS4 | `GET /centers` : code, nom, coordonnées conformes | OK |
| Codes de poche `DL-AAAA-NNNNNN` | MS2 → MS3/MS4/MS5 | MS2 génère `BAG-2026-XXXXXXXX` (M8) | KO |

---

## 6. Inventaire et régressions par rapport à `Desktop\DamLink`

### 6.1 Inventaire (point 1)

- **Projets Maven** (10, indépendants, sans pom parent) : `infrastructure/{eureka-server, config-server, gateway-service}`, `services/{_template-service, donor-service, collection-service, lab-service, stock-service, transfusion-service, geo-service}`. Tous en Boot 3.5.6, Spring Cloud 2025.0.0, Java 17, wrapper présent.
- **Pas de `.git`** dans la copie intégrée : elle n'est pas un dépôt, et aucun historique n'est disponible.
- **En trop par rapport au guide §4** : `PROJECT_STATUS.md` (racine), `docs/integration-ms2-ms3-ms5.md`, `.idea/` à la racine (ignoré par git, m9), `data/` à la racine (bases H2 issues d'un lancement depuis la racine), `services/lab-service/.gitignore` local, restes de MS6 (m8).
- **Manquants** : `keycloak/secrets.local.txt` (normal), `docker-compose.yml` (prévu « plus tard »), `frontend/damlink-web` vide (`.gitkeep`), `docs/postman/<service>.postman_collection.json` pour MS1, MS2, MS3, MS5, `docs/verification/<service>/` pour MS1, MS2, MS3, MS5, `.gitattributes` de MS2 et MS5.
- **Aucun** `.zip`, dossier de quarantaine, doublon de service ni fichier `*.local.*` ou de secret suivi.

### 6.2 Comparaison (`diff -rq --strip-trailing-cr`, sans `target`, `data`, `.git`, `.idea`)

| Élément | Résultat | Régression ? |
|---|---|---|
| `infrastructure/` (3 projets) | **Identique** (seules les fins de ligne diffèrent : LF dans la copie, CRLF dans la référence ; les `.cmd` restent en CRLF) | Non |
| `keycloak/` | Identique, sauf `secrets.local.txt` absent | Non (attendu) |
| `config-repo/application.properties` | **Identique** | Non |
| `config-repo/lab-service.properties`, `transfusion-service.properties` | + `management.endpoint.health.show-details=never` (+ commentaire non ASCII) | Non : choix justifiable, mais divergence avec la valeur commune `always` (m1) |
| `services/stock-service`, `geo-service`, `_template-service` | **Identiques** | Non |
| `services/{donor,collection,lab,transfusion}-service` | `.gitkeep` remplacé par le code des services | Ajout |
| `GUIDE-DEVELOPPEMENT.md` | Une seule ligne (§2.1 MS1 : « à confirmer ») | Non |
| `README.md` | Bandeau d'état et liens vers les contrats | Non |
| `docs/contracts/events.md` | §4.3, 4.4, 4.7, 4.8 passés de « brouillon » à « implémenté », payloads complétés | Non (évolution attendue, statut global encore « brouillon ») |
| `docs/contracts/{donor,collection,lab,transfusion}-service.md` | Nouveaux | collection-service.md **tronqué** (M9) |

**Conclusion : aucune régression de code ni de configuration dans la partie de référence** (infrastructure, Keycloak, config-repo commun, MS4, MS7, modèle). Les problèmes viennent tous des 4 services ajoutés et de leur intégration.

### 6.3 Conformité par service (point 3)

| Critère | MS1 donor | MS2 collection | MS3 lab | MS5 transfusion |
|---|---|---|---|---|
| pom (3.5.6 / 2025.0.0 / 17 / A1) | OK (sans Lombok, sans `spring-rabbit-test` utile) | OK | OK (sans Feign ni Resilience4j : pas d'appel) | Partiel (m11) |
| Wrapper | OK | OK | OK (3.9.11) | OK |
| application.properties (nom, port, import, base) | OK, valeurs communes dupliquées (m2) | OK, URL H2 hors guide (m3) | OK, profil par défaut `dev`, non ASCII | OK (MySQL `damlink_transfusion`, surchargeable par variables d'environnement) |
| Package `com.damlink.<module>` | OK | OK | OK | OK |
| Structure §5.1 | OK | Écarts (m5) | OK | Écarts (m5) |
| Préfixe `/api/v1` = routes Gateway | OK | `/slots` non routé (M2) | OK | `/units/{code}/trace` en conflit (M3) |
| SecurityConfig + convertisseur de rôles | OK | Convertisseur en méthode privée (fonctionnel) | OK + chaîne H2 dev | OK |
| `@PreAuthorize` sur chaque méthode | OK | 3 GET sans (M5) | OK | `GET /hospitals/{id}` sans (M5) |
| Problem Details + `code` | Partiel (m4) | Partiel (m4) | OK | Partiel (m4) |
| DTO en records, aucune entité exposée | OK | OK | OK | OK |
| Profil de test §13.2 | `application-test.properties` OK, pas de `@ServiceIntegrationTest` | **application.properties de test** | **application.properties de test** | **application.properties de test** |
| `.properties` en ASCII | **Non** | Oui | **Non** | Oui |

---

## 7. Plan de correction (phase B, rien n'a été appliqué)

Les lots 1, 2, 3 et 5 sont indépendants et peuvent être menés en parallèle. Le lot 4 suit le lot 1. Le lot 6 peut accompagner chaque lot, et le lot 7 se fait en continu.

| Ordre | Lot | Contenu | Problèmes | Prérequis |
|---|---|---|---|---|
| 1 | **Identité du donneur (MS1 + MS2)** | Décision de contrat : comment MS2 obtient le `donorId` à partir du jeton (`GET /donors/me` relayé, ou nouvel endpoint d'éligibilité `/donors/me/eligibility`). Rattachement par `preferred_username` puis `sub` dans MS1 (demo-data §4). DTO distant MS2 sans `serviceAvailable`, repli distinct, 404 traité. Tests avec un vrai `sub` UUID | B1, B2, B3 | Décision d'équipe sur demo-data §4 |
| 2 | **MS5 → MS4** | Relais du jeton (`circuitbreaker.group.enabled=false` ou propagation du contexte), une seule couche de circuit breaker, `FallbackFactory` (404 → 404, 401/403 relayés, panne → 503). DTO `deliveredToHospitalId`/`expiryDate`. Test du jeton reçu | B4, B5 | — |
| 3 | **Routage** | `/api/v1/slots/**` dans la Gateway (ou déplacement de l'endpoint). Chemin de traçabilité MS5 hors `/units/**`. Retrait de la route MS6 après décision | M2, M3, m8 | Accord du coordinateur infra (Gateway) |
| 4 | **Événements MS1** | Validation des payloads (events.md §4.1, 4.2, 4.5, 4.8). MS1 : `RabbitMQConfig`, `EventPublisher` + `RabbitEventRelay`, 3 consommateurs idempotents (`processed_events`), files + DLQ, calcul de `nextEligibleDate` avec `min-days-between-donations` | M1, M9 (partie événements) | Lot 1 |
| 5 | **MS4 ↔ MS5 hôpitaux** | `DataInitializer` MS5 (hôpitaux 1 et 2), `@PreAuthorize`, client Feign MS4 → MS5 avec repli, interrupteur à `true` | M4, M5 | — |
| 6 | **Conformité et tests** | Profil de test §13.2 + `@ServiceIntegrationTest` (MS1, MS2, MS3, MS5), tests 401/403/200 de MS5, `.properties` en ASCII, URL H2, console H2 en dev, Problem Details (A5), relais après commit (A7), format de `bagCode`, `collectedAt` obligatoire, structure et Lombok | M6, M7, M8, m1 à m6, m11, m12 | — |
| 7 | **Documentation et démo** | Contrat MS2 complet, contrats MS1 et MS5 au format du modèle, events.md, demo-data.md (MS1, MS7, MS5), README, PROJECT_STATUS, rapport d'intégration, guide A8 (`URGENT`), preuves `docs/verification/<service>/`, collections Postman | M9, m7, c1, c2 | Lots 1 à 5 pour les valeurs finales |

Vérification de sortie de phase B : rejouer §4.3 de ce rapport. Attendu : étape 1 `CONFIRMED` avec `donorId=1`, étape 5 → 201 et unité `TRANSFUSED` dans MS4, 11 files avec 1 consommateur chacune.

---

## 8. Plan de déplacement (point 8 : analyse seulement)

### 8.1 Ce qui dépend du chemin actuel

| Élément | Dépendance | Impact d'un déplacement |
|---|---|---|
| `.idea/workspace.xml` | `last_opened_file_path` absolu (`C:/Users/Amine/Downloads/DamLink-integrated-MS1`). Les configurations Run utilisent `$PROJECT_DIR$` (config-server : `DAMLINK_CONFIG_REPO=file:/$PROJECT_DIR$/config-repo/`, *Working directory* `$PROJECT_DIR$/infrastructure/config-server`) | Faible : chemins relatifs au projet. Les configurations temporaires (`*Application`) sans *Working directory* continueront à créer `./data` à la racine (m9) |
| `.idea/DamLink-integrated-MS1.iml`, `modules.xml`, `compiler.xml` | Nom du module dérivé du nom du dossier | Après renommage, IntelliJ recrée les fichiers : à rouvrir proprement |
| `services/stock-service/.run`, `services/geo-service/.run` | `$MODULE_WORKING_DIR$` | Aucun |
| Config Server | `search-locations=${DAMLINK_CONFIG_REPO:file:../../config-repo/}`, relatif | Aucun si lancé depuis son dossier. `DAMLINK_CONFIG_REPO` **n'est pas définie** au niveau utilisateur |
| Bases H2 | `./data/<service>` relatif au dossier de lancement | À copier avec le dossier si l'on veut garder les données (racine `data/` et `services/*/data/`) |
| `keycloak/*.cmd` | `KC_HOME=C:\tools\keycloak-26.8.2` (absolu, indépendant du projet). `HERE=%~dp0` pour `secrets.local.txt` | Aucun ; `secrets.local.txt` est à régénérer ou recopier |
| Variable `DAMLINK_GEO_DB_PASSWORD` | Niveau utilisateur | Aucun |
| Postman (`docs/postman/*.json`) | Aucun chemin de fichier (0 occurrence de `C:`) | Aucun |
| Worktrees git | Aucun ici (pas de `.git`). La référence `Desktop\DamLink` a un worktree `DamLink-ms7` | Ne pas déplacer `Desktop\DamLink` sans `git worktree move` / `repair` |
| Documents | Chemins absolus seulement dans des preuves historiques (`docs/verification`, c3) et un exemple du README du config-server | Aucun |
| `.m2`, Maven Wrapper | `%USERPROFILE%\.m2` | Aucun |

### 8.2 Noms proposés

1. `C:\dev\damlink` (recommandé : court, hors Downloads et OneDrive, chemins Maven et H2 courts)
2. `C:\Users\Amine\dev\DamLink-integration`
3. `C:\projets\AWD-MT41\DamLink`

### 8.3 Procédure sans perte (à exécuter par Amin)

1. Arrêter tous les services DamLink (Ctrl+C ou Stop IntelliJ pour les services H2), puis **fermer IntelliJ** (sinon il réécrit `.idea` pendant la copie).
2. Vérifier qu'aucun port DamLink n'écoute : `8761, 8888, 8090, 8081-8087`.
3. Copier sans supprimer la source :
   `robocopy "C:\Users\Amine\Downloads\DamLink-integrated-MS1" "C:\dev\damlink" /E /COPY:DAT /DCOPY:T /XD target node_modules /R:1 /W:1 /LOG:C:\dev\damlink-copie.log`
   (garder `data\` pour conserver les bases H2 ; exclure `.idea` avec `/XD .idea` pour repartir proprement, recommandé).
4. Contrôler la copie avec `robocopy ... /L /E /XD target node_modules` (aucune différence attendue), puis comparer le nombre de fichiers.
5. Dans le nouveau dossier : `.\mvnw.cmd clean test` dans chaque projet (347 tests attendus).
6. Ouvrir **chaque projet dans sa propre fenêtre IntelliJ** (*Maven home* = Bundled), et créer les configurations `<service> :<port>` avec *Working directory* = `$MODULE_WORKING_DIR$` (config-server et services H2).
7. Recopier `keycloak\secrets.local.txt` depuis `Desktop\DamLink\keycloak\` ou relancer `keycloak\setup-realm.cmd`.
8. Rejouer la vérification rapide §19.2 (Eureka, files RabbitMQ, 401/200).
9. **Recommandé avant toute phase B** : la copie n'étant pas un dépôt git, créer une branche `feature/integration-ms1-ms2-ms3-ms5` dans un clone de `amin-zomita/DamLink` (`develop`) et y reporter les 4 services et les documents, plutôt que de travailler hors git.
10. Ne supprimer l'ancien dossier qu'après validation des étapes 5 à 8 (suppression manuelle, chemin littéral).

---

## 9. Fichiers modifiés par cet audit

- Créé : `docs/verification/audit/AUDIT-PHASE-A.md` (ce fichier).
- Produits par Maven et l'exécution : dossiers `target/` des 10 projets (dont `target/run.log`) ; bases H2 `services/donor-service/data/`, `services/collection-service/data/`, `services/lab-service/data/`.
- Données modifiées dans les bases de démo par le scénario (§4.3, aucune base supprimée).
- Aucun fichier source, de configuration ou de documentation modifié. Aucune commande git exécutée dans la copie (pas de `.git`). Dans `Desktop\DamLink` : lectures seules et `git status`/`git log`. `.idea/workspace.xml` a été réécrit à 12:56 par IntelliJ (ouvert sur le projet), et non par une commande de l'audit.
