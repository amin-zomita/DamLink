# DamLink — réseau de don de sang et de gestion des poches

> **État : I-1 à I-4 faits : Eureka, Config Server, Gateway, realm Keycloak `damlink` scripté, modèle de microservice `services/_template-service`.**
> `infrastructure/` contient les trois composants exécutables (voir leur README), `config-repo/` les paramètres communs et métier, et `keycloak/` les scripts rejouables du realm (7 rôles, 3 clients, 9 utilisateurs de démonstration, claim `hospital_id` : voir [keycloak/README.md](keycloak/README.md)). [`services/_template-service`](services/_template-service/README.md) est le point de départ de chaque service (sécurité, erreurs, Feign, RabbitMQ, tests ; section « Copier ce modèle »). Aucun microservice métier n'est encore exécutable. Preuves : `docs/verification/infrastructure/`.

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

| Composant | Port | Rôle | Responsable |
|---|---|---|---|
| Eureka (`eureka-server`) | 8761 | Annuaire des services | Amin |
| Config Server (`config-server`) | 8888 | Paramètres métier centralisés (`config-repo/`, profil native) | Amin |
| Gateway (`gateway-service`) | 8090 | Point d'entrée unique : `http://localhost:8090/api/v1/...` | Amin |
| Keycloak 26 ([`keycloak/`](keycloak/README.md)) | 8089 | Realm `damlink`, 7 rôles de realm, clients `damlink-web` / `damlink-postman` / `damlink-gateway` | Amin |
| RabbitMQ | 5672 / 15672 | Exchange topic `damlink.events`, DLX `damlink.events.dlx` | Amin |
| Front Angular (`damlink-web`) | 4200 | Interface des 7 rôles | équipe |
| [`_template-service`](services/_template-service/README.md) | 8099 | Modèle de microservice à copier ; lancé seulement pour les vérifications | Amin |

## Ordre de démarrage

1. MySQL (XAMPP), MongoDB, PostgreSQL (si besoin), RabbitMQ (service Windows)
2. Keycloak : `keycloak\start-keycloak.cmd` (puis `setup-realm.cmd` au premier lancement)
3. `eureka-server` (8761), puis `config-server` (8888)
4. Les microservices, dans n'importe quel ordre (l'exchange et les files sont déclarés par chacun)
5. `gateway-service` (8090)
6. Front : `ng serve` (4200)

## Documentation

- [Guide de développement](GUIDE-DEVELOPPEMENT.md) : conventions, structure, sécurité, Feign, RabbitMQ, tests, phases. **C'est la règle du projet.**
- [Conception des microservices (v2)](docs/architecture/conception-v2.md) : fiches MS1–MS7, événements, résilience.
- [Keycloak](keycloak/README.md) : realm `damlink`, utilisateurs de démonstration, obtention d'un jeton.
- [Modèle de microservice](services/_template-service/README.md) : comment copier `_template-service`, checklist de la phase 1, profil de test.
- [Contrats des services](docs/contracts/) : [modèle de contrat](docs/contracts/_modele-contrat.md), [catalogue des événements](docs/contracts/events.md), [données de démonstration](docs/contracts/demo-data.md).

## Règles Git

- `main` : versions validées et démontrables, on n'y travaille pas directement.
- `develop` : branche d'intégration.
- `feature/<msX>-<sujet>` (ex. `feature/ms4-reservation-units`) : une branche par phase, créée depuis `develop`.
- Une PR par phase vers `develop`, relue par le chef d'équipe et un membre ; commits *Conventional Commits* en français.
