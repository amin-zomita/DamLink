# DamLink : état du projet

> Mis à jour à la fin de chaque session par l'Agent Supervisor (voir `CLAUDE.md`). Plan détaillé : [PLAN-ACTION.md](PLAN-ACTION.md).

- **Dernière mise à jour** : 13/12/2026, fin du lot B1
- **Dossier de travail** : `C:\Users\Amine\Downloads\DamLink-integrated-MS1`, dépôt git local (branche `develop`, sans remote)
- **Référence** : `C:\Users\Amine\Desktop\DamLink`, lecture seule (dépôt GitHub `amin-zomita/DamLink`, `develop` à `ff674cb`)
- **Dernier commit** : `fix(donor,collection): identité du donneur par preferred_username et éligibilité réelle` (hash : `git log -1`) ; précédent `68a992c` (pilotage G1/G2)

## Où on en est

L'audit de la phase A est terminé : [AUDIT-PHASE-A.md](../verification/audit/AUDIT-PHASE-A.md).

| Indicateur | Valeur |
|---|---|
| Projets Maven | 10 (3 d'infrastructure, modèle, MS1, MS2, MS3, MS4, MS5, MS7) |
| Tests | **375 verts**, 0 échec (MS1 42, MS2 16, MS4 165, MS7 77, autres inchangés) |
| Exécution réelle | **8 applications UP** dans Eureka, health 200, 401 sans jeton partout |
| RabbitMQ | 8 files sur 11 avec 1 consommateur (`donor-service.*` absentes) |
| Scénario §19.3 | Étape 1 **réparée** (B1 : donor1 → rendez-vous `CONFIRMED`, `donorId=1`) ; **étape 5 (MS5 → MS4) toujours cassée** (lot B2) |
| Régressions par rapport à la référence | Aucune (infrastructure, Keycloak, config-repo commun, MS4, MS7 et modèle identiques) |

## État des lots

| Lot | Titre | Statut | Commit | Preuve |
|---|---|---|---|---|
| A | Audit en lecture seule | **validé** | (inclus dans le commit B0) | `docs/verification/audit/AUDIT-PHASE-A.md` |
| B0 | Mise en place du pilotage | **validé** | `bf39bee` | `CLAUDE.md`, `.claude/agents/`, `docs/pilotage/` |
| B1 | Identité du donneur (B1, B2, B3) | **validé** | commit du lot B1 | `docs/verification/integration/B1-*.txt` |
| B2 | MS5 ↔ MS4 (B4, B5, M4) | à faire | — | — |
| B3 | Routage Gateway (M2, M3) | à faire | — | — |
| B4 | Événements MS1 (M1) | à faire | — | — |
| B5 | `collectedAt` MS3, `bagCode` (M6, M8) | à faire | — | — |
| B6 | Sécurité et tests (M5, M7) | à faire | — | — |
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
| 13/12 | Ordre B1 → B8 → G1 → C → G2 ; publication via `integration/v1` depuis `origin/develop` ; hygiène Git (tag `archive/<branche>` avant toute suppression, jamais de `push --force`) | Amin |

## Décisions ouvertes

1. Retrait définitif des restes de MS6 (route Gateway, rôle `QUALITY_AGENT`, config-repo, schémas) : PROJECT_STATUS point 2.
2. Payloads des événements MS1 (`events.md` §4.1, 4.2) et de `bag.rejected` : à confirmer avant B4.
3. Responsables fonctionnels de MS1, MS2, MS3, MS5 (« à attribuer »).

## Problèmes ouverts

Ceux de l'audit A sauf B1, B2, B3 (corrigés) : B4, B5, M1..M9, m1..m12, c1..c4 (voir PLAN-ACTION pour leur lot). Constats du lot B1, non bloquants :
- O1 : un 403 d'autorisation Spring (`@PreAuthorize`) a un corps vide dans MS1 (pas de Problem Details) → B7 (m4).
- O3 : la réponse de `PATCH /appointments/{id}/status` (MS2) renvoie l'ancien `updatedAt` (valeur en base correcte) → B7.
- O4 : MS1 arrêté → `POST /appointments` répond en ~4 s (TimeLimiter) ; circuit breaker OpenFeign nommé `DonorClient#checkMyEligibility()`, les propriétés locales `resilience4j...donorClient.*` ne s'appliquent pas et les 404/409 comptent comme échecs du circuit → B6/B7.
- Rendez-vous `PENDING_VERIFICATION` sans `donorId` : pas de mécanisme de re-vérification (le donneur annule et reprend rendez-vous) → décision à prendre.
- M2 confirmé : `POST /api/v1/slots` via la Gateway → 404 → B3.

## Prochaine étape

**Lot B2 : MS5 ↔ MS4** (indépendant). Ordre global : B2 … B8 → G1 → C → G2.
