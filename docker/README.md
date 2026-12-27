# DamLink dans Docker (lot D)

Toute la plateforme (infrastructure, Spring Cloud, 6 microservices) démarre avec **une seule commande**, sans Java, Maven, XAMPP, PostgreSQL, RabbitMQ ni Keycloak installés sur le poste : seul Docker Desktop est nécessaire.

> Référence pédagogique : l'atelier `Desktop\atelier-docker` (« Dockerisation d'un MS » et « Docker Compose : application multi-conteneurs »). Le tableau du §8 relie chaque notion de l'atelier à son application dans DamLink.

## 1. Architecture Docker

```mermaid
flowchart LR
  subgraph hote["Poste (127.0.0.1)"]
    client["Postman / curl / navigateur"]
  end
  subgraph net["Réseau damlink-net"]
    gw["gateway-service :8090"]
    eu["eureka-server :8761"]
    cs["config-server :8888"]
    kc["keycloak :8080"]
    mq["rabbitmq :5672"]
    ms1["donor-service :8081<br/>H2 (volume)"]
    ms2["collection-service :8082<br/>H2 (volume)"]
    ms3["lab-service :8083<br/>H2 (volume)"]
    ms4["stock-service :8084"]
    ms5["transfusion-service :8085"]
    ms7["geo-service :8087"]
  end
  subgraph data["Réseau interne damlink-data (aucun port publié)"]
    mdb[("mariadb :3306<br/>damlink_stock, damlink_transfusion")]
    pg[("postgres :5432<br/>damlink_geo (cube, earthdistance)")]
  end
  client -- "8090" --> gw
  client -- "8089 (jetons)" --> kc
  client -- "8761, 15673 (consoles)" --> eu
  gw -- "lb:// via Eureka" --> ms1 & ms2 & ms3 & ms4 & ms5 & ms7
  ms4 & ms5 --> mdb
  ms7 --> pg
  ms1 & ms2 & ms3 & ms4 & ms5 & ms7 -. "événements" .- mq
```

| Conteneur | Image | Port interne | Publié sur l'hôte | Données |
|---|---|---|---|---|
| `mariadb` | `mariadb:10.11` | 3306 | non | volume `mariadb-data` |
| `postgres` | `postgres:17-alpine` | 5432 | non | volume `postgres-data` |
| `rabbitmq` | `rabbitmq:4.1-management-alpine` | 5672, 15672 | console **15673** | volume `rabbitmq-data` |
| `keycloak` | `quay.io/keycloak/keycloak:26.8.2` | 8080 | **8089** | volume `keycloak-data` |
| `eureka-server` | construite (`infrastructure/eureka-server`) | 8761 | **8761** | — |
| `config-server` | construite | 8888 | non | `config-repo/` monté en lecture seule |
| `gateway-service` | construite | 8090 | **8090** | — |
| `donor-service` (MS1) | construite | 8081 | non | volume `donor-data` (H2) |
| `collection-service` (MS2) | construite | 8082 | non | volume `collection-data` (H2) |
| `lab-service` (MS3) | construite | 8083 | non | volume `lab-data` (H2) |
| `stock-service` (MS4) | construite | 8084 | non | base `damlink_stock` (MariaDB) |
| `transfusion-service` (MS5) | construite | 8085 | non | base `damlink_transfusion` (MariaDB) |
| `geo-service` (MS7) | construite | 8087 | non | base `damlink_geo` (PostgreSQL) |
| `template-service` (modèle) | construite | 8099 | non | volume `template-data` ; profil Compose `template`, démarré à la demande |

Les ports publiés écoutent **seulement sur 127.0.0.1** : rien n'est exposé au réseau local. Les services métier ne sont joignables que par la Gateway, comme en natif.

## 2. Fichiers du lot D

