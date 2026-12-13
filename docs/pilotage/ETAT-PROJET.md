# DamLink : état du projet

> Mis à jour à la fin de chaque session par l'Agent Supervisor (voir `CLAUDE.md`). Plan détaillé : [PLAN-ACTION.md](PLAN-ACTION.md).

- **Dernière mise à jour** : 13/12/2026, ajout des lots G1 et G2
- **Dossier de travail** : `C:\Users\Amine\Downloads\DamLink-integrated-MS1`, dépôt git local (branche `develop`, sans remote)
- **Référence** : `C:\Users\Amine\Desktop\DamLink`, lecture seule (dépôt GitHub `amin-zomita/DamLink`, `develop` à `ff674cb`)
- **Dernier commit** : `bf39bee` chore: état intégré audité (phase A) + pilotage B0

## Où on en est

L'audit de la phase A est terminé : [AUDIT-PHASE-A.md](../verification/audit/AUDIT-PHASE-A.md).

| Indicateur | Valeur |
|---|---|
| Projets Maven | 10 (3 d'infrastructure, modèle, MS1, MS2, MS3, MS4, MS5, MS7) |
| Tests | **347 verts**, 0 échec (dont MS4 165, MS7 77) |
| Exécution réelle | **8 applications UP** dans Eureka, health 200, 401 sans jeton partout |
| RabbitMQ | 8 files sur 11 avec 1 consommateur (`donor-service.*` absentes) |
| Scénario §19.3 | **Cassé aux étapes 1 (identité du donneur) et 5 (transfusion MS5 → MS4)** ; étapes 2, 3, 4, 6 et 7 OK, certaines avec contournement |
| Régressions par rapport à la référence | Aucune (infrastructure, Keycloak, config-repo commun, MS4, MS7 et modèle identiques) |

## État des lots

| Lot | Titre | Statut | Commit | Preuve |
|---|---|---|---|---|
| A | Audit en lecture seule | **validé** | (inclus dans le commit B0) | `docs/verification/audit/AUDIT-PHASE-A.md` |
| B0 | Mise en place du pilotage | **validé** | `bf39bee` | `CLAUDE.md`, `.claude/agents/`, `docs/pilotage/` |
| B1 | Identité du donneur (B1, B2, B3) | **en cours** | — | — |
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
| 13/12 | Ordre B1 → B8 → G1 → C → G2 ; publication via `integration/v1` depuis `origin/develop` ; hygiène Git (tag `archive/<branche>` avant toute suppression, jamais de `push --force`) | Amin |

## Décisions ouvertes

1. Endpoint MS1 utilisé par MS2 pour l'éligibilité de l'utilisateur connecté (`/donors/me/eligibility` proposé) : à trancher dans le contrat au début de B1.
2. Retrait définitif des restes de MS6 (route Gateway, rôle `QUALITY_AGENT`, config-repo, schémas) : PROJECT_STATUS point 2.
3. Payloads des événements MS1 (`events.md` §4.1, 4.2) et de `bag.rejected` : à confirmer avant B4.
4. Responsables fonctionnels de MS1, MS2, MS3, MS5 (« à attribuer »).

## Problèmes ouverts

Tous ceux de l'audit A : B1..B5, M1..M9, m1..m12, c1..c4 (voir PLAN-ACTION pour leur lot).

## Prochaine étape

**Lot B1 : identité du donneur.** Commencer par trancher l'endpoint d'éligibilité dans `docs/contracts/donor-service.md`, puis corriger MS1, puis MS2, puis faire la vérification réelle (donor1 → rendez-vous `CONFIRMED`).
