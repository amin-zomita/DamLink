# DamLink : état du projet

> Mis à jour à la fin de chaque session par l'Agent Supervisor (voir `CLAUDE.md`). Plan détaillé : [PLAN-ACTION.md](PLAN-ACTION.md).

- **Dernière mise à jour** : 18/12/2026, lot B7a validé
- **Dossier de travail** : `C:\Users\Amine\Downloads\DamLink-integrated-MS1`, dépôt git local (branche `develop`, sans remote)
- **Référence** : `C:\Users\Amine\Desktop\DamLink`, lecture seule (dépôt GitHub `amin-zomita/DamLink`, `develop` à `ff674cb`)
- **Dernier commit** : `fix: replis 4xx, codes d'erreur, actuator, reasonCategory et désactivation du donneur` (B7a, hash : `git log -1`) ; précédents `d70b5b9` et `f2e97ee` (B6), `f2027e7` (B4)

## Où on en est

L'audit de la phase A est terminé : [AUDIT-PHASE-A.md](../verification/audit/AUDIT-PHASE-A.md).

| Indicateur | Valeur |
|---|---|
| Projets Maven | 10 (3 d'infrastructure, modèle, MS1, MS2, MS3, MS4, MS5, MS7) |
| Tests | **782 verts**, 0 échec (Eureka 1, Config 2, Gateway 25, modèle 14, MS1 150, MS2 135, MS3 86, MS4 202, MS5 80, MS7 87) |
| Exécution réelle | **8 applications UP** dans Eureka, health 200, 401 sans jeton partout |
| Routage Gateway | **46 endpoints sur 46** joignables via la Gateway (B3) |
| RabbitMQ | **10 files sur 10** avec leur consommateur : 8 à l'audit, plus les 2 de `donor-service` (B4) ; contrôle d'ensemble en B8 |
| Scénario §19.3 | Étapes 1 (B1), 2 à 3 jusqu'à l'entrée en stock (B5 : prélèvement → analyse → qualification → unité `AVAILABLE`) et 5 (B2 : transfusion → `transfusion.recorded` → unité `TRANSFUSED`) **réparées** ; contrôle complet en B8 |
| Écarts avec la référence | MS4 modifié en B2, B6 et B7a, MS7 en B7a (actuator, `donor2`), dans le périmètre des lots ; Keycloak et modèle identiques ; aucune régression de test |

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
| B7a | Replis 4xx, codes d'erreur, actuator, `reasonCategory`, désactivation | **validé** | commit « fix: replis 4xx, codes d'erreur, actuator… » | `docs/verification/integration/B7a-*.txt` |
| B7b | Documentation, cosmétiques | à faire | — | — |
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
| 18/12 | B7a : tout 4xx d'un appelé est relayé (statut et code), seuls panne, timeout et circuit ouvert donnent 503 ou `PENDING_VERIFICATION` ; `HOSPITAL_CLAIM_MISSING` commun à MS4 et MS5 ; 403 de rôle sans corps = norme commune ; `metrics` réservé à ADMIN ; console H2 en dev seulement | Amin |
| 18/12 | B7a : catégorie absente → `MEDICAL` (MS3 par défaut, MS1 avec WARN) ; `TECHNICAL` refusé si un test est positif (409 `MEDICAL_REASON_REQUIRED`) ; code par défaut `REMOTE_REQUEST_REJECTED` quand l'appelé n'en donne pas | supervisor (contrat), à confirmer |

## Décisions ouvertes

1. Retrait définitif des restes de MS6 (route Gateway, rôle `QUALITY_AGENT`, config-repo, schémas) : PROJECT_STATUS point 2.
2. Responsables fonctionnels de MS1, MS2, MS3, MS5 (« à attribuer »).
3. Confirmer la règle 409 `MEDICAL_REASON_REQUIRED` (rejet `TECHNICAL` interdit si un test est positif), ajoutée en B7a par prudence.
4. Actuator de la Gateway et du modèle encore public (`metrics`) : l'aligner ou non sur les 6 services (infrastructure, hors périmètre de B7a).

## Problèmes ouverts

À traiter en B7b (documentation) :
- M9 et cosmétiques c1..c4 ; documenter dans le guide le 403 sans corps d'un refus de rôle.
- Guide A3 et §10.2, modèle `_template-service` : encore `/actuator/**` en `permitAll`. Javadoc de `ServiceIntegrationTest` du modèle encodée deux fois en UTF-8.
- Guide (§12, MS1 encore consommateur de la réaction), `geo-service.md` §7.2 et §11.1 (« à confirmer par MS1 »), `lab-service.md` (« prévu pour MS1 ») à relire.
- B5 : les analyses de démo MS3 portent les `donationId` 1 à 4, comme les premiers dons réels de MS2 (traçabilité ambiguë en démo).
- B4 : `nextEligibleDate` de `GET /donors/me` (délai entre dons seul) diffère de `/me/eligibility` (ajournements compris).

À traiter en B8 (bases de démo, après accord d'Amin) :
- Réinitialiser ensemble MS2, MS3, MS4 et MS5 ; ensemble MS1 et `donor_locations` de MS7.
- Données modifiées pendant les lots : MS5 patient 3 et transfusion 3 ; MS4 commande 2 et unité `DL-2026-900038` ; MS2 créneau 33 et rendez-vous 33 à 39 ; MS3 analyses 5, 33 et 34 ; MS1 donor1 et donneur 3 ajournés ; MS7 donneurs 2 et 3 non éligibles.
- Activer `damlink.stock.hospital-verification.enabled`.

Limites connues :
- Désactivation : pas de réactivation en v1, rendez-vous existants non annulés, pas de réinscription avec le même compte.
- `ignore-exceptions` ne couvre que 400, 401, 403, 404 et 409 : un autre 4xx est relayé, mais compte comme un échec du circuit.
- Sans Config Server, les réglages RabbitMQ de nouvelle tentative et de DLQ sont absents (comme dans le modèle, MS4 et MS7) : toujours le démarrer.
- Service appelé injoignable : réponse après le TimeLimiter de 4 s.
- `spring-boot:run` + Ctrl+C arrête brutalement la JVM : pour les services H2, `java -jar target\<service>.jar`.
- Mineurs non corrigés : m5 (facultatif, risque de régression), m8 (décision 1), m9 et m10 (hors code). Route Gateway `quality-service` sans endpoint derrière (m8).

## Prochaine étape

**Lot B7b** (documentation). Ordre global : B7b → B8 → G1 → C → G2.