| Fichier | Rôle |
|---|---|
| `docker-compose.yml` | la pile complète : services, réseaux, volumes, dépendances, santé |
| `<projet>/Dockerfile` (×10) | image d'un projet Maven, en deux étapes (construction puis exécution) |
| `<projet>/.dockerignore` (×10) | n'envoie que `pom.xml` et `src/` au moteur Docker |
| `config-repo/application-docker.properties` | profil Spring `docker` commun : Eureka, RabbitMQ, clés Keycloak par les noms de service |
| `config-repo/{stock,transfusion,geo}-service-docker.properties` | URL des bases dans les conteneurs |
| `.env.example` | modèle versionné des variables, **sans valeur secrète** |
| `.env` | valeurs réelles, **ignoré par git**, créé par `docker/init-env.ps1` ou `docker/init-env.sh` |
| `docker/init-env.ps1` · `docker/init-env.sh` | crée et complète `.env` (secrets aléatoires, secrets clients repris du Keycloak natif s'il existe) ; Windows · Linux |
| `docker/keycloak/damlink-realm.json` | realm `damlink` importé au premier démarrage de Keycloak (sans aucun secret) |
| `docker/keycloak/sanitize-realm.py` | outil qui a produit ce fichier depuis l'export du Keycloak natif |
| `docker/mariadb/init/01-damlink-databases.sql` | crée `damlink_stock` et `damlink_transfusion` et les droits de l'utilisateur `damlink` |
| `docker/verifier-pile.ps1` · `docker/verifier-pile.sh` | vérification automatique de la pile (conteneurs, Eureka, sécurité, RabbitMQ, persistance avec `-Persistance` · `--persistance`) |
| `docker/scenario-demo.ps1` · `docker/scenario-demo.sh` | scénario complet de `docs/DEMO-FINALE.md` joué et vérifié contre la pile (données neuves) |
| `docker/commun-docker.ps1` · `docker/commun-docker.sh` | fonctions communes de ces scripts (jetons en mémoire, appels via la Gateway, preuve sans secret) |
| `.devcontainer/devcontainer.json` | environnement GitHub Codespaces (Linux + Docker) pour exécuter la pile (§9) |

Aucun fichier Java, `pom.xml` ni `application*.properties` de service n'a été modifié : le lancement natif (IntelliJ, `java -jar`, `terminal-demo.ps1`) est inchangé.

## 3. Prérequis

1. **Docker Desktop** pour Windows (`docker version` et `docker compose version` répondent), avec **8 Go de mémoire au moins** pour la machine virtuelle de Docker (Settings → Resources).
   - **Backend utilisé sur le poste d'Amin : Docker VMM.** Le backend habituel, WSL 2, ne démarre pas sur ce PC : le service Windows `vmcompute` (Hyper-V Host Compute Service), dont WSL 2 a besoin, est absent. Docker VMM est la machine virtuelle propre à Docker Desktop (Settings → General → *Virtual Machine Options*) : elle n'utilise ni WSL ni ce service. Mémoire allouée : **10 Go**, 6 processeurs. Pour DamLink, rien ne change : mêmes images Linux, mêmes commandes, mêmes ports publiés sur `127.0.0.1`.
   - Sur un autre poste, WSL 2 convient aussi : la mémoire se règle alors dans `%USERPROFILE%\.wslconfig` (`[wsl2]` puis `memory=8GB`).
   - **Limite constatée sur le poste d'Amin** : Docker Desktop y construit les images, mais **aucun conteneur ne démarre**, même `hello-world`, malgré plusieurs redémarrages de Windows. Le service `vmcompute` et le pilote `hvsocket` de Hyper-V sont absents, alors Docker Desktop ne peut pas ouvrir son socket Hyper-V (voir §6). Les tests d'exécution de la pile se font donc dans **GitHub Codespaces** (§9). Les tests Maven restent sur le poste.
2. **Arrêter les services natifs qui utilisent les mêmes ports hôte** : Keycloak natif (8089), Eureka (8761), Gateway (8090) et les autres services DamLink lancés depuis IntelliJ ou `terminal-demo.ps1` (`Arreter-Tout`). MySQL (XAMPP), PostgreSQL et RabbitMQ natifs **peuvent rester démarrés** : leurs ports ne sont pas publiés par Docker (la console RabbitMQ Docker est sur 15673). Contrôle :
   ```powershell
   Get-NetTCPConnection -State Listen -LocalPort 8089,8761,8090,15673 -ErrorAction SilentlyContinue
   ```
   (aucune ligne attendue)
3. Accès Internet au premier `build` (images de base et dépendances Maven).

## 4. Commandes

Toutes depuis la racine du dépôt (`C:\Users\Amine\Desktop\DamLink-Platform`).

| Action | Commande |
|---|---|
| Créer `.env` (une fois) | `powershell -ExecutionPolicy Bypass -File docker\init-env.ps1` |
| Construire toutes les images | `docker compose build` |
| Construire et démarrer | `docker compose up -d --build` |
| État et santé | `docker compose ps` |
| Journaux (tous / un service) | `docker compose logs -f` / `docker compose logs -f stock-service` |
| Vérifier la pile | `powershell -ExecutionPolicy Bypass -File docker\verifier-pile.ps1` (Linux : `bash docker/verifier-pile.sh`) |
| Jouer le scénario de démo (données neuves) | `powershell -ExecutionPolicy Bypass -File docker\scenario-demo.ps1` (Linux : `bash docker/scenario-demo.sh`) |
| Arrêter (conteneurs supprimés, **données conservées**) | `docker compose down` |
| Redémarrer | `docker compose up -d` |
| Redémarrer un service | `docker compose restart lab-service` |
| Reconstruire un seul service après une modification du code | `docker compose up -d --build stock-service` |
| Démarrer aussi le modèle de service | `docker compose --profile template up -d template-service` |
| Console d'une base | `docker compose exec mariadb mariadb -u root -p` (mot de passe : `MARIADB_ROOT_PASSWORD` de `.env`) · `docker compose exec postgres psql -U postgres -d damlink_geo` |
| **Remise à zéro complète des données** (irréversible) | `docker compose down -v` |

Durées constatées : voir `docs/verification/integration/D-*.txt` (premier `build` plus long : téléchargement des images et des dépendances Maven, ensuite mises en cache).

### Points d'accès

| Quoi | URL |
|---|---|
| API (seul point d'entrée) | `http://localhost:8090/api/v1/...` |
| Jetons Keycloak | `http://localhost:8089/realms/damlink/protocol/openid-connect/token` |
| Console Keycloak | `http://localhost:8089/admin` (`admin` / `KEYCLOAK_ADMIN_PASSWORD` de `.env`) |
| Tableau Eureka | `http://localhost:8761` |
| Console RabbitMQ | `http://localhost:15673` (`RABBITMQ_USER` / `RABBITMQ_PASSWORD` de `.env`) |

Les utilisateurs de démonstration sont ceux de `keycloak/README.md` (même mot de passe de démo). Si `.env` a été créé alors que `keycloak\secrets.local.txt` existait, le secret de `damlink-postman` est **le même** qu'en natif : la collection Postman et `docs\demo\terminal-demo.ps1` (fonctions `Auth`, `Code`, `Attendre`, `Stock`, `Preparer-Demo`) fonctionnent sans changement contre la pile Docker. Seules `Files` (console RabbitMQ sur 15672 avec `guest`) et `Demarrer*`/`Arreter*` (lancement natif) ne s'appliquent pas : utiliser `docker\verifier-pile.ps1` et `docker compose`.

## 5. Choix techniques expliqués

### 5.1 Image en deux étapes (multi-stage)
L'atelier copie un `.jar` déjà construit par `mvn install` (`ADD target/....jar`). DamLink garde la même structure (`FROM`, `EXPOSE`, copie du jar, `ENTRYPOINT`) mais construit le jar **dans** Docker :
- étape 1 `maven:3.9-eclipse-temurin-17` : `mvn package` sur `pom.xml` + `src/` ;
- étape 2 `eclipse-temurin:17-jre-alpine` : seulement le JRE et `app.jar`.

Avantages : un clone propre suffit (pas de JDK ni de `target/` sur le poste), même Java 17 partout (l'incident du 21/12 venait d'IntelliJ lancé avec Java 26), image d'exécution plus petite et sans outils de compilation. Le cache BuildKit (`--mount=type=cache,target=/root/.m2`) évite de retélécharger les dépendances à chaque build. Les tests ne sont ni compilés ni lancés dans l'image (`-Dmaven.test.skip=true`) : ils le sont par `mvnw clean test`, condition de validation de chaque lot.

### 5.2 Sécurité des images
Utilisateur `damlink` sans privilèges, `.dockerignore` (ni `target/`, ni `data/`, ni fichiers `*.local.*`), `java` lancé par `exec` : il devient le processus 1 et reçoit `SIGTERM`, ce qui permet l'**arrêt propre** de Spring, indispensable pour les bases H2 (même règle qu'en natif : jamais d'arrêt brutal). `stop_grace_period: 40s` laisse le temps de cet arrêt.

### 5.3 « localhost » dans un conteneur
Règle critique de l'atelier : dans un conteneur, `localhost` désigne le conteneur lui-même. Les `application.properties` des services gardent `localhost` (lancement natif) ; le profil Spring **`docker`**, servi par le Config Server depuis `config-repo/`, remplace les adresses par les **noms de service Compose** (`eureka-server`, `rabbitmq`, `mariadb`, `postgres`, `keycloak`). Vérifié le 26/12 sur le Config Server natif : pour `stock-service` avec les profils `dev,docker`, `stock-service-docker.properties` et `application-docker.properties` passent avant les fichiers de base.

Le Config Server lui-même est joint par la variable `SPRING_CONFIG_IMPORT=optional:configserver:http://config-server:8888`. L'import `http://localhost:8888` du fichier local reste présent, échoue sans bloquer (il est `optional:`) et ne fournit rien : un seul WARN « Could not locate PropertySource » au démarrage de chaque service, attendu et sans effet sur la santé. La Gateway et le Config Server, qui ne lisent pas `config-repo`, reçoivent leurs adresses par variables d'environnement.

Chaque service s'inscrit dans Eureka sous son nom de service (`eureka.instance.hostname=${spring.application.name}`) : la Gateway et les clients Feign le joignent par le DNS de Docker, quel que soit le réseau.

### 5.4 Keycloak et les jetons
- Le realm `damlink` est **importé** au premier démarrage (`--import-realm`). Le fichier vient d'un export du Keycloak natif (mêmes 7 rôles, 3 clients, 9 utilisateurs, profil `hospitalId`, scope `damlink-claims`), **nettoyé** par `sanitize-realm.py` : clés de signature retirées (Keycloak en génère), secrets clients et mots de passe remplacés par `${DAMLINK_POSTMAN_CLIENT_SECRET}`, `${DAMLINK_GATEWAY_CLIENT_SECRET}` et `${DAMLINK_DEMO_PASSWORD}`, que Keycloak remplace à l'import par les valeurs de `.env`.
- `KC_HOSTNAME=http://localhost:8089` : le claim `iss` vaut `http://localhost:8089/realms/damlink`, **exactement comme en natif**, que le jeton soit demandé par Postman, curl ou le navigateur. Les services vérifient toujours `iss` contre cet `issuer-uri`, mais lisent les clés publiques par le réseau interne (`jwk-set-uri=http://keycloak:8080/...`) : avec les deux propriétés, Spring Boot construit le décodeur sur `jwk-set-uri` et garde la vérification de l'émetteur.
- Mode `start-dev` comme sur le poste (base interne dans le volume `keycloak-data`) : suffisant pour la démonstration ; en production, Keycloak aurait sa propre base PostgreSQL et HTTPS.

### 5.5 Bases de données
- **Une base par service** (règle 1 du guide) : MS1, MS2 et MS3 gardent H2 fichier, dans un volume par service monté sur `/app/data` (le chemin `./data/...` des `application.properties` est relatif au dossier de travail `/app`) ; MS4 et MS5 ont chacun leur base dans le conteneur `mariadb` (MariaDB, comme XAMPP) ; MS7 a `damlink_geo` dans `postgres`.
- PostgreSQL 17 officiel : `cube` et `earthdistance` font partie de l'image et sont créées par `db/geo-indexes.sql` de MS7 au démarrage, comme en natif (pas de PostGIS, code inchangé).
- Utilisateur applicatif `damlink` (MariaDB) plutôt que `root` sans mot de passe : droits limités à `damlink_stock` et `damlink_transfusion`.
- Réseau `damlink-data` **interne** : seuls MS4, MS5 et MS7 y sont branchés ; aucun port de base publié.

### 5.6 Ordre de démarrage et santé
Chaque conteneur a un `healthcheck` (actuator `/actuator/health` pour les services Spring, `/eureka/apps` pour Eureka, outils natifs pour les bases et RabbitMQ, `/health/ready` pour Keycloak). `depends_on` avec `condition: service_healthy` reproduit l'ordre de `DEMO-FINALE.md` :
bases, RabbitMQ, Keycloak et Eureka → Config Server → services métier → MS5 après MS4 ; la Gateway attend Eureka et Keycloak. `restart: on-failure:3` relance un service tombé au démarrage, sans le relancer au démarrage de Windows (pas de conflit avec les services natifs).

### 5.7 Configuration sans redondance
Les ancres YAML (`x-java-service`, `x-business-env`, `x-business-deps`, `x-logging`) décrivent une seule fois ce qui est commun (journaux limités à 3 × 10 Mo, mémoire 768 Mo par service Java, arrêt propre, variables). Les **adresses** sont dans `config-repo` (profil `docker`), les **secrets** dans `.env` : chaque information a une seule source.

## 6. Dépannage

| Symptôme | Cause probable | Remède |
|---|---|---|
| `Bind for 127.0.0.1:8089 failed: port is already allocated` | un service natif utilise le port | l'arrêter (§3), puis `docker compose up -d` |
| `variable is not set` / `... manquant, lancer docker/init-env.ps1` | `.env` absent ou incomplet | `docker\init-env.ps1` |
| un service reste `starting` puis `unhealthy` | dépendance absente ou erreur au démarrage | `docker compose logs <service>` |
| 401 avec un jeton valide | jeton demandé à un autre Keycloak (natif) ou expiré | redemander un jeton sur `localhost:8089` avec la pile Docker démarrée |
| 503 juste après le démarrage | service pas encore inscrit dans Eureka | attendre 10 à 30 s |
| mot de passe modifié dans `.env` refusé (MariaDB, PostgreSQL, RabbitMQ, Keycloak) | ces valeurs ne sont appliquées qu'à la **première** initialisation du volume | remettre l'ancienne valeur, ou recréer le volume concerné (`docker compose down`, `docker volume rm damlink_<volume>`, `up -d`) : ses données sont perdues |
| `exited (137)` dans `docker compose ps` | mémoire insuffisante (limite du conteneur ou de la machine virtuelle de Docker) | `docker stats` ; augmenter la mémoire dans Settings → Resources (Docker VMM) ou `.wslconfig` (WSL 2), 8 Go au moins |
| Les conteneurs restent en `Created`, même `docker run --rm hello-world` ne rend pas la main ; journal de Docker Desktop (`%LOCALAPPDATA%\Docker\log\host\com.docker.backend.exe.log`) : « starting grpcfuse fileserver: listening on vsock:4099 … réseau inactif » | composants Hyper-V de Windows absents (`vmcompute.exe` et le pilote `hvsocket`). La construction des images marche quand même, car BuildKit n’utilise pas ce socket | redémarrer Windows, relancer Docker Desktop, puis vérifier `docker run --rm hello-world`. Sur le poste d'Amin, le redémarrage n'a **pas** suffi : `vmcompute` et `hvsocket` restent absents. Il faut réparer Hyper-V (droits d'administrateur) ou tester dans Codespaces (§9) |
| realm modifié dans `damlink-realm.json` sans effet | l'import est ignoré si le realm existe déjà | `docker compose down`, `docker volume rm damlink_keycloak-data`, `docker compose up -d` |

## 7. Docker Hub et KillerCoda (atelier, partie II)

Les images sont nommées `${DOCKERHUB_NAMESPACE}/<service>:${DAMLINK_TAG}` (par défaut `damlink/<service>:1.0`), comme `username/repository:tag` dans l'atelier. Pour publier (sur décision d'Amin seulement, avec son compte) :
```powershell
# dans .env : DOCKERHUB_NAMESPACE=<compte Docker Hub>
docker login
docker compose build
docker compose push
```
Sur une autre machine (KillerCoda par exemple) : cloner le dépôt (il faut `config-repo/`, `docker/` et `.env`), créer `.env`, puis `docker compose pull` et `docker compose up -d --no-build`.

## 8. De l'atelier à DamLink

| Notion de l'atelier | Application dans DamLink |
|---|---|
| Dockerfile à la racine du microservice (`FROM eclipse-temurin:17`, `EXPOSE`, `ADD` du jar, `ENTRYPOINT java -jar`) | un `Dockerfile` par projet Maven, même structure, en deux étapes (§5.1), `COPY` à la place d'`ADD` |
| `mvn clean install` avant `docker build` | fait dans l'étape 1 de l'image ; `mvnw clean test` reste la vérification hors Docker |
| `docker build -t demo .` | `docker build -t damlink/stock-service:1.0 .` dans un projet, ou `docker compose build` |
| `docker run -p 8083:8080 --name ...` | `docker compose up -d` ; ports hôte seulement pour la Gateway, Eureka, Keycloak et la console RabbitMQ |
| tag `username/repository:tag`, `docker push` | `image: ${DOCKERHUB_NAMESPACE}/<service>:${DAMLINK_TAG}`, `docker compose push` (§7) |
| Compose : `services`, `build`, `image`, `ports`, `depends_on`, `environment`, `volumes` | tous utilisés ; `depends_on` avec conditions de santé, `healthcheck`, réseaux, ancres YAML en plus |
| « dans un conteneur, localhost = le conteneur » | profil `docker` dans `config-repo` (§5.3) |
| Keycloak, Eureka, Config Server, Gateway, MySQL dans Compose | idem, plus RabbitMQ, PostgreSQL et 6 services métier |
| ordre de vérification : conteneurs UP → Eureka → Gateway → Keycloak | `docker\verifier-pile.ps1` suit cet ordre |

## 9. Tester dans GitHub Codespaces

Sur le poste d'Amin, Docker construit les images mais ne peut pas démarrer de conteneur (§3). La pile s'exécute donc dans un **codespace** : une machine virtuelle Linux hébergée par GitHub, avec Docker. Elle est décrite par `.devcontainer/devcontainer.json` :
- image Ubuntu 24.04 avec Docker dans le codespace (`docker-in-docker`) ;
- machine de **4 cœurs et 16 Go** au moins (`hostRequirements`) ;
- `jq` installé, puis `.env` **neuf** créé par `docker/init-env.sh`, avec des secrets aléatoires. `.env` reste dans le codespace : il est ignoré par git et n'est jamais commité.

Les ports publiés par Compose (`127.0.0.1` dans le codespace) restent privés : seul le propriétaire du codespace peut les ouvrir dans son navigateur. Les scripts, eux, appellent `localhost` depuis le terminal du codespace.

### 9.1 Créer le codespace
Sur GitHub, dépôt `DamLink` :
1. choisir la branche `feature/docker` ;
2. **Code** → onglet **Codespaces** → **…** → **New with options** ;
3. Machine type **4-core** (16 Go), puis **Create codespace**.

Avec GitHub CLI, l'équivalent est :
```bash
gh codespace create --repo amin-zomita/DamLink --branch feature/docker --machine standardLinux32gb
```
(`gh codespace create` sans `--machine` propose la liste des machines disponibles.)

L'installation (`postCreateCommand`) prend 1 à 2 minutes. À la fin, le terminal affiche « Valeurs generees : … » : `.env` est prêt.

### 9.2 Construire, démarrer, vérifier
Dans le terminal du codespace, à la racine du dépôt, dans cet ordre :
```bash
docker version && docker compose version     # Docker répond
docker compose up -d --build                 # 1er build : 5 à 10 min (images + dépendances Maven)
docker compose ps                            # attendre que les 13 conteneurs soient "healthy"
bash docker/verifier-pile.sh                 # 1. conteneurs, 2. Eureka, 3. sécurité, 4. RabbitMQ
bash docker/scenario-demo.sh                 # scénario DEMO-FINALE complet (données neuves : le lancer avant toute autre écriture)
bash docker/verifier-pile.sh --persistance --rapport docs/verification/integration/D-persistance.txt
```
- Chaque script affiche une ligne `OK` ou `KO` par contrôle et termine par `== Resultat : n/n controles OK`. Le code de sortie est le nombre d'échecs.
- Les preuves s'écrivent dans `docs/verification/integration/` : `D-verification.txt`, `D-scenario.txt` et `D-persistance.txt`. Elles ne contiennent ni jeton ni secret.
- `scenario-demo.sh` attend un stock O_NEG initial de 11 unités. Pour le rejouer, il faut repartir de données neuves avec `docker compose down -v`, ce qui **efface les volumes du codespace** (pas ceux du poste).
- En cas de `KO` : `docker compose logs <service>`, puis le tableau du §6.

### 9.3 Récupérer les preuves
Deux possibilités, au choix d'Amin :
- les commiter depuis le codespace sur `feature/docker` :
  ```bash
  git add docs/verification/integration/D-verification.txt docs/verification/integration/D-scenario.txt docs/verification/integration/D-persistance.txt
  git commit -m "test(docker): preuves d'exécution de la pile dans GitHub Codespaces (lot D)"
  git push
  ```
- ou les télécharger : clic droit sur chaque fichier dans l'explorateur du codespace, puis **Download**.

Ne jamais commiter `.env`. `git status` ne doit pas le lister, puisqu'il est ignoré.

### 9.4 Arrêter le codespace après usage
Un codespace allumé consomme le quota d'heures gratuites, que les 4 cœurs épuisent deux fois plus vite.
```bash
docker compose down                       # arrêt propre des conteneurs (H2 compris), volumes conservés
```
Ensuite :
- **Arrêter** le codespace : sur github.com/codespaces, **…** → **Stop codespace**, ou `gh codespace stop` depuis le poste. Le stockage reste facturé tant qu'il existe.
- **Supprimer** le codespace une fois les preuves récupérées : **…** → **Delete**, ou `gh codespace delete`. Le `.env` et les volumes du codespace disparaissent avec lui.
- Par défaut, GitHub arrête un codespace inactif après 30 minutes. Ce n'est qu'un filet de sécurité : l'arrêter soi-même.
