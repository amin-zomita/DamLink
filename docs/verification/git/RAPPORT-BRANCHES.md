# Lot G1 : analyse des branches Git

> Analyse du 19/12/2026, en lecture seule, de `C:\Users\Amine\Desktop\DamLink` (remote `amin-zomita/DamLink`). Seule commande d'écriture lancée dans ce dépôt : `git fetch --all --prune` (références distantes). Aucun checkout, commit, push ni suppression.
> Version intégrée comparée : `Downloads\DamLink-integrated-MS1`, commit `d7c7b41` (B8).

> **Mise à jour du 20/12 (lot C)** : les 5 branches des coéquipiers (`feature/ms1-donor-service`, `feature/ms2-contrat`, `feature/ms2-collection-service`, `feature/ms5-transfusion-service`, `laboratoire`) sont **fusionnées** dans `integration/v1` par le commit `c288564` (`-s ours` : historique et auteurs repris, contenu inchangé). Elles restent **archivées par un tag avant suppression** (§6). Condition pour G2 : les PR du lot C sont fusionnées avec un commit de fusion ; à contrôler par `git branch -r --merged origin/develop`. Les autres sections décrivent l'état du 19/12.
>
> **Après C3 (20/12)** : PR 15 et 16 fusionnées avec un commit de fusion ; `git branch -r --merged origin/develop` contient les 5 branches. `integration/v1` (`20f4903`, fusionnée par la PR 15) est **ajoutée à la liste G2** (§6 et §7) : 15 tags au total. La branche `docs/lot-c-valide`, créée pour clore le lot C, suivra la même règle après sa fusion : l'ajouter alors avec son haché.
>
> **Exécuté le 21/12/2026 (lot G2)**, avec l'approbation écrite d'Amin : commandes et résultats dans [G2-EXECUTION.md](G2-EXECUTION.md). Différences avec le §6 : **16 tags** au lieu de 15 (`docs/lot-c-valide` ajoutée) ; tags **légers** au lieu d'annotés ; branches locales de l'ancien dépôt `Desktop\DamLink` **laissées en place** (§6.4 non exécuté dans ce dépôt), leurs commits étant tous archivés sur GitHub.

## 1. À INTÉGRER : aucune branche

**Aucun code de coéquipier n'existe seulement dans une branche.** Chaque branche non fusionnée a été reprise, puis corrigée, dans la version intégrée.

**Point d'attention avant tout nettoyage** : le code de MS1, MS2, MS3 et MS5 n'est ni dans `develop` ni dans `main`. Sur GitHub, il n'existe que dans ces branches, et la version intégrée n'a pas de remote. **Le lot C doit donc précéder G2.**

