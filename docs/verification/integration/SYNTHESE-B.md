# Synthèse de la phase B : suivi des problèmes de l'audit

> 18/12/2026, complété le 19/12/2026, lot B7b. Source : [AUDIT-PHASE-A.md](../audit/AUDIT-PHASE-A.md) (13/12/2026), 30 problèmes : 5 bloquants, 9 majeurs, 12 mineurs, 4 cosmétiques.
> Statuts : **corrigé** (preuve citée) ou **accepté** (avec justification). Commit « B7b » : celui qui contient ce fichier (`git log -- docs/verification/integration/SYNTHESE-B.md`).

| Gravité | Total | Corrigés | Acceptés |
|---|---:|---:|---:|
| Bloquant | 5 | 5 | 0 |
| Majeur | 9 | 9 | 0 |
| Mineur | 12 | 11 | 1 (m5) |
| Cosmétique | 4 | 2 | 2 (c3, c4) |
| **Total** | **30** | **27** | **3** |

## Bloquants

| ID | Problème | Lot | Commit | Preuve | Statut |
|---|---|---|---|---|---|
| B1 | MS2 : `donorId` calculé par un hash du `sub` | B1 | `ad0e63f` | [B1-identite-donneur.txt](B1-identite-donneur.txt) | corrigé |
| B2 | MS1 : données de démo rattachées par username, code par `sub` | B1 | `ad0e63f` | [B1-identite-donneur.txt](B1-identite-donneur.txt) | corrigé |
| B3 | MS2 lit un champ `serviceAvailable` que MS1 n'envoie pas | B1 | `ad0e63f` | [B1-identite-donneur.txt](B1-identite-donneur.txt) | corrigé |
| B4 | MS5 → MS4 : jeton non relayé, 401 transformé en 503 | B2 | `e5c4180` | [B2-transfusion-stock.txt](B2-transfusion-stock.txt), [B2-logs.txt](B2-logs.txt) | corrigé |
| B5 | MS5 : champs du DTO de l'unité différents de ceux de MS4 | B2 | `e5c4180` | [B2-transfusion-stock.txt](B2-transfusion-stock.txt) | corrigé |

## Majeurs

| ID | Problème | Lot | Commit | Preuve | Statut |
|---|---|---|---|---|---|
| M1 | MS1 : aucun producteur ni consommateur RabbitMQ | B4 | `f2027e7` | [B4-evenements-donneur.txt](B4-evenements-donneur.txt), [B4-logs.txt](B4-logs.txt) | corrigé (MS1 ne consomme pas `transfusion.reaction.reported`, décision du 14/12) |
| M2 | Gateway : `/api/v1/slots/**` non routé | B3 | `07a8b96` | [B3-routage.txt](B3-routage.txt) | corrigé |
| M3 | Trace de MS5 sous un préfixe routé vers MS4 | B3 | `07a8b96` | [B3-routage.txt](B3-routage.txt) | corrigé |
| M4 | Appel MS4 → MS5 absent, hôpitaux de démo absents | B2 | `e5c4180` | [B2-transfusion-stock.txt](B2-transfusion-stock.txt) | corrigé ; interrupteur à `false`, activation prévue en B8 |
| M5 | Méthodes de contrôleur sans `@PreAuthorize` | B6 | `f2e97ee` | [B6-securite.txt](B6-securite.txt) | corrigé |
| M6 | MS3 : `collectedAt` nul possible | B5 | `8869996` | [B5-chaine-poche.txt](B5-chaine-poche.txt) | corrigé |
| M7 | Profils de test masquant la configuration, tests de contrôleur manquants | B6 | `f2e97ee`, `d70b5b9` | [B6-tests.txt](B6-tests.txt), [B6-circuits.txt](B6-circuits.txt) | corrigé |
| M8 | MS2 : `bagCode` hors format `DL-AAAA-NNNNNN` | B5 | `8869996` | [B5-chaine-poche.txt](B5-chaine-poche.txt) | corrigé |
| M9 | Contrat MS2 tronqué, payloads non définis | B4, B7a, B7b | `f2027e7`, `bb1ca38`, B7b | [B7b-contrats.txt](B7b-contrats.txt) | corrigé |

## Mineurs

