# Rapport A : implémentation Docker de DamLink (lot D)

- **Date** : 26/12/2026 · **Branche** : `feature/docker` (depuis `develop`, `23d2f20`) · **Auteur** : Agent Supervisor, pour Amin
- **Objectif** : appliquer à DamLink les notions de l'atelier Docker (`Desktop\atelier-docker`) et obtenir une plateforme complète, intégrée et testée, qui démarre par `docker compose up`.
- **Guide d'utilisation** : [docker/README.md](../../docker/README.md) (architecture, commandes, choix expliqués, dépannage).

## 1. Ce que l'atelier enseigne et ce que DamLink en retient

L'atelier comporte deux parties :
1. **Dockerisation d'un microservice** : `Dockerfile` à la racine (`FROM eclipse-temurin:17`, `EXPOSE`, `ADD target/*.jar`, `ENTRYPOINT ["java","-jar",...]`), `mvn clean install`, `docker build -t demo .`, `docker run -p 8083:8080 --name demoContainer demo`, puis Docker Hub (`docker tag`, `docker push`) et test dans KillerCoda (`docker pull`, `docker run`).
2. **Docker Compose** : toute la pile (Gateway, Eureka, Config Server, Keycloak, MySQL, microservices) dans `docker-compose.yml` avec `services`, `build`, `image`, `ports`, `depends_on`, `environment`, `volumes` ; règle critique : **dans un conteneur, `localhost` est le conteneur lui-même**, on appelle les autres par leur nom de service ; ordre de vérification : conteneurs UP → Eureka → Gateway → Keycloak.

