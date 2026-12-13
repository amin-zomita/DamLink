# DamLink — réseau de don de sang et de gestion des poches

> **État de cette copie intégrée :** infrastructure, MS1 Donneurs, MS2 Collectes, MS3 Laboratoire, MS4 Stock, MS5 Transfusion et MS7 Géo-urgence sont présents. MS6 Qualité et le frontend Angular restent des emplacements/documentés, sans sources applicatives. L’intégration MS1 fournit l’API Donneurs et ses tests ; la publication/consommation RabbitMQ MS1 reste à implémenter après validation des payloads proposés dans les contrats. Les contrats communs sont dans [`docs/contracts/`](docs/contracts/).

DamLink suit le parcours d'une poche de sang, du donneur jusqu'au patient transfusé.
Cinq microservices suivent les étapes de la poche : Donneurs, Collectes, Laboratoire, Stock et Transfusion.
Deux services transverses complètent le parcours : Réclamations & Feedback (qualité de service) et Géo-urgence (recherche spatiale de donneurs).
Chaque service possède sa base, ses règles métier et son contrat ; ils communiquent par OpenFeign (synchrone) et RabbitMQ (asynchrone).
Mini-projet AWD MT-41, équipe de 6 : Java 17, Spring Boot 3.5.6, Spring Cloud 2025.0.0, Keycloak 26, Angular.

## Microservices

| Service | MS | Port | Base | Nom Eureka | Responsable |
|---|---|---|---|---|---|
| `donor-service` — Donneurs | MS1 | 8081 | H2 (fichier) | DONOR-SERVICE | à attribuer |
| `collection-service` — Collectes | MS2 | 8082 | H2 (fichier) | COLLECTION-SERVICE | à attribuer |
| `lab-service` — Laboratoire | MS3 | 8083 | H2 (fichier) | LAB-SERVICE | à attribuer |
| `stock-service` — Stock | MS4 | 8084 | MySQL `damlink_stock` | STOCK-SERVICE | Amin |
| `transfusion-service` — Transfusion | MS5 | 8085 | MySQL `damlink_transfusion` | TRANSFUSION-SERVICE | à attribuer |
| `quality-service` — Réclamations & Feedback | MS6 | 8086 | MongoDB `damlink_quality` | QUALITY-SERVICE | à attribuer |
| `geo-service` — Géo-urgence (commun) | MS7 | 8087 | PostgreSQL + PostGIS `damlink_geo` | GEO-SERVICE | équipe |

## Infrastructure

| Composant | Port | Rôle | URL de contrôle | Responsable |
|---|---|---|---|---|
| Eureka (`eureka-server`) | 8761 | Annuaire des services | http://localhost:8761 | Amin |
| Config Server (`config-server`) | 8888 | Paramètres centralisés (`config-repo/`, profil native) | http://localhost:8888/stock-service/default | Amin |
| Gateway (`gateway-service`) | 8090 | Point d'entrée unique : `http://localhost:8090/api/v1/...` | http://localhost:8090/actuator/health | Amin |
| Keycloak 26 ([`keycloak/`](keycloak/README.md)) | 8089 | Realm `damlink`, 7 rôles de realm, clients `damlink-web` / `damlink-postman` / `damlink-gateway` | http://localhost:8089/realms/damlink | Amin |
| RabbitMQ | 5672 / 15672 | Exchange topic `damlink.events`, DLX `damlink.events.dlx` | http://localhost:15672 | Amin |
| MySQL (XAMPP) | 3306 | Bases `damlink_stock`, `damlink_transfusion` (MS4, MS5) | panneau XAMPP | — |
| Front Angular (`damlink-web`) | 4200 | Interface des 7 rôles | http://localhost:4200 | équipe |
| [`_template-service`](services/_template-service/README.md) | 8099 | Modèle de microservice à copier ; lancé seulement pour les vérifications | http://localhost:8099/actuator/health | Amin |

Schéma et parcours d'une requête : [docs/architecture/infrastructure.md](docs/architecture/infrastructure.md).

## Démarrage pas à pas (Windows)

Chaque composant Spring se lance **depuis son propre dossier** avec `.\mvnw.cmd spring-boot:run` (PowerShell), une fenêtre par composant, ou par sa configuration Run IntelliJ « `<nom> :<port>` ». Arrêt : Ctrl+C dans la fenêtre ou Stop dans IntelliJ (jamais de kill pour un service H2, guide §8).

