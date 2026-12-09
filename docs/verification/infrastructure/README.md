# Preuves de l'infrastructure — récapitulatif I-0 à I-5

Toutes les preuves sont dans ce dossier. Jetons et secrets y sont toujours remplacés par `***`.

| Phase | Vérification | Résultat attendu | Résultat obtenu | Preuve |
|---|---|---|---|---|
| I-0 | Arborescence initiale du dépôt | dossiers du guide §4 | conforme | `I-0-arborescence.txt` |
| I-1+I-2 | Tests Maven sans aucun service | vert | eureka 1/1, config 2/2, gateway 3/3 | `I-1-2-verifications.txt` (en-tête) |
| I-1+I-2 | Eureka : tableau de bord et registre | 200, CONFIG-SERVER et GATEWAY-SERVICE UP | 200, les deux UP | `I-1-2-verifications.txt` §1 |
| I-1+I-2 | Config Server : `stock-service/default` | 2 `propertySources`, seuils de stock | 2 sources (10 + 23 clés), 8 seuils | `I-1-2-verifications.txt` §2, `I-1-2-config-stock-service.json` |
| I-1+I-2 | Config Server : `template-service/default` | `damlink.template.ping-message` servi | servi | `I-1-2-verifications.txt` §3 |
| I-1+I-2 | Gateway : `/api/v1/units` sans jeton | 401 | 401 (Keycloak arrêté) | `I-1-2-verifications.txt` §4 |
| I-1+I-2 | Gateway : `/actuator/health` | UP | UP | `I-1-2-verifications.txt` §5 |
| I-1+I-2 | Gateway : routes chargées | 8 routes `lb://` | 8 | `I-1-2-verifications.txt` §6 |
| I-1+I-2 | Préflight CORS depuis 4200 | 200 + `Access-Control-Allow-Origin` | 200 + en-têtes | `I-1-2-verifications.txt` §7 |
| I-1+I-2 | Gateway démarrée Keycloak arrêté | démarre (décodeur paresseux) | démarre en 5,3 s | `I-1-2-verifications.txt` §8 |
| I-3 | `setup-realm.cmd` rejoué deux fois | code 0, aucun doublon | code 0, 1 scope, 1 mapper, 3 clients, 9 utilisateurs | `I-3-verifications.txt` §1, `I-3-setup-realm-2e-execution.txt` |
| I-3 | Jeton `hospital1` | 200, rôle HOSPITAL, `hospital_id=1` (nombre), durée 900 s | conforme | `I-3-verifications.txt` §2, `I-3-claims.json` |
| I-3 | Jeton `donor1` | 200, rôle DONOR, pas de `hospital_id` | conforme | `I-3-verifications.txt` §3, `I-3-claims.json` |
| I-3 | Client credentials `damlink-gateway` | 200, aucun rôle métier | conforme | `I-3-verifications.txt` §4, `I-3-claims.json` |
| I-3 | Mauvais mot de passe | **400 `invalid_grant`** (norme OAuth2, RFC 6749 §5.2) | 400 `invalid_grant` | `I-3-verifications.txt` §5 |
| I-3 | Gateway : jeton valide / absent / altéré sur `/units` | 503 / 401 / 401 | 503 / 401 / 401 | `I-3-verifications.txt` §6 |
| I-3 | Secrets non suivis par git | `secrets.local.txt` et `target/` ignorés | ignorés | `I-3-verifications.txt` §9 |
| I-4 | Tests Maven sans aucun service | vert, aucune connexion | template 14/14, gateway 4/4, eureka 1/1, config 2/2 | `I-4-tests.txt` |
| I-4 | template-service : démarrage, Eureka, santé | UP, `db`, `rabbit`, `clientConfigServer` UP | conforme | `I-4-verifications.txt` §2–3, `I-4-health.json` |
| I-4 | Ping via la Gateway | 401 sans jeton, 200 avec admin1 | 401 / 200 | `I-4-verifications.txt` §4, `I-4-ping-admin1.json` |
| I-4 | Samples via la Gateway | 403 donor1, 201 admin1, 400 `VALIDATION_ERROR` | 403 / 201 / 400 | `I-4-verifications.txt` §5, `I-4-sample.json` |
| I-4 | RabbitMQ : exchange, DLX, file, DLQ | présents, 1 consommateur | conforme | `I-4-verifications.txt` §6 |
| I-4 | Consommateur idempotent | même `eventId` → un seul effet | un seul Sample, même après redémarrage | `I-4-verifications.txt` §7 |
| I-4 | Message invalide | 3 tentatives puis DLQ | 3 tentatives (+1 s, +2 s), DLQ = 1 | `I-4-verifications.txt` §8 |
| I-4 | Swagger | UI 200, schéma bearer-jwt | conforme | `I-4-verifications.txt` §9 |
| I-5 | Tests Maven après les réglages (dépôt de travail) | vert | gateway vert, template 14/14 | `I-5-clone-neuf.txt` (même code, rejoué dans le clone) |
| I-5 | Délai de découverte (Started → premier 200 avec jeton) | ≤ 15 s | **1,5 s** (19,8 s sans le réglage du serveur Eureka) | `I-5-decouverte.txt` |
| I-5 | Persistance H2 après arrêt propre (Ctrl+C) | sample toujours présent | présent (id 33) | `I-5-h2-persistance.txt` |
| I-5 | JSON Postman valides | `ConvertFrom-Json` sans erreur | OK (2 fichiers) | `I-5-clone-neuf.txt` (contrôles) |
| I-5 | Fuites (`git grep` secrets et JWT) | aucun résultat | aucun résultat | `I-5-clone-neuf.txt` |
| I-5 | Collection Postman (Postman CLI) | 17 assertions vertes | 17/17 | `I-5-postman.txt` |
| I-5 | Clone neuf : `mvnw test` dans les 4 projets | vert, sans aucun service | eureka 1, config 2, gateway 4, template 14 : 21/21, aucune connexion | `I-5-clone-neuf.txt` |

## Preuves manquantes ou partielles

- **I-0** : seule l'arborescence est consignée (pas de vérification exécutable à cette phase).
- **I-1+I-2** : pas de fichier dédié aux tests Maven ; le résultat (1/1, 2/2, 3/3) est seulement dans l'en-tête de `I-1-2-verifications.txt`. La Gateway est passée à 4 tests en I-4.
- **I-3** : le password grant n'était prouvé que pour `hospital1` et `donor1` ; les 7 autres utilisateurs le sont désormais par la collection Postman (`I-5-postman.txt`).
- **I-4** : l'anomalie de perte de lignes après la mise en veille n'a pas été reproduite ; elle est traitée par la règle d'arrêt propre (guide §8) et vérifiée en `I-5-h2-persistance.txt`.