DamLink applique toutes ces notions et ajoute les bonnes pratiques nécessaires à une architecture de 13 conteneurs : construction multi-étapes, utilisateur non-root, contrôles de santé, ordre de démarrage par santé, réseaux séparés, volumes nommés, secrets hors de Git, ancres YAML contre la redondance. Correspondance détaillée : [docker/README.md §8](../../docker/README.md#8-de-latelier-à-damlink).

## 2. Fichiers créés et modifiés

**Aucun fichier de code, `pom.xml` ni `application*.properties` de service n'est modifié.** Le lancement natif reste identique (preuve : §7, 921 tests).

| Fichier | Statut | Rôle |
|---|---|---|
| `docker-compose.yml` | créé | pile complète : 14 services (dont le modèle, à la demande), 2 réseaux, 8 volumes |
| `infrastructure/{eureka-server,config-server,gateway-service}/Dockerfile` | créés | images de l'infrastructure Spring Cloud |
| `services/{donor,collection,lab,stock,transfusion,geo}-service/Dockerfile`, `services/_template-service/Dockerfile` | créés | images des microservices |
| `.dockerignore` dans les 10 projets | créés | contexte de build réduit à `pom.xml` + `src/` |
| `config-repo/application-docker.properties` | créé | profil `docker` commun : Eureka, RabbitMQ, clés Keycloak par noms de service |
| `config-repo/{stock,transfusion,geo}-service-docker.properties` | créés | URL des bases dans les conteneurs |
| `.env.example` | créé | modèle des variables, sans secret |
| `docker/init-env.ps1` | créé | crée et complète `.env` (ignoré par git) |
| `docker/keycloak/damlink-realm.json` | créé | realm `damlink` importé dans Keycloak, sans secret |
| `docker/keycloak/sanitize-realm.py` | créé | nettoyage de l'export du Keycloak natif |
| `docker/mariadb/init/01-damlink-databases.sql` | créé | bases de MS4 et MS5, droits de l'utilisateur `damlink` |
| `docker/verifier-pile.ps1` | créé | vérification automatique (conteneurs, Eureka, sécurité, RabbitMQ, persistance) |
| `docker/README.md` | créé | guide Docker |
| `docs/rapports/RAPPORT-DOCKER.md`, `docs/rapports/RAPPORT-PROJET.md` | créés | rapports A et B |
| `CLAUDE.md` | modifié | section « Docker (lot D) » : architecture, commandes, workflow |
| `docs/pilotage/PLAN-ACTION.md`, `docs/pilotage/ETAT-PROJET.md` | modifiés | lot D : périmètre, décisions, état |
| `docs/verification/integration/D-*.txt` | créés | preuves |

## 3. Architecture Docker mise en place

```mermaid
flowchart TB
  client["Poste : Postman, curl, navigateur"] -->|127.0.0.1:8090| gw[gateway-service]
  client -->|127.0.0.1:8089| kc[keycloak]
  gw --> eu[eureka-server]
  gw -->|lb://| ms[MS1 MS2 MS3 MS4 MS5 MS7]
  ms --> cs[config-server] --> repo[(config-repo/ monté en lecture seule)]
  ms --> eu
  ms <-->|événements| mq[rabbitmq]
  ms -->|clés JWT| kc
  ms4[MS4, MS5] --> mdb[(mariadb)]
  ms7[MS7] --> pg[(postgres)]
```

| Couche | Conteneurs | Image |
|---|---|---|
| Données | `mariadb`, `postgres` | officielles `mariadb:10.11`, `postgres:17-alpine` |
| Messagerie | `rabbitmq` | officielle `rabbitmq:4.1-management-alpine` |
| Sécurité | `keycloak` | officielle `quay.io/keycloak/keycloak:26.8.2` (même version que le poste) |
| Spring Cloud | `eureka-server`, `config-server`, `gateway-service` | construites depuis le dépôt |
| Métier | `donor-service`, `collection-service`, `lab-service`, `stock-service`, `transfusion-service`, `geo-service` (+ `template-service` à la demande) | construites depuis le dépôt |

### Ordre de démarrage (dépendances par état de santé)

```
mariadb, postgres, rabbitmq, keycloak, eureka-server   (en parallèle)
  └─ config-server                     (attend eureka-server healthy)
       ├─ donor-, collection-, lab-service   (attendent config-server et rabbitmq)
       ├─ stock-service                (+ mariadb)
       │    └─ transfusion-service     (+ mariadb, après stock-service : ordre de DEMO-FINALE.md)
       └─ geo-service                  (+ postgres)
gateway-service                        (attend eureka-server et keycloak)
```

## 4. Microservices dockerisés

| Conteneur | Projet | Port interne | Profils Spring | Base / volume | Réseaux |
|---|---|---|---|---|---|
| `eureka-server` | `infrastructure/eureka-server` | 8761 (publié) | — | — | damlink-net |
| `config-server` | `infrastructure/config-server` | 8888 | native | `./config-repo` (lecture seule) | damlink-net |
| `gateway-service` | `infrastructure/gateway-service` | 8090 (publié) | — | — | damlink-net |
| `donor-service` (MS1) | `services/donor-service` | 8081 | dev, docker | H2, volume `donor-data` | damlink-net |
| `collection-service` (MS2) | `services/collection-service` | 8082 | dev, docker | H2, volume `collection-data` | damlink-net |
| `lab-service` (MS3) | `services/lab-service` | 8083 | dev, docker | H2, volume `lab-data` | damlink-net |
| `stock-service` (MS4) | `services/stock-service` | 8084 | dev, docker | MariaDB `damlink_stock` | damlink-net, damlink-data |
| `transfusion-service` (MS5) | `services/transfusion-service` | 8085 | dev, docker | MariaDB `damlink_transfusion` | damlink-net, damlink-data |
| `geo-service` (MS7) | `services/geo-service` | 8087 | dev, docker | PostgreSQL `damlink_geo` | damlink-net, damlink-data |
| `template-service` | `services/_template-service` | 8099 | dev, docker | H2, volume `template-data` | damlink-net |

Le profil `dev` est gardé, comme en natif, pour les données de démonstration (`DataInitializer`) ; le profil `docker` ajoute l'adressage des conteneurs.

**Structure commune des Dockerfiles** (exemple MS4) :
```dockerfile
FROM maven:3.9-eclipse-temurin-17 AS build          # étape 1 : compiler
WORKDIR /build
COPY pom.xml .
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -Dmaven.test.skip=true package && cp target/*.jar /build/app.jar

FROM eclipse-temurin:17-jre-alpine                   # étape 2 : exécuter
RUN addgroup -S damlink && adduser -S -G damlink damlink && mkdir -p /app/data && chown -R damlink:damlink /app
WORKDIR /app
COPY --from=build --chown=damlink:damlink /build/app.jar app.jar
USER damlink
EXPOSE 8084
ENV JAVA_OPTS="-XX:MaxRAMPercentage=65 -XX:+ExitOnOutOfMemoryError"
HEALTHCHECK --interval=10s --timeout=5s --start-period=120s --retries=12 CMD wget -q -O /dev/null http://localhost:8084/actuator/health || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
```

## 5. Réseaux, volumes, bases de données et variables d'environnement

### Réseaux
| Réseau | Type | Membres | Pourquoi |
|---|---|---|---|
| `damlink-net` | bridge | tous sauf les bases | communication par noms de service (DNS de Docker) |
| `damlink-data` | bridge **interne** (`internal: true`) | `mariadb`, `postgres`, MS4, MS5, MS7 | les bases ne sont joignables que par leurs services, sans sortie ni port publié |

### Ports publiés (127.0.0.1 seulement)
| Hôte | Conteneur | Remarque |
|---|---|---|
| 8090 | gateway-service:8090 | seul point d'entrée de l'API |
| 8089 | keycloak:8080 | jetons et console ; même URL qu'en natif |
| 8761 | eureka-server:8761 | tableau de bord |
| 15673 | rabbitmq:15672 | console ; 15673 pour ne pas heurter le RabbitMQ natif |

MySQL (3306), PostgreSQL (5432) et RabbitMQ (5672) ne sont **pas** publiés : les services natifs du poste peuvent rester démarrés. Keycloak, Eureka et la Gateway natifs doivent être arrêtés avant `docker compose up`.

### Volumes nommés (survivent à `docker compose down`)
`mariadb-data`, `postgres-data`, `rabbitmq-data`, `keycloak-data`, `donor-data`, `collection-data`, `lab-data`, `template-data`. Seul `docker compose down -v` les efface.

### Bases de données
| Service | Moteur | Base | Utilisateur | Création |
|---|---|---|---|---|
| MS1, MS2, MS3 | H2 fichier | `/app/data/<service>` | `sa` | par Hibernate (`ddl-auto=update`) |
| MS4 | MariaDB 10.11 | `damlink_stock` | `damlink` | `01-damlink-databases.sql` + Hibernate |
| MS5 | MariaDB 10.11 | `damlink_transfusion` | `damlink` | idem |
| MS7 | PostgreSQL 17 | `damlink_geo` | `postgres` | `POSTGRES_DB` ; extensions `cube`, `earthdistance` par `geo-indexes.sql` |

### Variables d'environnement

**Fichier `.env`** (ignoré par git ; modèle `.env.example` ; rempli par `docker\init-env.ps1`) :
| Variable | Utilisée par | Contenu |
|---|---|---|
| `DOCKERHUB_NAMESPACE`, `DAMLINK_TAG` | noms d'images | `damlink`, `1.0` (atelier : `username/repository:tag`) |
| `KEYCLOAK_ADMIN_PASSWORD` | keycloak | compte `admin` de la console (aléatoire) |
| `DAMLINK_DEMO_PASSWORD` | keycloak (import du realm) | mot de passe de démo des 9 utilisateurs (celui de `keycloak/README.md`) |
| `DAMLINK_POSTMAN_CLIENT_SECRET`, `DAMLINK_GATEWAY_CLIENT_SECRET` | keycloak (import) | secrets clients, repris de `keycloak\secrets.local.txt` s'il existe, sinon aléatoires |
| `MARIADB_ROOT_PASSWORD`, `MARIADB_PASSWORD` | mariadb, MS4, MS5 | aléatoires |
| `POSTGRES_PASSWORD` | postgres, MS7 | aléatoire |
| `RABBITMQ_USER`, `RABBITMQ_PASSWORD` | rabbitmq, services | `damlink`, aléatoire |

**Variables fixées dans `docker-compose.yml`** (sans secret) :
| Variable | Conteneurs | Effet |
|---|---|---|
| `SPRING_PROFILES_ACTIVE=dev,docker` | services métier | données de démo et profil Docker |
| `SPRING_CONFIG_IMPORT=optional:configserver:http://config-server:8888` | services métier | Config Server joint par son nom |
| `SPRING_RABBITMQ_USERNAME/PASSWORD`, `SPRING_DATASOURCE_USERNAME/PASSWORD` | services métier | identifiants venant de `.env` |
| `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE`, `EUREKA_INSTANCE_HOSTNAME` | config-server, gateway | ils ne lisent pas `config-repo` |
| `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_JWK_SET_URI` | gateway | clés Keycloak par le réseau interne |
| `DAMLINK_CONFIG_REPO=file:/config-repo/` | config-server | dépôt de configuration monté |
| `KC_HOSTNAME=http://localhost:8089`, `KC_HOSTNAME_BACKCHANNEL_DYNAMIC`, `KC_HEALTH_ENABLED` | keycloak | émetteur des jetons identique au natif, santé |
| `TZ=Africa/Tunis` | tous | même fuseau que le poste |

**Profil Spring `docker`** (`config-repo`, servi par le Config Server) : `eureka.client.service-url.defaultZone=http://eureka-server:8761/eureka/`, `eureka.instance.hostname=${spring.application.name}`, `spring.rabbitmq.host=rabbitmq`, `spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://keycloak:8080/...`, et l'URL de base de MS4, MS5 et MS7.

## 6. Commandes

| Action | Commande (racine du dépôt) |
|---|---|
| Préparer `.env` (une fois) | `powershell -ExecutionPolicy Bypass -File docker\init-env.ps1` |
| Construire | `docker compose build` |
| Démarrer (et construire si besoin) | `docker compose up -d --build` |
| État | `docker compose ps` |
| Journaux | `docker compose logs -f [service]` |
| Arrêter (données conservées) | `docker compose down` |
| Redémarrer la pile | `docker compose up -d` |
| Redémarrer un service | `docker compose restart <service>` |
| Reconstruire un service | `docker compose up -d --build <service>` |
| Vérifier | `powershell -ExecutionPolicy Bypass -File docker\verifier-pile.ps1 [-Persistance]` |
| Effacer toutes les données Docker | `docker compose down -v` |

## 7. Tests et validation

### 7.1 Validation statique (avant l'installation de Docker, 26/12)
| Contrôle | Résultat |
|---|---|
| `docker-compose.yml` analysé (PyYAML) : services, dépendances sans cycle, réseaux et volumes déclarés, montages existants, ports seulement sur 127.0.0.1, aucun secret en clair, toutes les variables présentes dans `.env.example` | OK, après correction d'un défaut trouvé : un « ` : ` » dans les messages `${VAR:?…}` cassait le YAML |
| Tags des 6 images officielles (Docker Hub, Quay) | existent tous |
| Config Server natif interrogé pour `stock-service`, profils `dev,docker` | sert `stock-service-docker` et `application-docker` avant les fichiers de base ; `${spring.application.name}` transmis tel quel (résolu par le client) |
| `damlink-realm.json` | aucun champ sensible (`secretData`, `privateKey`, secret en clair) ; 3 variables DamLink à résoudre à l'import |
| `docker\init-env.ps1` | crée `.env`, ignoré par git ; idempotent ; aucun secret affiché |
| Syntaxe PowerShell de `init-env.ps1` et `verifier-pile.ps1` | 0 erreur |
| Revue indépendante (agent auditor, lecture seule) | voir §7.4 |

### 7.2 Non-régression Maven (`mvnw clean test`, lancement natif)
| Projet | Tests | Échecs |
|---|---|---|
| eureka-server | 1 | 0 |
| config-server | 2 | 0 |
| gateway-service | 43 | 0 |
| _template-service | 24 | 0 |
| donor-service (MS1) | 188 | 0 |
| collection-service (MS2) | 137 | 0 |
| lab-service (MS3) | 110 | 0 |
| stock-service (MS4) | 247 | 0 |
| transfusion-service (MS5) | 82 | 0 |
| geo-service (MS7) | 87 | 0 |
| **Total** | **921** | **0** |

Identique au 21/12 : le lot D ne change rien au lancement natif. Preuve : [D-tests.txt](../verification/integration/D-tests.txt).

### 7.3 Tests de la pile Docker

**Sur le poste d'Amin (26 et 27/12) : construction réussie, exécution impossible.**
- **Environnement** :
  - Docker Desktop 29.10.2, Compose v5.8.1 ;
  - backend **Docker VMM** : WSL 2 ne démarre pas sur ce PC ;
  - 10 Go de mémoire, 6 processeurs.
- **Construction** : `docker compose build` produit les 9 images DamLink en 176 s.

  | Image | Taille |
  |---|---|
  | config-server, gateway-service, eureka-server | 370 à 376 Mo |
  | services métier | 439 à 446 Mo |

  Le premier essai a échoué : une coupure réseau a interrompu le téléchargement d'une dépendance Maven (`reactor-core`). Correction dans les 10 `Dockerfile` :
  - jusqu'à 3 essais de `mvn package` ;
  - cache Maven en `sharing=locked`, pour qu'il n'y ait pas d'écriture concurrente entre les constructions parallèles.
- **Exécution** : aucun conteneur ne démarre. Les 13 conteneurs restent en `Created`, et même `docker run --rm hello-world` ne rend pas la main.
  - Journal de Docker Desktop : « starting grpcfuse fileserver: listening on vsock:4099: Une opération de socket a rencontré un réseau inactif ».
  - Cause : `vmcompute.exe` (Hyper-V Host Compute Service) et le pilote `hvsocket` sont absents de Windows, alors que les fonctions Hyper-V apparaissent activées.
  - Plusieurs redémarrages de Windows n'y ont rien changé.
  - La construction fonctionne quand même, car BuildKit n'utilise pas ce socket.

**Décision (27/12) : l'exécution se teste dans GitHub Codespaces.**
- Environnement : Linux, Docker préinstallé, 4 cœurs, 16 Go, décrit par `.devcontainer/devcontainer.json`.
- Les scripts Linux équivalents aux scripts PowerShell suivent la même logique et produisent les mêmes preuves : `docker/init-env.sh`, `docker/verifier-pile.sh [--persistance]`, `docker/scenario-demo.sh`.
- Avant le commit, ils ont été validés hors Docker : shellcheck sans avertissement, et fonctions testées contre une fausse Gateway.
- Mode d'emploi : [docker/README.md §9](../../docker/README.md).
- Résultats attendus dans `docs/verification/integration/` :
  - `D-verification.txt` : conteneurs, Eureka, matrice de sécurité, RabbitMQ ;
  - `D-scenario.txt` : scénario DEMO-FINALE complet ;
  - `D-persistance.txt` : arrêt propre des services H2 et données conservées après `docker compose down` puis `up`.

**Premier passage dans Codespaces (27/12, commit `1824fed`, 4 cœurs, Docker 29.10.2, Compose 2.40.3)** :

| Preuve | Résultat | Remarque |
|---|---|---|
| `D-verification.txt` | 43/43 | 13 conteneurs healthy, 8 applications Eureka, 31 contrôles de sécurité, 10 files RabbitMQ, DLQ vides |
| `D-scenario.txt` | 34/34 | scénario DEMO-FINALE complet ; alerte en 1 s, MS4 retrouve MS5 en 17 s, aucune ligne 500 dans les journaux |
| `D-persistance.txt` | 56/57 | arrêt propre de collection-service non prouvé ; totaux MS4 et MS7 lus à `null` (faux positif) |

Les trois points relevés par Amin sont corrigés dans les scripts, en `.sh` comme en `.ps1` :
1. **Arrêt propre des services H2.**
   - Le délai de grâce était déjà de 40 s pour tous les services Java (`stop_grace_period`, vérifié par `docker compose config`). L'hypothèse d'un SIGKILL à 10 s est donc écartée.
   - Le contrôle ne lisait que les 40 dernières lignes du journal. Il lit maintenant tout le journal depuis l'instant de l'arrêt, toujours avant `docker compose down`.
   - Il relève aussi le code de sortie du conteneur : 143 signifie que SIGTERM a été traité, 137 que le conteneur a été tué.
   - En cas d'échec, les lignes utiles du journal sont recopiées dans la preuve.
2. **Persistance MS4 et MS7.** Le nombre d'éléments est sous `page.totalElements` (format Spring Data VIA_DTO, contrats MS4 et MS7), alors que MS1 le place à la racine. Le contrôle lit maintenant les deux formes, et un total `null` ou vide le fait échouer.
3. **Libellé du 404 de `/patients/1/transfusions`.** Le 404 n'est accepté que si son code est `PATIENT_NOT_FOUND`. Ce 404 métier prouve que la sécurité a laissé passer le rôle. Le libellé le dit maintenant explicitement.

<!-- RESULTATS-DOCKER : compléter avec le second passage -->

### 7.4 Revue de l'agent auditor
Revue statique indépendante du 26/12 (agent auditor, lecture seule, sources de Spring Boot 3.5.6 et Spring Cloud consultées) : **aucun constat bloquant ni majeur**, les 5 contraintes d'Amin respectées. Vérifié notamment : aucun `JwtDecoder` personnalisé (le couple `issuer-uri` + `jwk-set-uri` valide bien `iss`), aucun `localhost` utile restant dans `src/main` hors propriétés redirigées, Feign par noms Eureka, files et DLQ déclarées par les services, `/actuator/health` public partout, priorité des variables d'environnement sur le Config Server, `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE` lié correctement.

| # | Constat (mineur) | Suite donnée |
|---|---|---|
| 1 | marge hors tas faible : 75 % de 768 Mo | **corrigé** : `MaxRAMPercentage=65` |
| 2 | double import du Config Server : un WARN par démarrage | documenté (`docker/README.md` §5.3) ; code interdit de modification |
| 3 | mot de passe de démo dans `init-env.ps1` | accepté : déjà public dans `keycloak/README.md`, démo uniquement |
| 4 | fichiers Docker en CRLF sur un clone Windows | **corrigé** : `.gitattributes` force LF (Dockerfile, compose, `docker/**`) |
| 5 | identifiants appliqués seulement à la création des volumes | documenté (dépannage de `docker/README.md`) |
| 6 | MS7 utilise le superutilisateur `postgres` | accepté pour la démo, comme en natif |
| 7 | `-DskipTests` compile les tests | **corrigé** : `-Dmaven.test.skip=true` |
| 8 | commentaire `/app/data` trompeur dans l'infrastructure | **corrigé** |

Vérifié aussi en natif par le supervisor : le Config Server sert le profil `docker` (voir §7.1) ; la Gateway lancée avec les variables du compose vise bien `eureka-server` et construit son décodeur sur `jwk-set-uri`. Constat antérieur au lot, hors périmètre : si Keycloak est injoignable, la Gateway répond **500** au lieu de 401 ou 503 (exception `AuthenticationServiceException` de Spring Security réactif) ; à traiter dans un lot de code si Amin le décide.

## 8. Limites et suites possibles
- Keycloak en mode `start-dev` (base interne, HTTP) : suffisant pour la démonstration ; en production, base PostgreSQL dédiée, HTTPS et `start --optimized`.
- Le modèle `template-service` n'est démarré qu'à la demande (profil Compose `template`).
- Publication Docker Hub et test KillerCoda : prêts (`DOCKERHUB_NAMESPACE`, `docker compose push`), non exécutés sans accord ni compte d'Amin.
- `docs\demo\terminal-demo.ps1` : `Files`, `Demarrer*`, `Arreter*` restent propres au mode natif ; contre Docker, utiliser `docker\verifier-pile.ps1` et `docker compose`.
