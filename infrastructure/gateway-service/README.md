# gateway-service — point d'entrée unique

Responsable : Amin (coordinateur infra) · Port : **8090** · Nom Eureka : GATEWAY-SERVICE · Package : `com.damlink.gateway`

## Rôle
Spring Cloud Gateway (réactif, WebFlux/Netty). Le front et Postman n'appellent que `http://localhost:8090/api/v1/...`. La Gateway :
1. valide le jeton Keycloak (première barrière, guide §10.3) ;
2. route vers le service par son nom Eureka (`lb://`), sans réécrire le chemin ;
3. répond au préflight CORS du front Angular (`http://localhost:4200`).

Elle n'applique **aucune règle de rôle** : chaque service revalide le jeton et applique ses `@PreAuthorize` (défense en profondeur).

## Lancer
Après `eureka-server` (et de préférence après les services) :

```bash
cd infrastructure/gateway-service
./mvnw spring-boot:run        # PowerShell : .\mvnw.cmd spring-boot:run
```

Contrôles : `/actuator/health`, `/actuator/gateway/routes` (8 routes). IntelliJ : configuration Run « gateway-service :8090 ».

## Routes
| Route | URI | Prédicat `Path` |
|---|---|---|
| donor-service | `lb://donor-service` | `/api/v1/donors/**` |
| collection-service | `lb://collection-service` | `/api/v1/campaigns/**`, `/api/v1/sites/**`, `/api/v1/appointments/**`, `/api/v1/donations/**` |
| lab-service | `lb://lab-service` | `/api/v1/analyses/**` |
| stock-service | `lb://stock-service` | `/api/v1/units/**`, `/api/v1/orders/**`, `/api/v1/centers/**` |
| transfusion-service | `lb://transfusion-service` | `/api/v1/hospitals/**`, `/api/v1/patients/**`, `/api/v1/transfusions/**` |
| quality-service | `lb://quality-service` | `/api/v1/complaints/**`, `/api/v1/feedbacks/**` |
| geo-service | `lb://geo-service` | `/api/v1/geo/**` |
| template-service | `lb://template-service` | `/api/v1/template/**` (route de vérification du modèle) |

Aucun `StripPrefix` : les services exposent eux-mêmes `/api/v1/...`. Tant qu'un service n'est pas inscrit dans Eureka, sa route répond 401 sans jeton et 503 avec un jeton valide.

## Choix techniques
- **Starter** : `spring-cloud-starter-gateway-server-webflux` (nom en Spring Cloud 2025.0.0, identique à la Gateway de l'atelier ; confirmé par la compilation et le démarrage). Pas de `spring-boot-starter-web`.
- **Préfixe des propriétés** : `spring.cloud.gateway.server.webflux.*` (routes et `globalcors`). L'ancien préfixe `spring.cloud.gateway.*` serait ignoré en silence ; le chargement des 8 routes a été vérifié par `/actuator/gateway/routes`.
- **Pas de Config Server** : la Gateway est un point d'entrée autonome. Sa configuration (routes, CORS, sécurité) est dans son propre `application.properties`, pour qu'elle démarre et route même si le Config Server est arrêté.
- **Sécurité** (`config/SecurityConfig`, `@EnableWebFluxSecurity`) : CSRF désactivé ; `OPTIONS /**` et `/actuator/**` permis ; tout le reste authentifié ; `oauth2ResourceServer().jwt()`.
- **issuer-uri seul, sans jwk-set-uri** : avec `spring.security.oauth2.resourceserver.jwt.issuer-uri=http://localhost:8089/realms/damlink`, Spring Boot crée un décodeur **paresseux** qui ne contacte Keycloak qu'à la première requête portant un jeton. Vérifié : la Gateway démarre Keycloak arrêté, et une requête sans jeton reçoit 401. `jwk-set-uri` n'a donc pas été ajouté.
- **Relais du jeton** : l'en-tête `Authorization` est transmis **tel quel** aux services (comportement par défaut de la Gateway). Aucun filtre ne le retire, et on n'utilise pas `TokenRelay`, qui suppose un client OAuth2 côté Gateway.
- **CORS** : `globalcors` pour `[/**]` (origine `http://localhost:4200`, méthodes GET/POST/PUT/PATCH/DELETE/OPTIONS, en-têtes `*`, credentials, max-age 3600). Le préflight est traité par la Gateway parce que `OPTIONS /**` est permis dans la chaîne de sécurité ; `.cors()` côté Spring Security n'a pas été nécessaire (préflight vérifié : 200 + `Access-Control-Allow-Origin`). Les services n'ont pas à configurer CORS ; s'ils le faisaient, les en-têtes seraient en double.
- **Actuator** : `health,info,gateway` exposés, `show-details=always`. `management.endpoint.gateway.access=read-only` (et non `unrestricted`) : `/actuator/**` étant public, on autorise la consultation des routes mais pas leur modification à chaud.
- **Tests** (`./mvnw test`, sans Keycloak ni Eureka) : `ReactiveJwtDecoder` remplacé par un `@MockitoBean` ; `GET /api/v1/units` sans jeton → 401, `GET /actuator/health` → 200. Remarque : le `application.properties` de test remplace celui de `src/main` dans le classpath de test (les routes n'y sont donc pas chargées).
- Wrapper Maven 3.9.16.
