# DamLink : état du projet

> Mis à jour à la fin de chaque session par l'Agent Supervisor (voir `CLAUDE.md`). Plan détaillé : [PLAN-ACTION.md](PLAN-ACTION.md).

- **Dernière mise à jour** : 27/12/2026. **Lot D validé, fusionné et publié** : PR #20 `feature/docker` → `develop` (merge `1309c83`), release PR #21 `develop` → `main` (merge `48c792c`), tag `v1.1.0`.
- **Dossier de travail** : `C:\Users\Amine\Desktop\DamLink-Platform`, clone de `amin-zomita/DamLink`, branche `develop`
- **Anciens dossiers, en lecture seule, à archiver par Amin** : `Desktop\DamLink`, `Downloads\DamLink-integrated-MS1`
- **Versions publiées** : tag `v1.0` sur `456a876` ; tag `v1.0.1` sur `c2a9645` (`main`, PR 19) ; **tag annoté `v1.1.0` sur `48c792c`** (`main`, PR 21, dockerisation), poussé et vérifié sur GitHub le 27/12

## Où on en est

**Lot D (26-27/12) : dockerisation complète, validé.**
- **Fichiers** : Dockerfiles des 10 projets, `docker-compose.yml` (13 conteneurs), profil `docker` dans `config-repo`, realm Keycloak importé sans secret, `.env` ignoré, scripts Windows et Linux, devcontainer.
- **Tests Maven** : 921 verts.
- **Pile Docker** : exécutée dans GitHub Codespaces, car Docker ne peut pas lancer de conteneur sur le poste. Résultats : vérification 43/43, scénario DEMO-FINALE 34/34, persistance 58/58 (arrêts H2 propres, code 143).
- **Rapports** : [RAPPORT-DOCKER.md](../rapports/RAPPORT-DOCKER.md) (A) et [RAPPORT-PROJET.md](../rapports/RAPPORT-PROJET.md) (B). Guide : [docker/README.md](../../docker/README.md).

**Tous les lots sont terminés** (A à G2, puis D) : 921 tests verts, scénario final OK, versions `v1.0`, `v1.0.1` et `v1.1.0` publiées, pile Docker validée. Restent les actions d'Amin (« Prochaine étape »).

Nettoyage Git (G2) : 16 branches archivées par un tag `archive/<branche>`, puis supprimées ; worktree `Desktop\DamLink-ms7` supprimé. Il ne reste que `main` et `develop` sur GitHub, plus `docs/g2-final` jusqu'à sa fusion. Preuve : [G2-EXECUTION.md](../verification/git/G2-EXECUTION.md).

L'audit de la phase A est terminé : [AUDIT-PHASE-A.md](../verification/audit/AUDIT-PHASE-A.md).

