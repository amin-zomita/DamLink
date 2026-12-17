# DamLink : état du projet

> Mis à jour à la fin de chaque session par l'Agent Supervisor (voir `CLAUDE.md`). Plan détaillé : [PLAN-ACTION.md](PLAN-ACTION.md).

- **Dernière mise à jour** : 17/12/2026, fin de session du lot B6 (en cours)
- **Dossier de travail** : `C:\Users\Amine\Downloads\DamLink-integrated-MS1`, dépôt git local (branche `develop`, sans remote)
- **Référence** : `C:\Users\Amine\Desktop\DamLink`, lecture seule (dépôt GitHub `amin-zomita/DamLink`, `develop` à `ff674cb`)
- **Dernier commit** : `fix(security,tests): rôles sur tous les endpoints, profil de test commun et circuits Feign` (B6, hash : `git log -1`) ; précédents `f2027e7` (B4), `8869996` (B5)

## Où on en est

L'audit de la phase A est terminé : [AUDIT-PHASE-A.md](../verification/audit/AUDIT-PHASE-A.md).

| Indicateur | Valeur |
|---|---|
| Projets Maven | 10 (3 d'infrastructure, modèle, MS1, MS2, MS3, MS4, MS5, MS7) |
| Tests | **683 verts**, 0 échec (Eureka 1, Config 2, Gateway 25, modèle 14, MS1 127, MS2 113, MS3 72, MS4 188, MS5 64, MS7 77) |
| Exécution réelle | **8 applications UP** dans Eureka, health 200, 401 sans jeton partout |
| Routage Gateway | **46 endpoints sur 46** joignables via la Gateway (B3) |
| RabbitMQ | **10 files sur 10** avec leur consommateur : 8 à l'audit, plus les 2 de `donor-service` (B4) ; contrôle d'ensemble en B8 |
| Scénario §19.3 | Étapes 1 (B1), 2 à 3 jusqu'à l'entrée en stock (B5 : prélèvement → analyse → qualification → unité `AVAILABLE`) et 5 (B2 : transfusion → `transfusion.recorded` → unité `TRANSFUSED`) **réparées** ; contrôle complet en B8 |
| Régressions par rapport à la référence | Aucune. MS4 modifié dans le périmètre du lot B2 seulement (client `transfusion-service`, `HospitalVerifier`, tests) ; infrastructure, Keycloak, config-repo, MS7 et modèle identiques |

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
| B6 | Sécurité et tests (M5, M7) | **en cours** : tests et matrice OK, circuit MS5 → MS4 prouvé ; reste la preuve réelle « 404/403 de MS1 relayés par MS2, circuit CLOSED » (aucun compte DONOR sans profil MS1) | commit du lot B6 | `docs/verification/integration/B6-*.txt` |
| B7 | Documentation, mineurs, cosmétiques | à faire | — | — |
| B8 | Scénario §19.3 complet et non-régression | à faire | — | — |
| G1 | Analyse des branches Git (lecture seule) | à faire | — | — |
| C | Déplacement vers `Desktop\DamLink-Platform` et publication `integration/v1` | à faire | — | — |
| G2 | Nettoyage Git (après approbation écrite d'Amin) | à faire | — | — |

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

## Décisions ouvertes

1. Retrait définitif des restes de MS6 (route Gateway, rôle `QUALITY_AGENT`, config-repo, schémas) : PROJECT_STATUS point 2.
2. Responsables fonctionnels de MS1, MS2, MS3, MS5 (« à attribuer »).

## Problèmes ouverts

Constats du lot B6 (17/12) :
- **Preuve manquante pour valider B6** : 20 appels MS2 → MS1 avec un 404 (ou 409) relayé et circuit `DonorClientcheckMyEligibility` CLOSED. Seuls donor1 et donor2 ont le rôle DONOR, et tous deux ont un profil MS1 rattaché. Il faut un compte Keycloak DONOR temporaire sans profil (comme `donor-b4` en B4), sur accord d'Amin. Un 403 de MS1 via MS2 est inatteignable, car les deux endpoints exigent DONOR. Le reste du contrôle MS2 → MS1 est prouvé : 20 × 409 métier avec MS1 à 200 → CLOSED ; MS1 arrêté → OPEN et `PENDING_VERIFICATION` ; relance → HALF_OPEN puis CLOSED.
- Le modèle `_template-service` a une Javadoc de `ServiceIntegrationTest` encodée deux fois en UTF-8 (copies MS2, MS3 et MS5 réparées) → B7.
- MS2 : un refus de rôle `@PreAuthorize` renvoie 403 `FORBIDDEN`, comme un refus de propriété (handler `AccessDeniedException`) → B7 (m4, avec A5).
- MS5 : `GlobalExceptionHandler` n'étend pas `ResponseEntityExceptionHandler` ; avec `problemdetails.enabled`, le 400 de validation sort probablement sans `code` → B7 (m4, déjà noté en B3).
- MS5 : `MISSING_HOSPITAL_ID` / `INVALID_HOSPITAL_ID` absents du contrat, et nommés différemment de `HOSPITAL_CLAIM_MISSING` (MS4) → B7.
- Replis : un 400 de MS1 devient `PENDING_VERIFICATION` dans MS2 ; un 400 ou un 409 de l'appelé devient 503 dans MS4 et MS5 (logique métier, hors B6). Le circuit ne compte plus ces cas comme pannes → B7.
- MS2 : console H2 en `permitAll` dans tous les profils (m3) ; MS1, MS4 et MS7 : `/actuator/**` en `permitAll` (`metrics` lisible sans jeton) ; délais Feign 2 s + 3 s supérieurs au TimeLimiter de 4 s (sans effet sur le comportement, 503 cohérent) → B7.
- Arrêt propre : les consoles lancées par l'outil héritent d'un Ctrl+C désactivé. Le testeur a réactivé Ctrl+C dans son lanceur ; plusieurs composants ont été arrêtés par `System.exit(0)`, qui passe par les mêmes crochets d'arrêt Spring. Journaux d'arrêt propre présents pour MS1 à MS7 → méthode à valider par Amin.
- Données de démo modifiées en B6 : MS5 patient 3 `PAT-B6-H1-ONEG` et transfusion 3 ; MS4 commande 2 livrée, unité `DL-2026-900038` `TRANSFUSED` ; MS2 créneau 33, rendez-vous 33 à 39 annulés → réinitialisation en B8.

Ceux de l'audit A sauf B1..B5, M2..M4, M6, M8 et M1 (corrigés) : M5, M7, M9, m1..m12, c1..c4 (voir PLAN-ACTION pour leur lot). Constats du lot B1, non bloquants :
- O1 : un 403 d'autorisation Spring (`@PreAuthorize`) a un corps vide dans MS1 (pas de Problem Details) → B7 (m4).
- O3 : la réponse de `PATCH /appointments/{id}/status` (MS2) renvoie l'ancien `updatedAt` (valeur en base correcte) → B7.
- O4 : MS1 arrêté → `POST /appointments` répond en ~4 s (TimeLimiter) ; circuit breaker OpenFeign nommé `DonorClient#checkMyEligibility()`, les propriétés locales `resilience4j...donorClient.*` ne s'appliquent pas et les 404/409 comptent comme échecs du circuit → B6/B7.
- B2 : les 404 et 401/403 des appelés comptent comme échecs dans les circuits OpenFeign (MS2, MS4, MS5) : une série de refus peut ouvrir le circuit → **B6** (`ignore-exceptions` dans `config-repo/application.properties`, décision du 14/12).
- B2 : MS4/MS5 injoignable → repli après le TimeLimiter (4 s) et non immédiatement ; conforme (503) mais lent.
- B2 : codes `HOSPITAL_NOT_FOUND` / `HOSPITAL_INACTIVE` déclarés dans `TransfusionClientFallbackFactory` / `HospitalVerifier` et non dans `ErrorCodes` de MS4 (hors périmètre du lot) → B6/B7.
- B2 : interrupteur `damlink.stock.hospital-verification.enabled` testé à `true` puis remis à `false` (config-repo sans diff) ; activation décidée en B8.
- B2 : un 403 `@PreAuthorize` de MS5 a le code `ACCESS_DENIED`, un 403 de propriété le code `FORBIDDEN` → un seul code par cas, aligné sur le guide §9, en B6/B7 (m4).
- B3 : les 400 de validation de MS5 n'ont pas de champ `code` (`VALIDATION_ERROR` attendu, guide §9) → B7 (m4).
- B5 : réinitialiser **ensemble** les bases H2 de MS2 et MS3 et `damlink_stock` : sinon la numérotation repart à 001000 et MS3 ignore (WARN) les codes déjà connus.
- B5 : `damlink_transfusion` n'a pas été réinitialisée avec `damlink_stock` : MS5 garde les transfusions de DL-2026-900034 et 900003 du lot B2, alors que MS4 les a remises à l'état de démo → réinitialiser aussi MS5 en B8.
- B5 : les analyses de démo MS3 portent les `donationId` 1 à 4, comme les premiers dons réels de MS2 : traçabilité ambiguë en démo, aucune contrainte violée → B7.
- B5 : durée de conservation des globules rouges (42 j) définie dans MS3 et dans MS4 ; `damlink.lab.red-cells-shelf-life-days` à ajouter au config-repo → B7. Contrat `stock-service.md` §7 : `bag.qualified` encore noté « proposition » → B7.
- B3 : la route Gateway `quality-service` (MS6) n'a aucun endpoint derrière → m8, décision d'Amin.

- B4 : réinitialiser **ensemble** MS1 et `donor_locations` de MS7 : donor1 y est non éligible jusqu'au 12/06/2027 (rejet du test) et les données de démo ne publient rien → obligatoire avant B8.
- B4 : `DELETE /donors/{id}` ne publie rien (MS7 garde sa copie ; une réinscription avec le même login finirait probablement en DLQ) et échoue en 409 `UNIQUE_CONSTRAINT_VIOLATION` si le donneur a un ajournement (lecture du code, non testé) → décision d'Amin, B7.
- B4 : `nextEligibleDate` de `GET /donors/me` (délai entre dons seul) diffère de `/me/eligibility` (ajournements compris) → B7.
- B4 : donor2 est ajourné dans MS1 et éligible dans MS7 tant qu'aucun événement n'est publié → B7.
- B4 : guide (§12, MS1 encore consommateur de la réaction), `geo-service.md` §7.2 et §11.1 (« à confirmer par MS1 »), `lab-service.md` (« prévu pour MS1 ») à mettre à jour → B7.
- B4 : `spring-boot:run` + Ctrl+C arrête brutalement la JVM ; pour les services H2, lancer `java -jar target\<service>.jar` puis Ctrl+C (arrêt propre vérifié sur MS1, MS2 et MS3).

## Prochaine étape

**Lot B7** (décisions du 17/12 consignées dans PLAN-ACTION), après la preuve manquante de B6 (compte DONOR temporaire sans profil MS1, sur accord d'Amin), qui fera passer B6 à « validé ». Ordre global : B7 → B8 → G1 → C → G2.