Éléments de conception jamais codés, présents seulement dans une branche (non bloquants, conservés par le tag d'archive) :

| Branche | Élément | État dans la version intégrée |
|---|---|---|
| `feature/ms2-contrat` (Nidhal) | `CollectionSite.type` (`FIXED`/`MOBILE`) et `Donation.collectedBy` | absents du contrat et du code ; aucune décision écrite. À confirmer avec Nidhal |
| `feature/ms2-contrat` | paramètres `default-volume-ml`, `bag-code-prefix` ; 3 lignes de données de démo | abandonnés : volume fourni par la requête, préfixe fixe, MS2 sans données de démo |
| `feature/ms5-transfusion-service` (Anis) | champ `patientId` dans `transfusion.recorded` (celui-ci était codé) | remplacé par `transfusedAt`, seul prévu par `events.md` |

Le README de la branche `laboratoire` cite aussi des fichiers **jamais poussés** : collection Postman MS3, `rapport-verification.md`, `phase-5-rabbitmq-manuel.md`, `test-phase5-complet.ps1`, `test-gateway.ps1`, `lab-service-route.md`. Ils ne sont dans aucune branche : les demander à l'auteur s'ils sont utiles au rendu.

## 2. Inventaire et classement

Retard et avance en nombre de commits. « L » = branche locale, « D » = distante.

| Branche | Où | Dernier commit | Auteur, date | Retard / avance sur `origin/develop` | Retard / avance sur `origin/main` | PR | Classement |
|---|---|---|---|---|---|---|---|
| `develop` | L D | `ff674cb` fusion de la PR 12 | amin, 10/12 | 0 / 0 | 0 / 22 | | **À CONSERVER** (intégration) |
| `main` | L D | `d9b04d3` squelette du dépôt | amin-zomita, 09/12 | 22 / 0 | 0 / 0 | | **À CONSERVER** (livraisons) |
| `feature/infra-keycloak` | L | `36e2e98` realm Keycloak scripté | amin-zomita, 09/12 | 19 / 0 | 0 / 3 | 3, fusionnée | **SUPPRIMABLE** |
| `feature/infra-release` | L D | `bb3f0cb` preuve du clone neuf | amin-zomita, 09/12 | 14 / 0 | 0 / 8 | 6, fusionnée | **SUPPRIMABLE** |
| `feature/infra-template` | L D | `2776612` `_template-service` | amin-zomita, 09/12 | 17 / 0 | 0 / 5 | 5, fusionnée | **SUPPRIMABLE** |
| `feature/ms4-contrat` | L D | `37655c2` contrat v1 | amin-zomita, 09/12 | 12 / 0 | 0 / 10 | 7, fusionnée | **SUPPRIMABLE** |
| `feature/ms4-service` | L D | `6aa23f0` service fonctionnel | amin-zomita, 10/12 | 7 / 0 | 0 / 15 | 9, fusionnée | **SUPPRIMABLE** |
| `feature/ms4-securite-evenements` | L D | `21234c0` sécurité et événements | amin-zomita, 10/12 | 3 / 0 | 0 / 19 | 11, fusionnée | **SUPPRIMABLE** |
| `feature/ms7-contrat` (locale) | L | `7257773` fusion de la PR 8 | amin, 09/12 | 8 / 0 | 0 / 14 | 8, fusionnée | **SUPPRIMABLE** |
| `feature/ms7-contrat` (distante) | D | `b6f7d43` fusion de develop | amin-zomita, 09/12 | 9 / 0 | 0 / 13 | 8, fusionnée | **SUPPRIMABLE** |
| `feature/ms7-service` | L D | `0323ebc` proximité et consommateurs | amin-zomita, 10/12 | 7 / 0 | 0 / 15 | 10, fusionnée | **SUPPRIMABLE** |
| `feature/ms7-securite-docs` | L D, worktree | `a258718` sécurité et preuves | amin-zomita, 10/12 | 3 / 0 | 0 / 19 | 12, fusionnée | **SUPPRIMABLE** (après retrait du worktree) |
| `feature/ms1-donor-service` | D | `b27e9e3` ajout du donor service | ismailhajali944, 11/12 | 0 / 1 | 0 / 23 | **14, ouverte** | **FUSIONNÉE (lot C), À ARCHIVER PUIS SUPPRIMER** |
| `feature/ms2-contrat` | D | `8498afb` fusion de develop | amin, 10/12 (contenu : Nidhal Gouader) | 0 / 2 | 0 / 24 | **4, ouverte** | **FUSIONNÉE (lot C), À ARCHIVER PUIS SUPPRIMER** |
| `feature/ms2-collection-service` | D | `5c3fdc6` fusion de develop | Nidhal Gouader, 09/12 | 13 / 9 | 0 / 18 | **2 et 13, ouvertes** | **FUSIONNÉE (lot C), À ARCHIVER PUIS SUPPRIMER** |
| `feature/ms5-transfusion-service` | D | `1c0fee5` alignement MS5 | AnisAbouattay, 09/12 | 18 / 3 | 0 / 7 | aucune | **FUSIONNÉE (lot C), À ARCHIVER PUIS SUPPRIMER** |
| `laboratoire` (MS3) | D | `7007b58` mise à jour du projet | ahmedyassin00009-creator, 09/12 | 23 / 1 | 1 / 1 | aucune | **FUSIONNÉE (lot C), À ARCHIVER PUIS SUPPRIMER** |

- `origin/feature/infra-core` (PR 1, `ed05846`) et `origin/feature/infra-keycloak` étaient déjà supprimées sur GitHub ; le `fetch --prune` a retiré leurs références. Leurs commits sont dans `develop`.
- **Tags** : `infra-v1` seulement (annoté, vers `5e71f87`, ancêtre de `develop`). **Remise (stash)** : aucune.
- **Worktrees** : `Desktop\DamLink` (`develop`) et `Desktop\DamLink-ms7` (`feature/ms7-securite-docs`). Les deux n'ont aucune modification ni fichier non suivi.
- `git branch -r --merged origin/develop` : les 8 branches distantes fusionnées du tableau, plus `develop` et `main`. `--merged origin/main` : `main` seule.

## 3. Branches non fusionnées

Méthode : empreinte (blob) de chaque fichier comparée à toute l'historique de la version intégrée, puis lecture des fichiers différents par trois auditeurs, avec contrôle du supervisor. `git cherry` marque `+` tous leurs commits hors fusions : aucun n'a d'équivalent dans `develop`.

| Branche | Commits absents de `develop` | Diff | Identiques à HEAD | Identiques à une version antérieure intégrée | Autre contenu | Chemin jamais repris |
|---|---|---|---|---|---|---|
| `ms1-donor-service` | 1 | 31 fichiers, +1420 | 14 | 15 | 2 | 0 |
| `ms2-collection-service` | 9 | 54 fichiers, +2083 | 31 | 18 | 4 | 1 (`.gitkeep`) |
| `ms2-contrat` | 2 | 3 fichiers, +78 −1 | 0 | 0 | 3 | 0 |
| `ms5-transfusion-service` | 3 | 51 fichiers, +1936 | 29 | 17 | 4 | 1 (`.gitkeep`) |
| `laboratoire` | 1 | 52 fichiers | 28 | 21 | 3 | 0 |

Fichiers au contenu différent :

| Branche | Écart | Dans la version intégrée |
|---|---|---|
| `ms1-donor-service` | `pom.xml` et `application.properties` : base MySQL, Eureka désactivé, SQL affiché | H2 fichier (règle du guide), Eureka actif |
| `ms2-collection-service` | événement plat envoyé avant commit ; issuer Keycloak sur 8080 ; test d'intégration | enveloppe commune, envoi après commit ; issuer 8089 ; les 5 cas de test existent toujours, avec 8 autres |
| `ms2-contrat` | autre version du contrat MS2, `events.md`, `demo-data.md` | contrat réécrit : les 6 endpoints et les 6 codes d'erreur y sont ; écarts au §1 |
| `ms5-transfusion-service` | contrat, événement `transfusion.recorded`, configuration | contrat v1.4 avec les 7 endpoints ; écart `patientId` au §1. `FeignJwtConfig`, `StockUnitResponse` et `StockClientGateway` remplacés en B2 |
| `laboratoire` | README, configuration locale, `/actuator/**` public | README enrichi, configuration dans `config-repo`, actuator réservé à `ADMIN` |

- `laboratoire` est **orpheline** (aucun ancêtre commun, dossier `lab-service/` à la racine) : ne jamais fusionner son contenu (lot C : fusion `-s ours`, historique seulement).
- Les versions intermédiaires des branches (fichiers changés puis remplacés) ont aussi été contrôlées : rien à récupérer.
- Secrets : recherche par motifs dans les fichiers des branches non fusionnées, aucun secret réel. Seulement des valeurs de développement par défaut (RabbitMQ) et un mot de passe MySQL vide.

## 4. État de `main`, de `develop` et de la version intégrée

- **`main`** ne contient que le squelette du dépôt : 22 commits de retard, aucune avance. Elle peut rejoindre `develop` sans conflit.
- **`develop`** contient l'infrastructure, le modèle, MS4 et MS7 ; MS1, MS2, MS3 et MS5 n'y sont que des dossiers vides.

| Comparaison `origin/develop` → version intégrée | Fichiers |
|---|---|
| Suivis dans `develop` / dans la version intégrée | 381 / 711 |
| Identiques | 332 |
| Modifiés | 43 |
| Ajoutés (MS1, MS2, MS3, MS5, pilotage, preuves) | 336 |
| Présents dans `develop` seulement | 6 |

- Les 6 fichiers présents dans `develop` seulement sont `config-repo/quality-service.properties` (MS6 retiré) et 5 `.gitkeep`. **La copie du lot C doit aussi les supprimer**, sinon des restes de MS6 réapparaissent.
- `develop` n'a pas de travail récent à reporter : 370 de ses 381 fichiers étaient déjà identiques dans le premier commit intégré (`bf39bee`). Les versions de `develop` de 7 fichiers n'ont jamais existé telles quelles dans la version intégrée (README, guide, `CLAUDE.md`, `events.md`, `.gitignore`, 2 `config-repo`) : versions antérieures, remplacées depuis.

## 5. Structure cible et stratégie

| Référence | Rôle | Règle |
|---|---|---|
| `main` | versions livrées | reçoit seulement des PR depuis `develop` ; chaque livraison est taguée |
| `develop` | intégration | reçoit seulement des PR |
| `feature/<msX>-<sujet>` | travail éphémère | créée depuis `develop`, supprimée après fusion |
| `infra-v1`, `v1.0` | versions | tags annotés, jamais déplacés |
| `archive/<branche>` | mémoire des branches supprimées | poussé avant la suppression |

Jamais de `push --force`, jamais de réécriture d'historique.

**Ordre recommandé : C avant G2.**

Publication (lot C), push sur demande explicite d'Amin :
1. Ne pas fusionner les PR 2, 4, 13 et 14 : elles apporteraient d'anciennes versions, en conflit avec `integration/v1`.
2. Créer `integration/v1` depuis `origin/develop`, dans un worktree dédié.
3. Recopier les fichiers **suivis** de la version intégrée et supprimer les 6 fichiers ci-dessus.
4. Contrôler que l'arbre est identique (`git rev-parse "HEAD^{tree}"` égal dans les deux dépôts après le commit).
5. Pousser, ouvrir la PR vers `develop` ; Amin relit et fusionne.
6. PR `develop` → `main`, puis tag `v1.0`.
7. Fermer les PR 2, 4, 13 et 14 avec un commentaire qui renvoie à la PR d'intégration.

Un commit unique attribuerait tout le travail à Amin sur GitHub. Recommandation : citer les auteurs de MS1, MS2, MS3 et MS5 dans le commit du lot C (lignes `Co-authored-by`, avec leur accord pour l'adresse utilisée). Les tags d'archive gardent leurs commits d'origine.

## 6. Commandes de G2 (NON exécutées sur le dépôt réel)

Conditions : lot C terminé, PR d'intégration fusionnée, **approbation écrite d'Amin**, IntelliJ fermé sur `DamLink-ms7`. À lancer dans PowerShell, **bloc par bloc**, en s'arrêtant à la première erreur.

Ces commandes ont été répétées avec succès le 19/12 dans un clone jetable et un faux remote local : 14 tags, worktree retiré, 9 branches locales et 13 distantes supprimées, 0 commit orphelin. Les lignes de `integration/v1`, ajoutées le 20/12, n'ont pas été répétées.

À savoir :
- **Toutes** les branches supprimées sont taguées, même fusionnées (règle d'hygiène de `CLAUDE.md`).
- `feature/ms7-contrat` : un seul tag, sur le commit local `7257773`, qui contient aussi le commit distant `b6f7d43`. `--unset-upstream` évite le refus de `git branch -d` (la locale a un commit d'avance sur la distante, mais il est dans `develop`).
- Retirer le worktree efface aussi ses fichiers ignorés : `.idea`, `services/geo-service/target` et `keycloak/secrets.local.txt`. Ce dernier est identique, octet par octet, à celui de `Desktop\DamLink`.
- Supprimer une branche distante ferme automatiquement ses PR encore ouvertes.

### 6.0 Contrôle préalable

```powershell
Set-Location "C:\Users\Amine\Desktop\DamLink"
git fetch --all --prune
git status --short
git switch develop
git pull --ff-only
git branch --show-current
git ls-remote --heads origin
```

Attendu : aucun changement, branche `develop`, et les mêmes hachés qu'au §2 (`20f4903` pour `integration/v1` ; `develop` et `main` ont avancé au lot C). **Si une branche a bougé depuis le 19/12, ne pas la supprimer : refaire son analyse.**

### 6.1 Tags d'archive, créés sur un commit explicite

```powershell
git tag -a "archive/feature/infra-keycloak" 36e2e98faba38b0616aa7268dfa1e5c66505bc22 -m "Archive de feature/infra-keycloak avant suppression (lot G2)"
git tag -a "archive/feature/infra-release" bb3f0cbcac4c7fa87bf361f6d4dda4ad4e572180 -m "Archive de feature/infra-release avant suppression (lot G2)"
git tag -a "archive/feature/infra-template" 2776612188ae690ae1b5920c4c62766695c145b1 -m "Archive de feature/infra-template avant suppression (lot G2)"
git tag -a "archive/feature/ms4-contrat" 37655c2651638463dbd2ff713e7bacfe39aaa626 -m "Archive de feature/ms4-contrat avant suppression (lot G2)"
git tag -a "archive/feature/ms4-service" 6aa23f06f6094b57f9d6e9dfd86fbf2bb9e4755f -m "Archive de feature/ms4-service avant suppression (lot G2)"
git tag -a "archive/feature/ms4-securite-evenements" 21234c08776af130f037892b57ce3f1f7a8f2f27 -m "Archive de feature/ms4-securite-evenements avant suppression (lot G2)"
git tag -a "archive/feature/ms7-contrat" 72577731e8cc9d7c4862ab4a188186360da215b7 -m "Archive de feature/ms7-contrat avant suppression (lot G2)"
git tag -a "archive/feature/ms7-service" 0323ebcbb6536d57de6c4be03cd08d2ef8d1fa5d -m "Archive de feature/ms7-service avant suppression (lot G2)"
git tag -a "archive/feature/ms7-securite-docs" a2587181d498efb3ad9833cea7252c5bb7d30dec -m "Archive de feature/ms7-securite-docs avant suppression (lot G2)"
git tag -a "archive/feature/ms1-donor-service" b27e9e3331ec4f844bf3280a3315e04b9a951d34 -m "Archive de feature/ms1-donor-service avant suppression (lot G2)"
git tag -a "archive/feature/ms2-contrat" 8498afbe5186c06f6865144d122453c3deedb5df -m "Archive de feature/ms2-contrat avant suppression (lot G2)"
git tag -a "archive/feature/ms2-collection-service" 5c3fdc6dba3cba3aee5083a4848c0e8673fd2c3a -m "Archive de feature/ms2-collection-service avant suppression (lot G2)"
git tag -a "archive/feature/ms5-transfusion-service" 1c0fee55890e7b85d320bcd895b66a8a90d9d221 -m "Archive de feature/ms5-transfusion-service avant suppression (lot G2)"
git tag -a "archive/laboratoire" 7007b58a2a9dbd64bbc3eaf482531ecff2d83d94 -m "Archive de laboratoire avant suppression (lot G2)"
git tag -a "archive/integration/v1" 20f4903ce722086643ee2a88a44f9d12826ac2a5 -m "Archive de integration/v1 avant suppression (lot G2)"
```

### 6.2 Push des tags AVANT toute suppression, puis contrôle (15 tags attendus, chacun sur 2 lignes : le tag et son commit `^{}`)

```powershell
git push origin "refs/tags/archive/feature/infra-keycloak"
git push origin "refs/tags/archive/feature/infra-release"
git push origin "refs/tags/archive/feature/infra-template"
git push origin "refs/tags/archive/feature/ms4-contrat"
git push origin "refs/tags/archive/feature/ms4-service"
git push origin "refs/tags/archive/feature/ms4-securite-evenements"
git push origin "refs/tags/archive/feature/ms7-contrat"
git push origin "refs/tags/archive/feature/ms7-service"
git push origin "refs/tags/archive/feature/ms7-securite-docs"
git push origin "refs/tags/archive/feature/ms1-donor-service"
git push origin "refs/tags/archive/feature/ms2-contrat"
git push origin "refs/tags/archive/feature/ms2-collection-service"
git push origin "refs/tags/archive/feature/ms5-transfusion-service"
git push origin "refs/tags/archive/laboratoire"
git push origin "refs/tags/archive/integration/v1"
git ls-remote --tags origin "refs/tags/archive/*"
```

### 6.3 Retrait du worktree `DamLink-ms7` (le premier `status` doit être vide)

```powershell
git -C "C:\Users\Amine\Desktop\DamLink-ms7" status --short
git worktree remove "C:\Users\Amine\Desktop\DamLink-ms7"
git worktree list
```

### 6.4 Suppression locale (`-d`, jamais `-D`)

```powershell
git branch -d "feature/infra-keycloak"
git branch -d "feature/infra-release"
git branch -d "feature/infra-template"
git branch -d "feature/ms4-contrat"
git branch -d "feature/ms4-service"
git branch -d "feature/ms4-securite-evenements"
git branch --unset-upstream "feature/ms7-contrat"
git branch -d "feature/ms7-contrat"
git branch -d "feature/ms7-service"
git branch -d "feature/ms7-securite-docs"
git branch -d "integration/v1"
```

### 6.5 Suppression distante

```powershell
git push origin --delete "feature/infra-release"
git push origin --delete "feature/infra-template"
git push origin --delete "feature/ms4-contrat"
git push origin --delete "feature/ms4-service"
git push origin --delete "feature/ms4-securite-evenements"
git push origin --delete "feature/ms7-contrat"
git push origin --delete "feature/ms7-service"
git push origin --delete "feature/ms7-securite-docs"
git push origin --delete "feature/ms1-donor-service"
git push origin --delete "feature/ms2-contrat"
git push origin --delete "feature/ms2-collection-service"
git push origin --delete "feature/ms5-transfusion-service"
git push origin --delete "laboratoire"
git push origin --delete "integration/v1"
```

### 6.6 Vérification : pour chaque branche, le nom de son tag, puis `0` (aucun commit hors des tags)

```powershell
git tag --list "archive/feature/infra-keycloak" --contains 36e2e98faba38b0616aa7268dfa1e5c66505bc22
git rev-list --count 36e2e98faba38b0616aa7268dfa1e5c66505bc22 --not --tags
git tag --list "archive/feature/infra-release" --contains bb3f0cbcac4c7fa87bf361f6d4dda4ad4e572180
git rev-list --count bb3f0cbcac4c7fa87bf361f6d4dda4ad4e572180 --not --tags
git tag --list "archive/feature/infra-template" --contains 2776612188ae690ae1b5920c4c62766695c145b1
git rev-list --count 2776612188ae690ae1b5920c4c62766695c145b1 --not --tags
git tag --list "archive/feature/ms4-contrat" --contains 37655c2651638463dbd2ff713e7bacfe39aaa626
git rev-list --count 37655c2651638463dbd2ff713e7bacfe39aaa626 --not --tags
git tag --list "archive/feature/ms4-service" --contains 6aa23f06f6094b57f9d6e9dfd86fbf2bb9e4755f
git rev-list --count 6aa23f06f6094b57f9d6e9dfd86fbf2bb9e4755f --not --tags
git tag --list "archive/feature/ms4-securite-evenements" --contains 21234c08776af130f037892b57ce3f1f7a8f2f27
git rev-list --count 21234c08776af130f037892b57ce3f1f7a8f2f27 --not --tags
git tag --list "archive/feature/ms7-contrat" --contains 72577731e8cc9d7c4862ab4a188186360da215b7
git rev-list --count 72577731e8cc9d7c4862ab4a188186360da215b7 --not --tags
git tag --list "archive/feature/ms7-service" --contains 0323ebcbb6536d57de6c4be03cd08d2ef8d1fa5d
git rev-list --count 0323ebcbb6536d57de6c4be03cd08d2ef8d1fa5d --not --tags
git tag --list "archive/feature/ms7-securite-docs" --contains a2587181d498efb3ad9833cea7252c5bb7d30dec
git rev-list --count a2587181d498efb3ad9833cea7252c5bb7d30dec --not --tags
git tag --list "archive/feature/ms1-donor-service" --contains b27e9e3331ec4f844bf3280a3315e04b9a951d34
git rev-list --count b27e9e3331ec4f844bf3280a3315e04b9a951d34 --not --tags
git tag --list "archive/feature/ms2-contrat" --contains 8498afbe5186c06f6865144d122453c3deedb5df
git rev-list --count 8498afbe5186c06f6865144d122453c3deedb5df --not --tags
git tag --list "archive/feature/ms2-collection-service" --contains 5c3fdc6dba3cba3aee5083a4848c0e8673fd2c3a
git rev-list --count 5c3fdc6dba3cba3aee5083a4848c0e8673fd2c3a --not --tags
git tag --list "archive/feature/ms5-transfusion-service" --contains 1c0fee55890e7b85d320bcd895b66a8a90d9d221
git rev-list --count 1c0fee55890e7b85d320bcd895b66a8a90d9d221 --not --tags
git tag --list "archive/laboratoire" --contains 7007b58a2a9dbd64bbc3eaf482531ecff2d83d94
git rev-list --count 7007b58a2a9dbd64bbc3eaf482531ecff2d83d94 --not --tags
git tag --list "archive/integration/v1" --contains 20f4903ce722086643ee2a88a44f9d12826ac2a5
git rev-list --count 20f4903ce722086643ee2a88a44f9d12826ac2a5 --not --tags
git fetch --all --prune
git branch -a
```

## 7. Branches à approuver pour G2

**SUPPRIMABLE (9 locales, 8 distantes)** : `feature/infra-keycloak` (locale seulement), `feature/infra-release`, `feature/infra-template`, `feature/ms4-contrat`, `feature/ms4-service`, `feature/ms4-securite-evenements`, `feature/ms7-contrat`, `feature/ms7-service`, `feature/ms7-securite-docs` (et le worktree `DamLink-ms7`).

**FUSIONNÉES AU LOT C, À ARCHIVER PUIS SUPPRIMER (5 distantes)** : `feature/ms1-donor-service`, `feature/ms2-contrat`, `feature/ms2-collection-service`, `feature/ms5-transfusion-service`, `laboratoire`.

**BRANCHE DE PUBLICATION, À ARCHIVER PUIS SUPPRIMER (1 locale, 1 distante)** : `integration/v1`.

**À CONSERVER** : `main`, `develop`.

## 8. Validation du lot

- Aucun code modifié. Non-régression relancée le 19/12 (`clean test`) : MS4 **247 tests, 0 échec** (209 + 38 cas `@Nested`), MS7 **87 tests, 0 échec**.
- `Desktop\DamLink` et `Desktop\DamLink-ms7` : branches, hachés, tags et fichiers inchangés après l'analyse.