| # | Composant | Commande | Contrôle |
|---|---|---|---|
| 1 | RabbitMQ (service Windows) | `Get-Service RabbitMQ` → `Running` (sinon `Start-Service RabbitMQ` en administrateur) | http://localhost:15672 |
| 2 | XAMPP (si votre service utilise MySQL) | panneau XAMPP → *Start* MySQL ; MongoDB / PostgreSQL selon le service | port 3306 |
| 3 | Keycloak | `keycloak\start-keycloak.cmd` (laisser la fenêtre ouverte) | http://localhost:8089/realms/damlink → 200 |
| 4 | Realm (premier lancement seulement) | `keycloak\setup-realm.cmd` dans une autre fenêtre ; crée `keycloak\secrets.local.txt` | « Realm damlink pret » |
| 5 | Eureka | `cd infrastructure\eureka-server` puis `.\mvnw.cmd spring-boot:run` | http://localhost:8761 |
| 6 | Config Server | `cd infrastructure\config-server` puis `.\mvnw.cmd spring-boot:run` | http://localhost:8888/stock-service/default (2 `propertySources`) |
| 7 | Services | `cd services\<service>` puis `.\mvnw.cmd spring-boot:run` (dans n'importe quel ordre) | `http://localhost:<port>/actuator/health` → UP, visible dans Eureka |
| 8 | Gateway | `cd infrastructure\gateway-service` puis `.\mvnw.cmd spring-boot:run` | http://localhost:8090/actuator/health ; `/actuator/gateway/routes` (8 routes) |
| 9 | Front | `ng serve` dans `frontend\damlink-web` | http://localhost:4200 |

Un service démarré est routable par la Gateway en quelques secondes (délais Eureka de développement, guide §7.3). Vérification rapide : `GET http://localhost:8090/api/v1/units` sans jeton → 401.

## Démarrer depuis un clone neuf

1. `git clone https://github.com/amin-zomita/DamLink.git`, puis `git checkout develop`.
2. Keycloak 26 installé dans `C:\tools\keycloak-26.8.2` (sinon adapter `KC_HOME` en tête des deux scripts) ; lancer `keycloak\start-keycloak.cmd`, puis **`keycloak\setup-realm.cmd`** : il crée le realm et écrit les secrets clients de **votre** poste dans `keycloak\secrets.local.txt` (ignoré par git).
3. IntelliJ : ouvrir chaque projet (`infrastructure\eureka-server`, `infrastructure\config-server`, `infrastructure\gateway-service`, `services\<service>`) dans sa propre fenêtre ; *Maven home* = **Bundled**. Configurations Run nommées `<nom> :<port>` ; **Working directory = `$MODULE_WORKING_DIR$`** obligatoire pour le **config-server** (il lit `../../config-repo/`) et pour les **services H2** (base dans `./data`).
4. `.\mvnw.cmd test` dans chaque projet : vert sans aucun autre composant démarré.
5. Postman : *Import* de [`docs/postman/infrastructure.postman_collection.json`](docs/postman/infrastructure.postman_collection.json) et de [`docs/postman/damlink-local.postman_environment.json`](docs/postman/damlink-local.postman_environment.json) ; dans l'environnement « DamLink local », copier les secrets de `keycloak\secrets.local.txt` dans la valeur **courante** de `postman_client_secret` et `gateway_client_secret` ; exécuter « 0 · Jetons » puis « 1 · Infrastructure ». **Ne jamais exporter l'environnement rempli dans le dépôt.**

## Documentation

- [Guide de développement](GUIDE-DEVELOPPEMENT.md) (v1.1) : conventions, structure, sécurité, Feign, RabbitMQ, tests, phases. **C'est la règle du projet.**
- [Conception des microservices (v2)](docs/architecture/conception-v2.md) : fiches MS1–MS7, événements, résilience.
- [Architecture de l'infrastructure](docs/architecture/infrastructure.md) : schéma, ports, parcours d'une requête.
- [Contrats des services](docs/contracts/) : [modèle de contrat](docs/contracts/_modele-contrat.md), [catalogue des événements](docs/contracts/events.md), [données de démonstration](docs/contracts/demo-data.md).
- Contrats API : [MS2 — Collectes](docs/contracts/collection-service.md), [MS3 — Laboratoire](docs/contracts/lab-service.md), [MS4 — Stock](docs/contracts/stock-service.md), [MS5 — Transfusion](docs/contracts/transfusion-service.md), [MS7 — Géo-urgence](docs/contracts/geo-service.md).
- [Compte rendu d’intégration MS2/MS3/MS5](docs/integration-ms2-ms3-ms5.md) : changements, compatibilité des événements et validations restantes.
- [Keycloak](keycloak/README.md) : realm `damlink`, utilisateurs de démonstration, obtention d'un jeton.
- [Modèle de microservice](services/_template-service/README.md) : comment copier `_template-service`, checklist de la phase 1, profil de test.
- [Collection Postman de l'infrastructure](docs/postman/infrastructure.postman_collection.json) et son [environnement](docs/postman/damlink-local.postman_environment.json).
- [Preuves de l'infrastructure (I-0 à I-5)](docs/verification/infrastructure/README.md).
- [Annonce à l'équipe](docs/ANNONCE-EQUIPE.md).

## Règles Git

- `main` : versions validées et démontrables, on n'y travaille pas directement.
- `develop` : branche d'intégration.
- `main` et `develop` sont **protégées** : on n'y pousse jamais directement, tout passe par une PR avec 1 approbation.
- `feature/<msX>-<sujet>` (ex. `feature/ms4-reservation-units`) : une branche par phase, créée depuis `develop`.
- Une PR par phase vers `develop`, relue par le chef d'équipe et un membre ; commits *Conventional Commits* en français.
