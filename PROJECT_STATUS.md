# PROJECT_STATUS — DamLink

Mise à jour : 18/12/2026 (lot B7b). Cette page résume l'état final ; le suivi lot par lot, les décisions et les problèmes ouverts sont dans [docs/pilotage/ETAT-PROJET.md](docs/pilotage/ETAT-PROJET.md), qui fait foi.

## Contenu du dépôt

| Élément | État |
|---|---|
| Infrastructure : Eureka, Config Server, Gateway, realm Keycloak | en place |
| MS1 Donneurs, MS2 Collectes, MS3 Laboratoire, MS4 Stock, MS5 Transfusion, MS7 Géo-urgence | API, règles métier, sécurité, événements et tests en place |
| Modèle `_template-service` | en place |
| Événements | 8 événements, 10 files, chacune avec sa `.dlq` ([events.md](docs/contracts/events.md)) |
| MS6 Réclamations & Feedback | retiré du périmètre le 09/12/2026, restes supprimés au lot B7b ; le rôle `QUALITY_AGENT` et l'utilisateur `quality1` sont conservés (trace de MS5, détail d'un rendez-vous de MS2) |
| Frontend Angular | non développé |

## Tests et vérifications

Les 10 projets Maven se testent avec `.\mvnw.cmd clean test`, sans aucun autre composant démarré. Résultats par lot : [docs/verification/integration/](docs/verification/integration/) (fichiers `*-tests.txt`).

L'audit initial ([AUDIT-PHASE-A.md](docs/verification/audit/AUDIT-PHASE-A.md)) a été traité par les lots B1 à B7b ; correspondance problème par problème : [SYNTHESE-B.md](docs/verification/integration/SYNTHESE-B.md).

## Reste à faire

- Lot B8 : scénario complet du guide §19.3, réinitialisation des bases de démonstration, activation de la vérification de l'hôpital par MS4.
- Lots G1, C et G2 : branches Git, déplacement du dossier et publication.
- Responsables de MS1, MS2, MS3 et MS5 : à attribuer.

## Historique

La version du 11/12/2026 de cette page décrivait l'intégration de MS1 et indiquait que les tests n'avaient pas pu être exécutés (pas de JDK dans cet environnement) et que les événements de MS1 restaient à faire. Les tests s'exécutent et passent depuis l'audit (phase A) ; les événements de MS1 sont en place depuis le lot B4. L'ancien texte est consultable dans l'historique git.