| Indicateur | Valeur |
|---|---|
| Projets Maven | 10 (3 d'infrastructure, modèle, MS1, MS2, MS3, MS4, MS5, MS7) |
| Tests | **921 verts**, 0 échec (Eureka 1, Config 2, Gateway 43, modèle 24, MS1 188, MS2 137, MS3 110, MS4 247, MS5 82, MS7 87) ; relancés le 21/12 sur `83a2046` |
| Exécution réelle | 8 UP vérifié le 21/12 : **8 applications UP** dans Eureka, health 200 sur les 9 ports, 401 sans jeton via la Gateway (3 chemins testés) ; aucun appel avec jeton rejoué : Keycloak ne répondait pas |
| Branches GitHub | `main` et `develop` (plus `docs/d-final` jusqu'à sa fusion) ; 18 tags `archive/*`, dont `archive/feature/docker` (`c54e8c5`) ; `feature/docker` supprimée après la fusion #20 |
| Routage Gateway | **46 endpoints sur 46** joignables via la Gateway (B3) |
| RabbitMQ | **10 files sur 10** avec leur consommateur : 8 à l'audit, plus les 2 de `donor-service` (B4) ; 10 DLQ vides après le scénario (B8) |
| Scénario §19.3 | **Complet, de bout en bout via la Gateway** (B8) : [B8-scenario.txt](../verification/integration/B8-scenario.txt) ; déroulé pour le jury : [DEMO-FINALE.md](../DEMO-FINALE.md) |
| Écarts avec la référence | MS4 modifié en B2, B6, B7a et B8, MS7 en B7a (actuator, `donor2`), dans le périmètre des lots ; Keycloak et modèle identiques ; aucune régression de test |

## État des lots

| Lot | Titre | Statut | Commit | Preuve |
|---|---|---|---|---|
| A | Audit en lecture seule | **validé** | (inclus dans le commit B0) | `docs/verification/audit/AUDIT-PHASE-A.md` |
| B0 | Mise en place du pilotage | **validé** | `bf39bee` | `CLAUDE.md`, `.claude/agents/`, `docs/pilotage/` |
| B1 | Identité du donneur (B1, B2, B3) | **validé** | `68a992c`, `ad0e63f` | `docs/verification/integration/B1-*.txt` |
| B2 | MS5 ↔ MS4 (B4, B5, M4) | **validé** | `e5c4180` | `docs/verification/integration/B2-*.txt` |
| B3 | Routage Gateway (M2, M3) | **validé** | `07a8b96` | `docs/verification/integration/B3-*.txt` |
| B4 | Événements MS1 (M1) | **validé** | `f2027e7` | `docs/verification/integration/B4-*.txt` |
| B5 | `collectedAt` MS3, `bagCode` (M6, M8) | **validé** | `8869996` | `docs/verification/integration/B5-*.txt` |
| B6 | Sécurité et tests (M5, M7) | **validé** | `f2e97ee`, `d70b5b9` | `docs/verification/integration/B6-*.txt` |
| B7a | Replis 4xx, codes d'erreur, actuator, `reasonCategory`, désactivation | **validé** | `bb1ca38` | `docs/verification/integration/B7a-*.txt` |
| B7b | Documentation, retrait de MS6, actuator Gateway et modèle | **validé** | `f0ba1dc` | `docs/verification/integration/B7b-*.txt`, `SYNTHESE-B.md` |
| B8 | Scénario §19.3 complet et non-régression | **validé** | `d7c7b41` | `docs/verification/integration/B8-*.txt`, `docs/DEMO-FINALE.md` |
| G1 | Analyse des branches Git (lecture seule) | **validé** | commit « docs(git): analyse des branches (G1) » | `docs/verification/git/RAPPORT-BRANCHES.md` |
| C | Publication `integration/v1` et déplacement vers `Desktop\DamLink-Platform` | **validé** | `1b62415`, `c288564`, PR 15 (`bd992aa`), PR 16 (`456a876`), tag `v1.0` | `docs/verification/integration/C-publication.txt`, `C-deplacement.txt` |
| G2 | Nettoyage Git (approbation écrite d'Amin le 21/12) | **terminé** | branche `docs/g2-final` | `docs/verification/git/G2-EXECUTION.md` |
| D | Dockerisation complète (Docker Compose) | **validé** (27/12) | `a9fc2af`, `1824fed`, `dd78e26`, `c54e8c5` (+ preuves `66dbe6b`, `513c573` d'Amin) ; PR #20 (merge `1309c83`), release PR #21 (merge `48c792c`), tag `v1.1.0` | `docs/verification/integration/D-*.txt` : 43/43, 34/34, 58/58 ; D-tests 921 |

## Décisions prises

| Date | Décision | Par |
|---|---|---|
| 09/12 | MS6 `quality-service` retiré du périmètre (guide v1.2) | équipe |
| 13/12 | Méthode de pilotage par Agent Supervisor, un lot = une session = un commit local, aucun push sans demande | Amin |
| 13/12 | Identité du donneur : rattachement par `preferred_username`, `sub` enregistré au premier `/me` ; MS2 obtient le `donorId` via MS1, jamais par hash ; MS2 ne dépend plus de `serviceAvailable` | Amin |
| 13/12 | MS5 ↔ MS4 : DTO alignés sur le contrat stock-service, un seul circuit breaker, 401/403 relayés, hôpitaux de démo 1 et 2 dans MS5 ; appel MS4 → MS5 implémenté avec interrupteur `false` par défaut | Amin |
| 13/12 | Dossier cible du déplacement : `C:\Users\Amine\Desktop\DamLink-Platform` (lot C) | Amin |
| 13/12 | B1 : endpoint `GET /donors/me/eligibility` ; refus d'éligibilité = 409 `DONOR_NOT_ELIGIBLE` sans rendez-vous ; repli = `PENDING_VERIFICATION` avec `donorId` null, non confirmable (409 `DONOR_ID_UNRESOLVED`) ; propriété des rendez-vous par `sub` | supervisor (contrat) |
| 13/12 | Décisions B1 validées : pas de statut `REFUSED` (409 `DONOR_NOT_ELIGIBLE`) ; limite v1 sans re-vérification de `PENDING_VERIFICATION` ; 409 `DONOR_IDENTITY_MISMATCH` conservé (réinitialiser la base de démo MS1 après recréation du realm) | Amin |
| 13/12 | Ordre B1 → B8 → G1 → C → G2 ; publication via `integration/v1` depuis `origin/develop` ; hygiène Git (tag `archive/<branche>` avant toute suppression, jamais de `push --force`) | Amin |
| 14/12 | Lot B2 validé (`e5c4180`). `ignore-exceptions` des 4xx Feign traité en B6 dans `config-repo/application.properties`, avec preuve que des refus n'ouvrent pas le circuit et qu'une vraie panne l'ouvre ; `timelimiter` de 4 s conservé | Amin |
| 14/12 | Interrupteur `damlink.stock.hospital-verification.enabled` activé en B8 | Amin |
| 14/12 | B3 : `/api/v1/slots/**` routé vers MS2 ; trace MS5 déplacée vers `/api/v1/transfusions/units/{code}/trace`. Un préfixe appartient à un seul service | Amin |
| 14/12 | B5 : `bagCode` `DL-AAAA-NNNNNN` généré par MS2, `collectedAt` obligatoire dans MS3, payload `bag.qualified` exactement conforme au contrat MS4 | Amin |
| 14/12 | B5 : plage MS2 `DL-AAAA-001000` à `DL-AAAA-899999` (`000001`-`000999` démo MS3 et exemples, `9000xx` démo MS4), sans remise à zéro annuelle ; `bag.qualified` sans `analysisId` ni `donorId`, sans changement de version car ces champs n'ont jamais été contractuels | supervisor, confirmée par Amin |
| 14/12 | B4 : payloads `donor.*` de MS7 adoptés ; `bag.rejected` → ajournement de précaution de 180 jours pour tout rejet ; MS1 ne consomme pas `transfusion.reaction.reported` (10 files) ; détail dans `events.md` §4 et `donor-service.md` §4 | supervisor (contrat) |
| 17/12 | Lot B4 validé (`f2027e7`) | Amin |
| 17/12 | B7 : `bag.rejected` reçoit un champ additif `reasonCategory` (`MEDICAL` \| `TECHNICAL`), version 1 conservée ; MS1 : `MEDICAL` → ajournement `damlink.donor.rejection-deferral-days` (180), `TECHNICAL` → aucun ajournement ; aucun marqueur médical sur le bus (remplace les décisions ouvertes 3 et 4) | Amin |
| 17/12 | B7 : la suppression d'un donneur devient une désactivation (statut `INACTIVE`, historique conservé) qui publie `donor.eligibility.changed` `eligible=false` | Amin |
| 17/12 | B8 : réinitialiser ensemble MS1 et `donor_locations` de MS7 | Amin |
| 17/12 | Services H2 (MS1, MS2, MS3) : exécution par `java -jar target\<service>.jar` et arrêt par Ctrl+C (jamais d'arrêt brutal) | Amin |
| 18/12 | B7a : tout 4xx d'un appelé est relayé (statut et code), seuls panne, timeout et circuit ouvert donnent 503 ou `PENDING_VERIFICATION` ; `HOSPITAL_CLAIM_MISSING` commun à MS4 et MS5 ; 403 de rôle sans corps = norme commune ; `metrics` réservé à ADMIN ; console H2 en dev seulement | Amin |
| 18/12 | B7a : catégorie absente → `MEDICAL` (MS3 par défaut, MS1 avec WARN) ; `TECHNICAL` refusé si un test est positif (409 `MEDICAL_REASON_REQUIRED`) ; code par défaut `REMOTE_REQUEST_REJECTED` quand l'appelé n'en donne pas | supervisor (contrat) ; règle 409 confirmée par Amin le 18/12 |
| 18/12 | Lots B6 (`d70b5b9`) et B7a (`bb1ca38`) validés | Amin |
| 18/12 | B7b : un rejet `TECHNICAL` avec un test positif est refusé par 409 `MEDICAL_REASON_REQUIRED` (confirmé) | Amin |
| 18/12 | B7b : actuator de la Gateway et du modèle aligné sur les 6 services (`health` et `info` publics, le reste réservé à `ADMIN`) | Amin |
| 18/12 | B7b : restes de MS6 retirés (dossier, config-repo, route Gateway, documentation) ; rôle `QUALITY_AGENT` et utilisateur `quality1` **conservés**, car l'endpoint de trace de MS5 les utilise ; Keycloak inchangé | Amin |
| 18/12 | B7b : trois corrections ajoutées au lot : violation de contrainte en base dans MS2 et MS5 (409 ou 400 au lieu de 500), exemple Feign du modèle, ligne MS7 de `CLAUDE.md` | Amin |
| 19/12 | Lot B7b (`f0ba1dc`) validé ; responsable de MS2 : Nidhal (reporté dans README, guide §2.1 et contrat) | Amin |
| 19/12 | B8 : tri inconnu → 400 `VALIDATION_ERROR` sur `sort` ; MS1 : texte trop long → 400 ; vérification de l'hôpital par MS5 **activée** dans `config-repo` ; réinitialisation des bases de démo | Amin |
| 19/12 | B8 : tri limité par une **liste blanche** (champs de la réponse), inscrite aux contrats de MS1, MS3 et MS4 ; l'option `ignorecase` est refusée dans MS1 et MS4 (elle donnait 500) | supervisor (contrat) |
| 19/12 | Lot B8 (`d7c7b41`) validé | Amin |
| 20/12 | Lot C : les deux historiques sont **préservés** par une fusion d'historiques non liés (remplace la recopie), sans `push --force` ni réécriture | Amin |
| 20/12 | Lot C : les 5 branches des coéquipiers sont fusionnées avec `-s ours` : leurs commits entrent dans l'historique avec leurs auteurs, sans changer le contenu | Amin |
| 20/12 | Responsables : MS1 Ismail Hajali, MS2 Nidhal Gouader, MS3 Mohamed Nasri, MS5 Anis Bouattay | Amin |
| 20/12 | `Co-authored-by` confirmés pour MS1, MS2, MS3 et MS5 ; le commit `7007b58` (`ahmedyassin00009-creator`) est bien de Mohamed Nasri | Amin |
| 20/12 | Push de `integration/v1` autorisé, après contrôles | Amin |
| 20/12 | PR 15 et 16 fusionnées avec un commit de fusion ; `integration/v1` ajoutée à la liste G2 | Amin |
| 20/12 | `develop` est protégée sur GitHub : toute modification passe par une PR | Amin |
| 20/12 | Les anciens dossiers (`DamLink`, `DamLink-ms7`, `DamLink-integrated-MS1`) sont en lecture seule et gardés jusqu'à G2 ; leurs chemins sont retirés des fichiers utiles (`CLAUDE.md`, agents, terminal de démo) | Amin |
| 21/12 | G2 approuvé par écrit : liste du rapport G1 §7, plus `integration/v1` et `docs/lot-c-valide` | Amin |
| 21/12 | Ordre de clôture : documentation finale fusionnée dans `develop`, puis PR de release `develop` → `main`, puis tag `v1.0.1` sur le commit de fusion | Amin |
| 26/12 | Lot D : dockerisation sur `feature/docker`, sans push ; configuration par variables d'environnement et profil `docker` (config-repo), aucun code modifié ; ports hôte minimaux et arrêt des services natifs avant `docker compose up` ; cube/earthdistance conservés ; realm importé, secrets dans `.env` ignoré | Amin |
| 26/12 | Lot D : images multi-étapes construites dans Docker, MariaDB 10.11 (comme XAMPP) avec utilisateur `damlink`, `iss` = `localhost:8089` via `KC_HOSTNAME` et clés par `jwk-set-uri` interne, réseau de données interne, console RabbitMQ sur 15673, MS5 démarre après MS4 | supervisor |

| 27/12 | Lot D : Docker ne peut pas lancer de conteneur sur le poste (`vmcompute` et `hvsocket` absents malgré les redémarrages) ; **exécution de la pile dans GitHub Codespaces**, scripts `.sh` équivalents aux `.ps1` ; push de `feature/docker` autorisé par Amin (sans force, sans PR) | Amin |
| 27/12 | Lot D validé : les trois preuves Codespaces sont vertes (43/43, 34/34, 58/58), après la correction de deux défauts des scripts de vérification (lecture du journal d'arrêt, total paginé) ; aucun service modifié | Amin, supervisor |

## Décisions ouvertes

1. MS2 : `CollectionSite.type` et `Donation.collectedBy`, proposés par Nidhal dans `feature/ms2-contrat` et jamais codés : abandon à confirmer (non bloquant).
2. XAMPP : que faire de `multi-master.info` (voir « Point à surveiller » ci-dessous ; non bloquant).
3. **Lot futur proposé, séparé du lot D** : la Gateway répond **500** au lieu de 503 quand Keycloak est injoignable (`AuthenticationServiceException` du décodeur JWT réactif). Ce défaut existait avant le lot D et a été constaté pendant celui-ci. Le corriger demande de modifier `gateway-service` (`infrastructure/`), donc un lot de `PLAN-ACTION.md` décidé par Amin.

## Problèmes ouverts

Constats du lot B7b encore ouverts (détail : [SYNTHESE-B.md](../verification/integration/SYNTHESE-B.md)) :
- N3, N4 et N7 : **corrigés en B8**.
- N5, N6 : commentaires et Javadoc périmés (MS3, MS4, MS7, modèle), sans effet.
- La conception en ligne n'est pas mise à jour : écarts listés en tête de `conception-v2.md`.
- Analyses de démo MS3 : `donationId` 1 à 4, comme les premiers dons réels de MS2 ; suivre une poche par son `bagCode` (`demo-data.md`).

Données de démo : remises à zéro en B8, puis **à chaque répétition** par `docs/demo/remise-a-zero.ps1` (sauvegarde hors du dépôt, dans `..\DamLink-sauvegardes\`, puis réinitialisation de MS1 à MS5 et MS7 ensemble). Première sauvegarde, avant B8 : `C:\Users\Amine\Downloads\DamLink-sauvegardes\B8-2026-12-19`.

Corrigé au lot C : `remise-a-zero.ps1` échouait si `damlink_stock` ou `damlink_transfusion` n'existait pas. Une base absente est maintenant créée vide ; testé dans les deux cas.

**Incident du 21/12 (résolu)** : IntelliJ lançait les services avec Java 26 ; ensuite, après un arrêt forcé de MySQL, `damlink_stock` a été corrompue (InnoDB). Résolu en repassant à Java 17 et en recréant `damlink_stock` et `damlink_transfusion`. MySQL s'était déjà figé le 20/12 (limites ci-dessous) ; aucune cause commune n'est établie. Procédure de démarrage, d'arrêt et de dépannage : [DEMO-FINALE.md](../DEMO-FINALE.md), « Avant de démarrer — MySQL (XAMPP) ».

**Point à surveiller (constaté le 21/12 en lecture seule, non corrigé)** : le fichier `C:\xampp\mysql\data\multi-master.info` de XAMPP contient des lignes de journal à la place de noms de connexion. MariaDB ouvre donc 4 canaux de réplication parasites (threads `Slave_SQL` inactifs dans `SHOW FULL PROCESSLIST`). Aucun lien établi avec les blocages. Fichier hors du dépôt : décision à Amin.

Limites connues :
- **Docker sur ce poste** : Docker Desktop construit les images, mais aucun conteneur ne démarre (Hyper-V incomplet : `vmcompute`, `hvsocket`). La pile Docker se lance dans GitHub Codespaces (`docker/README.md` §9). Le mode natif est inchangé.
- **Gateway, Keycloak injoignable** : réponse 500 au lieu de 503 (décision ouverte 3).
- **MySQL (XAMPP, MariaDB 10.4.32) s'est figé une fois le 20/12** pendant le premier démarrage (verrou interne InnoDB, sans lien établi avec le code) : MS4 et MS5 restent `UP` mais ne répondent plus. Remède : arrêter les services, redémarrer MySQL dans XAMPP, remettre à zéro. Non reproduit ensuite. Avant la démo, vérifier que `Stock` répond.
- Désactivation : pas de réactivation en v1, rendez-vous existants non annulés, pas de réinscription avec le même compte.
- `ignore-exceptions` ne couvre que 400, 401, 403, 404 et 409 : un autre 4xx est relayé, mais compte comme un échec du circuit.
- Sans Config Server, les réglages RabbitMQ de nouvelle tentative et de DLQ sont absents (comme dans le modèle, MS4 et MS7) : toujours le démarrer.
- Service appelé injoignable : réponse après le TimeLimiter de 4 s.
- `spring-boot:run` + Ctrl+C arrête brutalement la JVM : pour les services H2, `java -jar target\<service>.jar`.
- Mineurs non corrigés : m5 (facultatif, risque de régression); c3 et c4 acceptés (preuves datées, fichier local).

## Prochaine étape

**Lot D terminé et publié (27/12).**
- **Git** :
  - PR #20 `feature/docker` → `develop`, merge `1309c83` ;
  - `feature/docker` archivée (`archive/feature/docker` sur `c54e8c5`), puis supprimée en local et sur GitHub ;
  - release PR #21 `develop` → `main`, merge `48c792c`, tag annoté `v1.1.0` ;
  - cette mise à jour du pilotage passe par `docs/d-final`, sans nouvelle release.
- **Suites, au choix d'Amin** :
  1. lot futur « Gateway 503 quand Keycloak est injoignable » (décision ouverte 3) ;
  2. intégration continue : GitHub Actions avec `clean test`, puis `docker compose up` et `docker/verifier-pile.sh` ;
  3. publication des images sur Docker Hub (`docker compose push`, compte d'Amin requis).
- **Ménage** :
  - arrêter puis supprimer le codespace s'il existe encore ;
  - sur le poste, 13 conteneurs restent en `Created` sans tourner : `docker compose down` les retire si Docker répond.

Avant le lot D :

Faits (constatés le 26/12) : PR 18 `docs/g2-final` → `develop`, PR 19 de release `develop` → `main`, tag `v1.0.1`. Restent pour Amin :
1. Archiver les anciens dossiers `Desktop\DamLink` et `Downloads\DamLink-integrated-MS1`, en lecture seule d'ici là. `Desktop\DamLink` garde ses branches locales ; leurs commits sont archivés sur GitHub.
2. Le jour de la démo, Keycloak démarré : remettre les données à zéro ([DEMO-FINALE.md](../DEMO-FINALE.md) §5).
