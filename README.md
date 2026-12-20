# DamLink — réseau de don de sang et de gestion des poches

DamLink suit le parcours d'une poche de sang, du donneur jusqu'au patient transfusé.
Cinq microservices suivent les étapes de la poche : Donneurs, Collectes, Laboratoire, Stock et Transfusion.
Un service commun complète le parcours : Géo-urgence (recherche de donneurs proches d'un centre en pénurie).
Chaque service possède sa base, ses règles métier et son contrat ; ils communiquent par OpenFeign (synchrone) et RabbitMQ (asynchrone).
Mini-projet AWD MT-41, équipe de 6 : Java 17, Spring Boot 3.5.6, Spring Cloud 2025.0.0, Keycloak 26.

> **État du projet** (19/12/2026)
> - Les 6 microservices, l'infrastructure et le modèle de service sont présents : 10 projets Maven indépendants.
> - Les 8 événements du catalogue sont produits et consommés (10 files RabbitMQ) ; MS1 publie `donor.*` et consomme `donation.collected` et `bag.rejected`.
> - Le scénario complet de démonstration (guide §19.3) passe de bout en bout (lot B8) : [docs/DEMO-FINALE.md](docs/DEMO-FINALE.md).
> - Le **frontend Angular n'est pas développé** : `frontend/damlink-web` est un emplacement vide. L'API s'utilise avec Postman ou Swagger.
> - MS6 `quality-service` a été retiré du périmètre le 09/12/2026 ; le numéro MS6 et le port 8086 ne sont pas réattribués.
>
> Suivi détaillé : [docs/pilotage/ETAT-PROJET.md](docs/pilotage/ETAT-PROJET.md).

## Microservices

| Service | MS | Port | Base | Nom Eureka | Responsable |
|---|---|---|---|---|---|
| [`donor-service`](services/donor-service/README.md) — Donneurs | MS1 | 8081 | H2 (fichier) | DONOR-SERVICE | Ismail Hajali |
| [`collection-service`](services/collection-service/README.md) — Collectes | MS2 | 8082 | H2 (fichier) | COLLECTION-SERVICE | Nidhal Gouader |
| [`lab-service`](services/lab-service/README.md) — Laboratoire | MS3 | 8083 | H2 (fichier) | LAB-SERVICE | Mohamed Nasri |
| [`stock-service`](services/stock-service/README.md) — Stock | MS4 | 8084 | MySQL `damlink_stock` | STOCK-SERVICE | Amin |
| [`transfusion-service`](services/transfusion-service/README.md) — Transfusion | MS5 | 8085 | MySQL `damlink_transfusion` | TRANSFUSION-SERVICE | Anis Bouattay |
| [`geo-service`](services/geo-service/README.md) — Géo-urgence (commun) | MS7 | 8087 | PostgreSQL 17 `damlink_geo` + `cube` / `earthdistance` | GEO-SERVICE | équipe |

## Infrastructure

| Composant | Port | Rôle | URL de contrôle | Responsable |
|---|---|---|---|---|
| Eureka ([`eureka-server`](infrastructure/eureka-server/README.md)) | 8761 | Annuaire des services | http://localhost:8761 | Amin |
| Config Server ([`config-server`](infrastructure/config-server/README.md)) | 8888 | Paramètres centralisés (`config-repo/`, profil native) | http://localhost:8888/stock-service/default | Amin |
| Gateway ([`gateway-service`](infrastructure/gateway-service/README.md)) | 8090 | Point d'entrée unique : `http://localhost:8090/api/v1/...` | http://localhost:8090/actuator/health | Amin |
| Keycloak 26 ([`keycloak/`](keycloak/README.md)) | 8089 | Realm `damlink`, 7 rôles de realm, clients `damlink-web` / `damlink-postman` / `damlink-gateway` | http://localhost:8089/realms/damlink | Amin |
| RabbitMQ | 5672 / 15672 | Exchange topic `damlink.events`, DLX `damlink.events.dlx` | http://localhost:15672 | Amin |
| MySQL (XAMPP) | 3306 | Bases `damlink_stock` et `damlink_transfusion` (MS4, MS5), créées au premier démarrage | panneau XAMPP | — |
| PostgreSQL 17 | 5432 | Base `damlink_geo` (MS7), à créer une fois | service Windows | — |
| Front Angular (`damlink-web`) | 4200 | Interface des 7 rôles : **non développée** | — | équipe |
| [`_template-service`](services/_template-service/README.md) | 8099 | Modèle de microservice à copier ; lancé seulement pour les vérifications | http://localhost:8099/actuator/health | Amin |

Schéma et parcours d'une requête : [docs/architecture/infrastructure.md](docs/architecture/infrastructure.md).

**Actuator** : `/actuator/health` et `/actuator/info` sont publics ; tout le reste (`/actuator/metrics`, `/actuator/gateway/routes`) exige un jeton du rôle `ADMIN` (`admin1`), dans la Gateway, les 6 services et le modèle.

## Démarrage pas à pas (Windows)

Chaque composant Spring se lance **depuis son propre dossier**, une fenêtre PowerShell par composant.

| # | Composant | Commande | Contrôle |
|---|---|---|---|
| 1 | RabbitMQ (service Windows) | `Get-Service RabbitMQ` → `Running` (sinon `Start-Service RabbitMQ` en administrateur) | http://localhost:15672 |
| 2 | Bases | XAMPP → *Start* MySQL (MS4, MS5) ; PostgreSQL 17 démarré et variable `DAMLINK_GEO_DB_PASSWORD` définie (MS7) | ports 3306 et 5432 |
| 3 | Keycloak | `keycloak\start-keycloak.cmd` (laisser la fenêtre ouverte) | http://localhost:8089/realms/damlink → 200 |
| 4 | Realm (premier lancement seulement) | `keycloak\setup-realm.cmd` dans une autre fenêtre ; crée `keycloak\secrets.local.txt` | « Realm damlink pret » |
| 5 | Eureka | `cd infrastructure\eureka-server` puis `.\mvnw.cmd spring-boot:run` | http://localhost:8761 |
| 6 | Config Server | `cd infrastructure\config-server` puis `.\mvnw.cmd spring-boot:run` | http://localhost:8888/stock-service/default (2 `propertySources`) |
| 7a | MS1, MS2, MS3 (H2) | `cd services\<service>`, `.\mvnw.cmd package`, puis `java -jar target\<service>-1.0.0-SNAPSHOT.jar` | `http://localhost:<port>/actuator/health` → UP, visible dans Eureka |
| 7b | MS4, MS5, MS7 | `cd services\<service>` puis `.\mvnw.cmd spring-boot:run` (ou `java -jar`, comme en 7a) | idem |
| 8 | Gateway | `cd infrastructure\gateway-service` puis `.\mvnw.cmd spring-boot:run` | http://localhost:8090/actuator/health ; `/actuator/gateway/routes` avec un jeton `admin1` : 7 routes (6 services et le modèle) |

Les microservices démarrent dans n'importe quel ordre, mais toujours **après le Config Server** : sans lui, les nouvelles tentatives et les files d'erreurs de RabbitMQ ne sont pas configurées.

Un service démarré est routable par la Gateway en quelques secondes (délais Eureka de développement, guide §7.3). Vérification rapide : `GET http://localhost:8090/api/v1/units` sans jeton → 401.

### Arrêt

- **MS1, MS2, MS3 (H2)** : Ctrl+C dans la fenêtre du `java -jar`, puis vérifier « Graceful shutdown complete » dans le journal. Jamais d'arrêt forcé : la base H2 peut perdre des écritures. Ne pas les lancer avec `spring-boot:run`, car Ctrl+C y arrête brutalement la JVM.
- **Autres composants** : Ctrl+C, ou Stop dans IntelliJ.

## Démarrer depuis un clone neuf

1. `git clone https://github.com/amin-zomita/DamLink.git`, puis `git checkout develop`.
2. Keycloak 26 installé dans `C:\tools\keycloak-26.8.2` (sinon adapter `KC_HOME` en tête des deux scripts) ; lancer `keycloak\start-keycloak.cmd`, puis **`keycloak\setup-realm.cmd`** : il crée le realm et écrit les secrets clients de **votre** poste dans `keycloak\secrets.local.txt`.
3. PostgreSQL 17 : créer la base `damlink_geo` et définir la variable d'environnement `DAMLINK_GEO_DB_PASSWORD` (voir le [README de MS7](services/geo-service/README.md)). Les bases MySQL se créent seules.
4. `.\mvnw.cmd clean test` dans chacun des 10 projets : vert sans aucun autre composant démarré.
5. Régler IntelliJ (section suivante).
6. Postman : *Import* de [`docs/postman/infrastructure.postman_collection.json`](docs/postman/infrastructure.postman_collection.json) et de [`docs/postman/damlink-local.postman_environment.json`](docs/postman/damlink-local.postman_environment.json) ; dans l'environnement « DamLink local », copier les secrets de `keycloak\secrets.local.txt` dans la valeur **courante** de `postman_client_secret` et `gateway_client_secret` ; exécuter « 0 · Jetons » puis « 1 · Infrastructure ». **Ne jamais exporter l'environnement rempli dans le dépôt.**

## Configuration du poste

**IntelliJ**
- Une fenêtre par projet : ouvrir `infrastructure\eureka-server`, `infrastructure\config-server`, `infrastructure\gateway-service` et chaque `services\<service>` séparément, jamais la racine du dépôt. *Maven home* = **Bundled**.
- Configurations Run nommées `<service> :<port>` (ex. `donor-service :8081`). MS4 et MS7 fournissent la leur dans `.run/`.
- **Working directory = `$MODULE_WORKING_DIR$`** dans chaque configuration. Sinon, MS1, MS2 et MS3 créent leur base H2 dans `./data` à la racine du dépôt : on obtient deux jeux de données, et les données semblent perdues selon le mode de lancement. Le Config Server ne trouve pas non plus `../../config-repo/`.

**Keycloak**
- `keycloak\secrets.local.txt` est ignoré par git : il n'existe ni dans un clone, ni dans une copie du dépôt. Après un clone ou un déplacement du dossier, relancer `keycloak\setup-realm.cmd` (Keycloak démarré) pour le recréer.

## Documentation

**Règles et conception**
- [Guide de développement](GUIDE-DEVELOPPEMENT.md) (v1.4) : conventions, structure, sécurité, Feign, RabbitMQ, tests, phases. **C'est la règle du projet.**
- [Conception des microservices (v2)](docs/architecture/conception-v2.md) : fiches des services, événements, résilience.
- [Architecture de l'infrastructure](docs/architecture/infrastructure.md) : schéma, ports, parcours d'une requête.
- [Modèle de microservice](services/_template-service/README.md) : comment copier `_template-service`, checklist de la phase 1, profil de test.
- [Keycloak](keycloak/README.md) : realm `damlink`, utilisateurs de démonstration, obtention d'un jeton.

**Contrats**
- Services : [MS1 — Donneurs](docs/contracts/donor-service.md), [MS2 — Collectes](docs/contracts/collection-service.md), [MS3 — Laboratoire](docs/contracts/lab-service.md), [MS4 — Stock](docs/contracts/stock-service.md), [MS5 — Transfusion](docs/contracts/transfusion-service.md), [MS7 — Géo-urgence](docs/contracts/geo-service.md).
- Commun : [catalogue des événements](docs/contracts/events.md), [données de démonstration](docs/contracts/demo-data.md), [modèle de contrat](docs/contracts/_modele-contrat.md).

**Postman**
- [Infrastructure](docs/postman/infrastructure.postman_collection.json), [MS7](docs/postman/geo-service.postman_collection.json) et leur [environnement](docs/postman/damlink-local.postman_environment.json).

**Pilotage et historique**
- [État du projet](docs/pilotage/ETAT-PROJET.md) et [plan d'action](docs/pilotage/PLAN-ACTION.md).
- [Compte rendu d'intégration MS2/MS3/MS5](docs/integration-ms2-ms3-ms5.md) (document historique), [annonce à l'équipe](docs/ANNONCE-EQUIPE.md) (message du démarrage).

## Preuves

| Lot | Sujet | Preuves |
|---|---|---|
| Synthèse | Chaque problème de l'audit : lot, commit, preuve, statut | [SYNTHESE-B.md](docs/verification/integration/SYNTHESE-B.md) |
| Phase A | Audit complet en lecture seule | [AUDIT-PHASE-A.md](docs/verification/audit/AUDIT-PHASE-A.md) |
| B1 | Identité du donneur (MS1, MS2) | [B1-identite-donneur.txt](docs/verification/integration/B1-identite-donneur.txt), [B1-tests.txt](docs/verification/integration/B1-tests.txt) |
| B2 | Transfusion et stock (MS5, MS4) | [B2-transfusion-stock.txt](docs/verification/integration/B2-transfusion-stock.txt), [B2-tests.txt](docs/verification/integration/B2-tests.txt) |
| B3 | Routage de la Gateway | [B3-routage.txt](docs/verification/integration/B3-routage.txt), [B3-tests.txt](docs/verification/integration/B3-tests.txt) |
| B4 | Événements du donneur (MS1, MS7) | [B4-evenements-donneur.txt](docs/verification/integration/B4-evenements-donneur.txt), [B4-tests.txt](docs/verification/integration/B4-tests.txt) |
| B5 | Chaîne de la poche (MS2, MS3, MS4) | [B5-chaine-poche.txt](docs/verification/integration/B5-chaine-poche.txt), [B5-tests.txt](docs/verification/integration/B5-tests.txt) |
| B6 | Sécurité et circuits Feign | [B6-securite.txt](docs/verification/integration/B6-securite.txt), [B6-circuits.txt](docs/verification/integration/B6-circuits.txt), [B6-tests.txt](docs/verification/integration/B6-tests.txt) |
| B7a | Replis 4xx, codes d'erreur, Actuator, désactivation d'un donneur | [B7a-gateway.txt](docs/verification/integration/B7a-gateway.txt), [B7a-tests.txt](docs/verification/integration/B7a-tests.txt) |
| B7b | Documentation, retrait de MS6, Actuator de la Gateway et du modèle | dossier [integration/](docs/verification/integration/) (fichiers `B7b-*.txt`) |
| I-0 à I-5 | Infrastructure | [infrastructure/](docs/verification/infrastructure/README.md) |
| S-1, S-2 | MS4 Stock | [stock-service/](docs/verification/stock-service/) |
| G-1, G-2 | MS7 Géo-urgence | [geo-service/](docs/verification/geo-service/) |

## Règles Git

- `main` : versions validées et démontrables, on n'y travaille pas directement.
- `develop` : branche d'intégration.
- `main` et `develop` sont **protégées** : on n'y pousse jamais directement, tout passe par une PR avec 1 approbation.
- `feature/<msX>-<sujet>` (ex. `feature/ms4-reservation-units`) : une branche par phase, créée depuis `develop`.
- Une PR par phase vers `develop`, relue par le chef d'équipe et un membre ; commits *Conventional Commits* en français.
