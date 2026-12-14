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
| collection-service | `lb://collection-service` | `/api/v1/campaigns/**`, `/api/v1/sites/**`, `/api/v1/slots/**`, `/api/v1/appointments/**`, `/api/v1/donations/**` |
| lab-service | `lb://lab-service` | `/api/v1/analyses/**` |
| stock-service | `lb://stock-service` | `/api/v1/units/**`, `/api/v1/orders/**`, `/api/v1/centers/**` |
| transfusion-service | `lb://transfusion-service` | `/api/v1/hospitals/**`, `/api/v1/patients/**`, `/api/v1/transfusions/**` |
| quality-service | `lb://quality-service` | `/api/v1/complaints/**`, `/api/v1/feedbacks/**` |
| geo-service | `lb://geo-service` | `/api/v1/geo/**` |
| template-service | `lb://template-service` | `/api/v1/template/**` (route de vérification du modèle) |

Aucun `StripPrefix` : les services exposent eux-mêmes `/api/v1/...`. Tant qu'un service n'est pas inscrit dans Eureka, sa route répond 401 sans jeton et 503 avec un jeton valide.

## Délai de découverte (valeurs de développement)
Avec les valeurs par défaut, un service qui vient de démarrer reste en 503 derrière la Gateway pendant environ 30 s (constaté en I-4) : le serveur Eureka rafraîchit son cache de réponses toutes les 30 s, la Gateway relit le registre toutes les 30 s et le cache du LoadBalancer garde la liste des instances 35 s. Réglages de développement :

| Où | Propriété | Valeur | Défaut |
|---|---|---|---|
| Gateway (`application.properties`) | `eureka.client.registry-fetch-interval-seconds` | 5 | 30 |
| Gateway (`application.properties`) | `spring.cloud.loadbalancer.cache.ttl` | `5s` | `35s` |
| Services (`config-repo/application.properties`) | `eureka.instance.lease-renewal-interval-in-seconds` | 5 | 30 |
| Services (`config-repo/application.properties`) | `eureka.client.registry-fetch-interval-seconds` | 5 | 30 (clients Feign) |
| Eureka (`eureka-server/application.properties`) | `eureka.server.use-read-only-response-cache` | `false` | `true` (cache rafraîchi toutes les 30 s) |

Mesure I-5 (Gateway démarrée d'abord, puis template-service, requête avec jeton) : avec les seuls réglages client, **19,8 s** entre « Started TemplateServiceApplication » et le premier 200 ; avec en plus le réglage du serveur Eureka, **1,5 s**. Sans jeton, la Gateway répond 401 avant tout routage : le délai ne se voit qu'avec un jeton valide (503 → 200).

Le nom `spring.cloud.loadbalancer.cache.ttl` a été vérifié dans les métadonnées de `spring-cloud-loadbalancer` 4.3.0 (Spring Cloud 2025.0.0). Mesure : `docs/verification/infrastructure/I-5-decouverte.txt`. Ces valeurs multiplient le trafic vers Eureka : à remettre aux valeurs par défaut hors développement (guide §7.3).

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
