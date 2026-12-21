# config-server — paramètres centralisés

Responsable : Amin (coordinateur infra) · Port : **8888** · Nom Eureka : CONFIG-SERVER · Package : `com.damlink.config`

## Rôle
Spring Cloud Config Server en profil **native** : il sert les fichiers du dossier `config-repo/` du dépôt.
- `config-repo/application.properties` : valeurs communes à tous les services (Eureka, Actuator, issuer Keycloak, RabbitMQ, OpenFeign, Resilience4j — guide annexe A2).
- `config-repo/<service>.properties` : paramètres métier `damlink.<module>.*` du service.

Les services l'importent avec `spring.config.import=optional:configserver:http://localhost:8888` (guide §7.2).

## Lancer
Après `eureka-server` :

```bash
cd infrastructure/config-server
./mvnw spring-boot:run        # PowerShell : .\mvnw.cmd spring-boot:run
```

Contrôle : `curl.exe -s http://localhost:8888/stock-service/default` → deux `propertySources` (`stock-service.properties` puis `application.properties`).

### Chemin de `config-repo/` (important)
`spring.cloud.config.server.native.search-locations=${DAMLINK_CONFIG_REPO:file:../../config-repo/}`

Le chemin relatif `../../config-repo/` est résolu **depuis le répertoire de travail** du processus :
- il est correct avec `mvnw` lancé depuis `infrastructure/config-server` ;
- dans IntelliJ, régler la configuration Run « config-server :8888 » sur **Working directory = `$MODULE_WORKING_DIR$`** (ou le dossier `infrastructure/config-server`) ;
- ou définir la variable d'environnement `DAMLINK_CONFIG_REPO=file:///C:/Users/<toi>/Desktop/DamLink-Platform/config-repo/` — **le slash final est obligatoire**, sinon les fichiers ne sont pas trouvés.

Symptôme d'un mauvais chemin : `/stock-service/default` répond, mais avec `"propertySources":[]`.

## Choix
- Profil native (pas de dépôt Git distant) : la configuration est versionnée avec le code, dans le même dépôt.
- Client Eureka avec `healthcheck.enabled=true` ; Actuator `health,info`.
- Aucun secret dans `config-repo/` : les valeurs locales sensibles vont dans des fichiers `*.local.*` ignorés par Git.
- Tests (`./mvnw test`) : contexte + lecture d'un dépôt de test du classpath (`src/test/resources/config-repo-test/`), indépendant de `config-repo/`.
- Wrapper Maven 3.9.16.