| ID | Problème | Lot | Commit | Preuve | Statut |
|---|---|---|---|---|---|
| m1 | `.properties` non ASCII | B7a | `bb1ca38` | [B7b-controles.txt](B7b-controles.txt) | corrigé |
| m2 | Valeurs communes redéfinies localement | B7a | `bb1ca38` | [B7a-tests.txt](B7a-tests.txt) | corrigé |
| m3 | URL H2 et console hors profil dev | B7a | `bb1ca38` | [B7a-tests.txt](B7a-tests.txt) | corrigé |
| m4 | Erreurs sans `code` stable (`MALFORMED_JSON`) | B7a | `bb1ca38` | [B7a-tests.txt](B7a-tests.txt), [B7a-gateway.txt](B7a-gateway.txt) | corrigé |
| m5 | MS2 et MS5 : packages `entity/`, `enums/`, `feign/`, Lombok hors entités | — | — | — | **accepté** : refactorisation facultative du plan (B7), sans effet fonctionnel, avec un risque de régression juste avant B8 |
| m6 | Relais après commit sans gestion de panne RabbitMQ | B7a | `bb1ca38` | [B7a-tests.txt](B7a-tests.txt) | corrigé |
| m7 | Données de démo MS1 et MS7 divergentes | B7a, B7b | `bb1ca38`, B7b | [demo-data.md](../../contracts/demo-data.md) | corrigé ; les bases existantes sont réinitialisées en B8 |
| m8 | Restes de MS6 | B7b | B7b | [B7b-gateway.txt](B7b-gateway.txt), [B7b-controles.txt](B7b-controles.txt) | corrigé ; `QUALITY_AGENT` et `quality1` conservés (trace MS5, rendez-vous MS2) |
| m9 | IntelliJ : bases H2 créées à la racine | B7b | B7b | [README racine](../../../README.md) | corrigé par consigne : `.idea/` est local et ignoré par git ; configurations à refaire au lot C |
| m10 | `keycloak/secrets.local.txt` absent de la copie | B7b | B7b | [README racine](../../../README.md) | corrigé par consigne : le fichier reste volontairement hors de git ; `setup-realm.cmd` le régénère |
| m11 | Versions et wrapper hétérogènes | B7a | `bb1ca38` | [B7a-tests.txt](B7a-tests.txt) | corrigé |
| m12 | MS2 : constante d'événement orpheline | B7a | `bb1ca38` | [B7a-tests.txt](B7a-tests.txt) | corrigé |

## Cosmétiques

| ID | Problème | Lot | Commit | Preuve | Statut |
|---|---|---|---|---|---|
| c1 | Guide : `urgency:"HIGH"` n'existe pas | B7b | B7b | [guide](../../../GUIDE-DEVELOPPEMENT.md), annexes A4 et A8 | corrigé (`URGENT`) |
| c2 | Documents disant que les tests n'ont pas pu être exécutés | B7b | B7b | [PROJECT_STATUS.md](../../../PROJECT_STATUS.md), [rapport d'intégration](../../integration-ms2-ms3-ms5.md) | corrigé |
| c3 | Chemins absolus dans des preuves anciennes | — | — | — | **accepté** : preuves historiques datées, les réécrire les fausserait ; aucun effet |
| c4 | `.idea/.name` = « DamLink1 » | — | — | — | **accepté** : fichier local ignoré par git, disparaît avec le déplacement (lot C) |

## Constats nouveaux du lot B7b

Trouvés en comparant le code et les contrats. N1 et N2 ont été corrigés dans ce lot, avec l'accord d'Amin (18/12) ; les autres sont ouverts, rien n'a été modifié.

| ID | Service | Constat | Base du constat | Suite proposée |
|---|---|---|---|---|
| N1 | MS2, MS5 | Aucun gestionnaire de `DataIntegrityViolationException` (présent dans MS1, MS3, MS4) : doublon simultané ou texte trop long en 500 | reproduit par test | **corrigé** : 409 `UNIQUE_CONSTRAINT_VIOLATION` ou 400 `VALIDATION_ERROR`, `DataIntegrityTest` dans les deux services ([B7b-tests.txt](B7b-tests.txt)) |
| N2 | modèle | `ExampleRemoteClient.java` (exemple commenté) transformait un 400 ou un 409 de l'appelé en 503 et parlait de 5 appels synchrones au lieu de 3 | lecture du code | **corrigé** : 4xx relayés, 3 appels |
| N3 | MS1, MS3, MS4 | Tri sur un champ inconnu (`?sort=foo`) : probablement une 500 | lecture du code, non reproduit | à décider |
| N4 | MS1 | Un texte de plus de 255 caractères donne 409 `UNIQUE_CONSTRAINT_VIOLATION`, code trompeur | lecture du code, non reproduit | limite inscrite au contrat |
| N5 | MS3, MS4, MS7 | Javadoc périmées (« à confirmer », « proposé ») sur des payloads validés | lecture du code | cosmétique |
| N6 | modèle | Commentaire de `application.properties` : conseille encore « Stop (IntelliJ) » pour un service H2, contraire au guide §19.4 (Ctrl+C) | lecture | cosmétique |
| N7 | MS4 | Commentaire de `config-repo/stock-service.properties` : « tant que transfusion-service n'existe pas », périmé | lecture | à corriger en B8 avec l'activation de l'interrupteur |
