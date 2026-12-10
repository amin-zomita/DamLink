# Modèle de microservice — template-service

Responsable : coordinateur infrastructure (Amin) · Port : 8099 · Base : H2 fichier (`./data/template-service`) · Nom Eureka : TEMPLATE-SERVICE

## Rôle
Point de départ de chaque microservice DamLink : il regroupe les annexes A1 à A8 du [guide](../../GUIDE-DEVELOPPEMENT.md) dans un projet qui compile, démarre et passe ses tests. Il contient un domaine d'exemple (`Sample`), un événement produit (`template.sample.created`), un événement consommé (`template.pinged`) et un endpoint de vérification (`/ping`).
Il ne porte **aucune règle métier DamLink** et n'est lancé que pour vérifier l'infrastructure (route Gateway `/api/v1/template/**` déjà déclarée).

## Lancer
Prérequis : RabbitMQ, Keycloak (realm `damlink`), Eureka, Config Server. Sans Config Server, le service démarre quand même (import `optional:`) et `/ping` renvoie « Config Server non joint ».
`mvnw spring-boot:run` (depuis ce dossier, profil `dev` par défaut) ou configuration IntelliJ « template-service :8099 ».
Console H2 (profil `dev` seulement) : http://localhost:8099/h2-console, URL JDBC `jdbc:h2:file:./data/template-service;MODE=MySQL;DB_CLOSE_ON_EXIT=TRUE`, utilisateur `sa`, mot de passe vide.

