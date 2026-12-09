# MS3 · Laboratoire — lab-service

Port : 8083 · Base : H2 (fichier `./data/lab-service`) · Nom Eureka : `LAB-SERVICE`

## Rôle
Enregistre les résultats des tests de chaque poche (VIH, VHB, VHC, syphilis, hémoglobine, groupe confirmé) et la décision du laboratoire : poche qualifiée ou rejetée avec un motif. Il ne stocke pas les poches, seulement leur code.

## Lancer
Prérequis : Java 17 ou plus. Eureka (8761), Config Server (8888) et Keycloak (8089) sont optionnels pour démarrer, mais nécessaires pour s'enregistrer et valider de vrais jetons.

```powershell
.\mvnw spring-boot:run
```

ou une configuration IntelliJ « lab-service :8083 ». Le profil `dev` (défaut) insère 4 analyses de démonstration si la base est vide.
Swagger UI : http://localhost:8083/swagger-ui.html (bouton **Authorize** : coller le jeton JWT).

## Base de données et console H2
Fichier : `services/lab-service/data/lab-service.mv.db` (créé au premier lancement, ignoré par Git).
Console (profil `dev` seulement) : http://localhost:8083/h2-console
- JDBC URL : `jdbc:h2:file:./data/lab-service` (si le chemin relatif échoue, mettre le chemin absolu du fichier sans `.mv.db`)
- User : `sa`, mot de passe : vide
- Tables : `analysis`, `test_result`, `processed_events`

## API
Voir `docs/contracts/lab-service.md` à la racine du dépôt. Route Gateway : `docs/gateway/lab-service-route.md`.

| Méthode | URI | Rôles | Codes |
|---|---|---|---|
| GET | `/api/v1/analyses?status=` | LAB_TECHNICIAN | 200 |
| GET | `/api/v1/analyses/{id}` | LAB_TECHNICIAN | 200, 404 |
| PUT | `/api/v1/analyses/{id}/results` | LAB_TECHNICIAN | 200, 400, 409 |
| PATCH | `/api/v1/analyses/{id}/decision` | LAB_TECHNICIAN | 200, 400, 409 |
| POST | `/api/v1/analyses` | LAB_TECHNICIAN, ADMIN | 201, 400, 409 |

## Règles métier et tests associés
| Règle | Code 409 | Test |
|---|---|---|
| Décision sans résultats | `RESULTS_MISSING` | `AnalysisServiceTest`, `AnalysisControllerTest` |
| Analyse décidée non modifiable | `ANALYSIS_ALREADY_DECIDED` | idem |
| Test positif : pas de qualification | `POSITIVE_RESULT` | `AnalysisServiceTest` |
| Une analyse par poche | `BAG_ALREADY_ANALYSED` | idem |

## Événements
| Produit / consommé | Événement | File | Effet |
|---|---|---|---|
| Consommé | `donation.collected` | `lab-service.donation.collected` | Crée l'analyse `PENDING` |
| Consommé | `transfusion.reaction.reported` | `lab-service.transfusion.reaction.reported` | Analyse marquée à réexaminer |
| Produit | `bag.qualified` | — | Décision `QUALIFIED` (→ MS4) |
| Produit | `bag.rejected` | — | Décision `REJECTED` (→ MS1) |

Publication après commit, 3 tentatives puis DLQ, consommateurs idempotents (`processed_events`). Payloads : `docs/contracts/events.md`. Test manuel avec la console RabbitMQ : `docs/verification/lab-service/phase-5-rabbitmq-manuel.md`.

## Tests
`.\mvnw test` : 46 tests, sans autre service démarré (JwtDecoder et RabbitTemplate simulés, H2 en mémoire).

## Choix techniques et limites
- Rôles Keycloak lus dans `realm_access.roles` (`KeycloakRealmRoleConverter`), `@PreAuthorize` sur chaque endpoint.
- Erreurs en Problem Details avec un `code` stable.
- Verrou optimiste (`@Version`) sur `Analysis`.
- Pas d'Outbox : si RabbitMQ est arrêté au moment de la décision, l'événement `bag.*` est journalisé en erreur et perdu (limite assumée du guide).
- **Postman** : `docs/postman/lab-service.postman_collection.json` (24 requêtes avec assertions, via la Gateway) et l'environnement `docs/postman/damlink-local.postman_environment.json`. Importer les deux, renseigner `client_secret`, `lab_password` et `donor_password` (valeurs dans `keycloak/README.md`, jamais dans Git), puis lancer la collection dans l'ordre (Collection Runner).
- **Vérifié en conditions réelles** (Eureka, Config Server, Gateway, Keycloak, RabbitMQ locaux) : voir `docs/verification/lab-service/rapport-verification.md` et les scripts `test-phase5-complet.ps1` et `test-gateway.ps1`.
- **Console H2** : `PathRequest.toH2Console()` dans `H2ConsoleSecurityConfig` (un `securityMatcher` par chemin ne reconnaît pas ce servlet).