> **Arrêter un service H2 proprement** (bouton Stop d'IntelliJ ou Ctrl+C), jamais par kill du processus : H2 peut perdre les dernières écritures. Lancer le service depuis son propre dossier (*Working directory* du module, `$MODULE_WORKING_DIR$`) pour que `./data` soit toujours le même. Vérifié en I-5 : `docs/verification/infrastructure/I-5-h2-persistance.txt`.
Swagger UI : http://localhost:8099/swagger-ui.html (bouton **Authorize** : coller un jeton obtenu avec `damlink-postman`, voir [keycloak/README.md](../../keycloak/README.md)).

## API (via la Gateway : http://localhost:8090/api/v1)
| Méthode | URI | Rôles | Codes |
|---|---|---|---|
| GET | `/template/ping` | tout utilisateur authentifié | 200, 401 |
| GET | `/template/samples` | `ADMIN` | 200, 401, 403 |
| GET | `/template/samples/{id}` | `ADMIN` | 200, 401, 403, 404 `NOT_FOUND` |
| POST | `/template/samples` | `ADMIN` | 201 + `Location`, 400 `VALIDATION_ERROR` / `MALFORMED_JSON`, 401, 403 |

`/ping` renvoie `{sub, username, roles, hospitalId, message}` : ce que le service lit du jeton (`sub`, `preferred_username`, `realm_access.roles`, `hospital_id`) et le paramètre `damlink.template.ping-message` du Config Server.

## Événements
| Produit / consommé | Événement | File | Effet |
|---|---|---|---|
| produit | `template.sample.created` (`{id, name}`) | — (aucun consommateur) | publié après le commit de `POST /samples` |
| consommé | `template.pinged` (`{message}`) | `template-service.template.pinged` (+ `.dlq`) | crée un Sample « ping: <message> » ; message vide → `INVALID_PING`, 3 tentatives puis DLQ |

Ces deux événements n'existent que dans le modèle : ils ne figurent pas au catalogue `docs/contracts/events.md`.

## Appels synchrones et repli
Aucun. Exemple commenté dans `client/ExampleRemoteClient.java` (client Feign + `FallbackFactory`, mode d'emploi en tête du fichier).

## Paramètres (Config Server)
`config-repo/template-service.properties` : `damlink.template.ping-message`, lu par `config/TemplateProperties` (`@ConfigurationProperties`, valeur par défaut « Config Server non joint »).

## Règles et tests associés
`.\mvnw.cmd test` : 14 tests, sans aucun autre composant démarré.

| Test | Prouve |
|---|---|
| `TemplateServiceApplicationTests` | contexte ; la configuration de `src/main` est bien chargée en test |
| `SampleControllerTest` | 401 sans jeton ; `/ping` lit les claims ; 403 `DONOR` ; 201 + `Location` `ADMIN` ; 400 `VALIDATION_ERROR` (`errors[0].field`) ; 400 `MALFORMED_JSON` ; 404 `NOT_FOUND` |
| `TemplatePingedConsumerTest` | idempotence (même `eventId` deux fois → un seul Sample) ; message vide → `BusinessRuleException`, événement non enregistré ; désérialisation de `EventEnvelope<PingPayload>` sans en-tête de type |
| `RabbitEventRelayTest` | `template.sample.created` envoyé une fois après commit, jamais si la transaction est annulée |

### Profil de test (à garder tel quel dans chaque service)
- **Pas de `src/test/resources/application.properties`** : il masquerait celui de `src/main`.
- `src/test/resources/application-test.properties` surcharge seulement ce qui doit l'être (Eureka, Config Server, RabbitMQ, H2 en mémoire).
- Chaque classe de test qui démarre Spring porte **`@ServiceIntegrationTest`** (`support/`) : `@SpringBootTest` + `@AutoConfigureMockMvc` + `@ActiveProfiles("test")` + `@MockitoBean(types = {JwtDecoder.class, RabbitTemplate.class})`. Un seul contexte est partagé par toutes les classes ; pour vérifier une publication, injecter `RabbitTemplate` (c'est le mock).
- Les propriétés `spring.cloud.config.enabled=false` et `eureka.client.enabled=false` sont **aussi** dans l'annotation : `spring.config.import` est résolu avant les fichiers de profil, et seul ce niveau empêche une tentative de connexion au port 8888 (vérifié en I-4).
- Après le passage d'un ancien `application.properties` de test à `application-test.properties`, lancer **une fois** `.\mvnw.cmd clean test` : sinon la copie périmée dans `target/test-classes` continue de masquer `src/main`.

## Copier ce modèle
Exemple pour MS4 : `stock-service`, module `stock`, port 8084. Renommer **tout** ce qui suit :

1. Dossier : copier `services/_template-service` vers `services/<service>` (sans `target/` ni `data/`).
2. `pom.xml` : `<artifactId>` et `<name>` = `<service>` ; `<description>`.
3. Base (guide §8) : H2 fichier, ou dépendances MySQL / MongoDB / PostGIS selon les commentaires du `pom.xml`.
4. Package `com.damlink.template` → `com.damlink.<module>` dans `src/main/java` **et** `src/test/java` (répertoires et déclarations `package`/`import`), y compris `support/ServiceIntegrationTest`.
5. Classe `TemplateServiceApplication` → `<Module>ServiceApplication` (garder `@EnableFeignClients` et `@ConfigurationPropertiesScan`).
6. `application.properties` : `spring.application.name=<service>` ; `server.port` (8081–8087, guide §2.1) ; `info.app.name`, `info.app.description`, `info.app.owner` (accents en `\u00e9`) ; datasource : `jdbc:h2:file:./data/<service>;MODE=MySQL;DB_CLOSE_ON_EXIT=TRUE`, ou MySQL (`jdbc:mysql://localhost:3306/damlink_<module>?createDatabaseIfNotExist=true`, `root`, mot de passe vide), ou `spring.data.mongodb.*`, ou PostgreSQL/PostGIS. Pour MySQL/PostGIS, retirer `application-dev.properties` (console H2) et la chaîne `h2ConsoleFilterChain` de `SecurityConfig`.
7. Config Server : `config-repo/<service>.properties` existe déjà ; `TemplateProperties` → `<Module>Properties`, préfixe `damlink.<module>` (paramètres du guide §7.2).
8. Supprimer l'exemple : la file `template-service.template.pinged` et ses beans dans `RabbitMQConfig` (garder l'exchange, la DLX et le convertisseur), `PingPayload`, `SampleCreatedPayload`, `TemplatePingedConsumer`, `Sample*` (entité, repository, DTO, mapper, service, contrôleur), `PingResponse`, `PingController`, le contenu du `DataInitializer` d'exemple et les tests correspondants. Garder `EventEnvelope`, `EventPublisher`, `RabbitEventRelay`, `ProcessedEvent`, les exceptions, la sécurité et `OpenApiConfig` (titre à adapter).
9. Contrôleurs : préfixes de son contrat (`/api/v1/units`, ...) ; la route Gateway est **déjà présente** dans `infrastructure/gateway-service` : ne pas la modifier.
10. IntelliJ : ouvrir `services/<service>` dans sa propre fenêtre ; configuration Run « `<service> :<port>` » avec *Working directory* = `$MODULE_WORKING_DIR$` (indispensable pour H2 : `./data`).
11. README : remplacer celui-ci par le modèle A9 du guide.

## Checklist phase 1
- [ ] Le service démarre seul (sans Eureka ni Config Server, avec des valeurs par défaut).
- [ ] UP dans Eureka : http://localhost:8761/eureka/apps.
- [ ] `/actuator/health` détaillé UP (`db`, `rabbit`, `clientConfigServer`).
- [ ] Un paramètre `damlink.<module>.*` est lu depuis le Config Server.
- [ ] Route Gateway : `http://localhost:8090/api/v1/<préfixe>` sans jeton → 401.
- [ ] `.\mvnw.cmd test` vert sans aucun autre service démarré.

## Choix techniques et limites
- `GlobalExceptionHandler` **étend `ResponseEntityExceptionHandler`** : avec `spring.mvc.problemdetails.enabled=true`, Spring Boot enregistre sinon son propre gestionnaire, qui passe avant le nôtre pour les exceptions MVC (validation, JSON illisible, 405, 415) et ignorerait nos codes.
- Console H2 : chaîne de sécurité dédiée `/h2-console/**`, sans jeton, `frameOptions sameOrigin`, **profil `dev` uniquement** (`@Profile("dev")`). Hors `dev`, la console est désactivée et l'URL exige un jeton.
- Désérialisation : `EventEnvelope<PingPayload>` est reconstruit par `Jackson2JsonMessageConverter` à partir du type générique du paramètre du listener, même sans en-tête `__TypeId__` (message publié depuis la console RabbitMQ) : vérifié par test et en I-4.
- springdoc-openapi 2.8.13 (lignée 2.8.x pour Boot 3.5 ; la 3.x vise Boot 4).
- Messages de log sans accents (console Windows).

## Vérifications (docs/verification/infrastructure/)
`I-4-tests.txt`, `I-4-verifications.txt`, `I-4-health.json`, `I-4-ping-admin1.json`, `I-4-sample.json` ; `I-5-h2-persistance.txt`, `I-5-decouverte.txt`.
