# Lot G2 : exécution du nettoyage Git

> Exécuté le 21/12/2026 depuis `C:\Users\Amine\Desktop\DamLink-Platform` (remote `amin-zomita/DamLink`), avec l'approbation écrite d'Amin. Liste approuvée : [RAPPORT-BRANCHES.md](RAPPORT-BRANCHES.md) §7, plus `integration/v1` et `docs/lot-c-valide`.

## 1. État des lieux (G2.1, avant toute suppression)

- `git fetch --all --prune --tags` : `develop` local = `origin/develop` = `83a2046`. `origin/main` = `456a876`.
- Tags présents : `infra-v1` (`5e71f87`) et `v1.0` (`456a876`). Aucun tag `archive/*`.
- Ce clone ne contient que deux branches locales : `develop` et `docs/lot-c-valide`. `git worktree list` n'y montre que le dossier principal.
- Le worktree `Desktop\DamLink-ms7` et les autres branches locales appartiennent à l'ancien dépôt `Desktop\DamLink`.

Contrôle « contenue » : `git merge-base --is-ancestor <sha> origin/develop`, puis `origin/main`.

| Branche | SHA | Distante | Locale (ce clone) | Dans `develop` | Dans `main` | Tag d'archive |
|---|---|---|---|---|---|---|
| `feature/infra-keycloak` | `36e2e98` | non (déjà supprimée) | non | oui | oui | `archive/feature/infra-keycloak` |
| `feature/infra-release` | `bb3f0cb` | oui | non | oui | oui | `archive/feature/infra-release` |
| `feature/infra-template` | `2776612` | oui | non | oui | oui | `archive/feature/infra-template` |
| `feature/ms1-donor-service` | `b27e9e3` | oui | non | oui | oui | `archive/feature/ms1-donor-service` |
| `feature/ms2-contrat` | `8498afb` | oui | non | oui | oui | `archive/feature/ms2-contrat` |
| `feature/ms2-collection-service` | `5c3fdc6` | oui | non | oui | oui | `archive/feature/ms2-collection-service` |
| `feature/ms4-contrat` | `37655c2` | oui | non | oui | oui | `archive/feature/ms4-contrat` |
| `feature/ms4-service` | `6aa23f0` | oui | non | oui | oui | `archive/feature/ms4-service` |
| `feature/ms4-securite-evenements` | `21234c0` | oui | non | oui | oui | `archive/feature/ms4-securite-evenements` |
| `feature/ms5-transfusion-service` | `1c0fee5` | oui | non | oui | oui | `archive/feature/ms5-transfusion-service` |
| `feature/ms7-contrat` | `b6f7d43` (distante), `7257773` (locale de `Desktop\DamLink`) | oui | non | oui | oui | `archive/feature/ms7-contrat` sur `7257773`, qui contient `b6f7d43` |
| `feature/ms7-service` | `0323ebc` | oui | non | oui | oui | `archive/feature/ms7-service` |
| `feature/ms7-securite-docs` | `a258718` | oui | non | oui | oui | `archive/feature/ms7-securite-docs` |
| `laboratoire` | `7007b58` | oui | non | oui | oui | `archive/laboratoire` |
| `integration/v1` | `20f4903` | oui | non | oui | oui | `archive/integration/v1` |
| `docs/lot-c-valide` | `6f682e9` | oui | oui | oui | non (attendu : entre dans `main` avec la v1.0.1) | `archive/docs/lot-c-valide` |

**Les 16 branches sont contenues dans `develop`.**

## 2. Archivage (G2.2)

Les 16 tags ont été créés, poussés et contrôlés **avant** toute suppression. Commandes et résultats :

```text
$ git tag archive/feature/infra-keycloak 36e2e98faba38b0616aa7268dfa1e5c66505bc22
$ git tag archive/feature/infra-release bb3f0cbcac4c7fa87bf361f6d4dda4ad4e572180
$ git tag archive/feature/infra-template 2776612188ae690ae1b5920c4c62766695c145b1
$ git tag archive/feature/ms1-donor-service b27e9e3331ec4f844bf3280a3315e04b9a951d34
$ git tag archive/feature/ms2-contrat 8498afbe5186c06f6865144d122453c3deedb5df
$ git tag archive/feature/ms2-collection-service 5c3fdc6dba3cba3aee5083a4848c0e8673fd2c3a
$ git tag archive/feature/ms4-contrat 37655c2651638463dbd2ff713e7bacfe39aaa626
$ git tag archive/feature/ms4-service 6aa23f06f6094b57f9d6e9dfd86fbf2bb9e4755f
$ git tag archive/feature/ms4-securite-evenements 21234c08776af130f037892b57ce3f1f7a8f2f27
$ git tag archive/feature/ms5-transfusion-service 1c0fee55890e7b85d320bcd895b66a8a90d9d221
$ git tag archive/feature/ms7-contrat 72577731e8cc9d7c4862ab4a188186360da215b7
$ git tag archive/feature/ms7-service 0323ebcbb6536d57de6c4be03cd08d2ef8d1fa5d
$ git tag archive/feature/ms7-securite-docs a2587181d498efb3ad9833cea7252c5bb7d30dec
$ git tag archive/laboratoire 7007b58a2a9dbd64bbc3eaf482531ecff2d83d94
$ git tag archive/integration/v1 20f4903ce722086643ee2a88a44f9d12826ac2a5
$ git tag archive/docs/lot-c-valide 6f682e96f2fab82017885f6ef2ba8787a6b7e2ca
$ git push origin refs/tags/archive/feature/infra-keycloak refs/tags/archive/feature/infra-release refs/tags/archive/feature/infra-template refs/tags/archive/feature/ms1-donor-service refs/tags/archive/feature/ms2-contrat refs/tags/archive/feature/ms2-collection-service refs/tags/archive/feature/ms4-contrat refs/tags/archive/feature/ms4-service refs/tags/archive/feature/ms4-securite-evenements refs/tags/archive/feature/ms5-transfusion-service refs/tags/archive/feature/ms7-contrat refs/tags/archive/feature/ms7-service refs/tags/archive/feature/ms7-securite-docs refs/tags/archive/laboratoire refs/tags/archive/integration/v1 refs/tags/archive/docs/lot-c-valide
To https://github.com/amin-zomita/DamLink.git
 * [new tag]         archive/feature/infra-keycloak -> archive/feature/infra-keycloak
 * [new tag]         archive/feature/infra-release -> archive/feature/infra-release
 * [new tag]         archive/feature/infra-template -> archive/feature/infra-template
 * [new tag]         archive/feature/ms1-donor-service -> archive/feature/ms1-donor-service
 * [new tag]         archive/feature/ms2-contrat -> archive/feature/ms2-contrat
 * [new tag]         archive/feature/ms2-collection-service -> archive/feature/ms2-collection-service
 * [new tag]         archive/feature/ms4-contrat -> archive/feature/ms4-contrat
 * [new tag]         archive/feature/ms4-service -> archive/feature/ms4-service
 * [new tag]         archive/feature/ms4-securite-evenements -> archive/feature/ms4-securite-evenements
 * [new tag]         archive/feature/ms5-transfusion-service -> archive/feature/ms5-transfusion-service
 * [new tag]         archive/feature/ms7-contrat -> archive/feature/ms7-contrat
 * [new tag]         archive/feature/ms7-service -> archive/feature/ms7-service
 * [new tag]         archive/feature/ms7-securite-docs -> archive/feature/ms7-securite-docs
 * [new tag]         archive/laboratoire -> archive/laboratoire
 * [new tag]         archive/integration/v1 -> archive/integration/v1
 * [new tag]         archive/docs/lot-c-valide -> archive/docs/lot-c-valide
$ git ls-remote --tags origin
6f682e96f2fab82017885f6ef2ba8787a6b7e2ca	refs/tags/archive/docs/lot-c-valide
36e2e98faba38b0616aa7268dfa1e5c66505bc22	refs/tags/archive/feature/infra-keycloak
bb3f0cbcac4c7fa87bf361f6d4dda4ad4e572180	refs/tags/archive/feature/infra-release
2776612188ae690ae1b5920c4c62766695c145b1	refs/tags/archive/feature/infra-template
b27e9e3331ec4f844bf3280a3315e04b9a951d34	refs/tags/archive/feature/ms1-donor-service
5c3fdc6dba3cba3aee5083a4848c0e8673fd2c3a	refs/tags/archive/feature/ms2-collection-service
8498afbe5186c06f6865144d122453c3deedb5df	refs/tags/archive/feature/ms2-contrat
37655c2651638463dbd2ff713e7bacfe39aaa626	refs/tags/archive/feature/ms4-contrat
21234c08776af130f037892b57ce3f1f7a8f2f27	refs/tags/archive/feature/ms4-securite-evenements
6aa23f06f6094b57f9d6e9dfd86fbf2bb9e4755f	refs/tags/archive/feature/ms4-service
1c0fee55890e7b85d320bcd895b66a8a90d9d221	refs/tags/archive/feature/ms5-transfusion-service
72577731e8cc9d7c4862ab4a188186360da215b7	refs/tags/archive/feature/ms7-contrat
a2587181d498efb3ad9833cea7252c5bb7d30dec	refs/tags/archive/feature/ms7-securite-docs
0323ebcbb6536d57de6c4be03cd08d2ef8d1fa5d	refs/tags/archive/feature/ms7-service
20f4903ce722086643ee2a88a44f9d12826ac2a5	refs/tags/archive/integration/v1
7007b58a2a9dbd64bbc3eaf482531ecff2d83d94	refs/tags/archive/laboratoire
365bed29c5f50f2ada034f6f39af42fc5542741a	refs/tags/infra-v1
5e71f8744ca5e1d16ea963dcacb8999387680df8	refs/tags/infra-v1^{}
3104c22e2a16b490755d3d5b801ebca27c7dc733	refs/tags/v1.0
456a876bef8c010e95fae03007caa87bc01037e0	refs/tags/v1.0^{}
$ git ls-remote --heads origin
83a2046487875bae28e6ac7bb1b78b02d0d854fa	refs/heads/develop
6f682e96f2fab82017885f6ef2ba8787a6b7e2ca	refs/heads/docs/lot-c-valide
bb3f0cbcac4c7fa87bf361f6d4dda4ad4e572180	refs/heads/feature/infra-release
2776612188ae690ae1b5920c4c62766695c145b1	refs/heads/feature/infra-template
b27e9e3331ec4f844bf3280a3315e04b9a951d34	refs/heads/feature/ms1-donor-service
5c3fdc6dba3cba3aee5083a4848c0e8673fd2c3a	refs/heads/feature/ms2-collection-service
8498afbe5186c06f6865144d122453c3deedb5df	refs/heads/feature/ms2-contrat
37655c2651638463dbd2ff713e7bacfe39aaa626	refs/heads/feature/ms4-contrat
21234c08776af130f037892b57ce3f1f7a8f2f27	refs/heads/feature/ms4-securite-evenements
6aa23f06f6094b57f9d6e9dfd86fbf2bb9e4755f	refs/heads/feature/ms4-service
1c0fee55890e7b85d320bcd895b66a8a90d9d221	refs/heads/feature/ms5-transfusion-service
b6f7d4349463b87eea5d8ad812dd4ec55343a330	refs/heads/feature/ms7-contrat
a2587181d498efb3ad9833cea7252c5bb7d30dec	refs/heads/feature/ms7-securite-docs
0323ebcbb6536d57de6c4be03cd08d2ef8d1fa5d	refs/heads/feature/ms7-service
20f4903ce722086643ee2a88a44f9d12826ac2a5	refs/heads/integration/v1
7007b58a2a9dbd64bbc3eaf482531ecff2d83d94	refs/heads/laboratoire
456a876bef8c010e95fae03007caa87bc01037e0	refs/heads/main
```

Chaque tag distant pointe sur le SHA prévu au §1.

## 3. Suppression des branches (G2.2)

```text
$ git push origin --delete feature/infra-release feature/infra-template feature/ms1-donor-service feature/ms2-contrat feature/ms2-collection-service feature/ms4-contrat feature/ms4-service feature/ms4-securite-evenements feature/ms5-transfusion-service feature/ms7-contrat feature/ms7-service feature/ms7-securite-docs laboratoire integration/v1 docs/lot-c-valide
To https://github.com/amin-zomita/DamLink.git
 - [deleted]         docs/lot-c-valide
 - [deleted]         feature/infra-release
 - [deleted]         feature/infra-template
 - [deleted]         feature/ms1-donor-service
 - [deleted]         feature/ms2-collection-service
 - [deleted]         feature/ms2-contrat
 - [deleted]         feature/ms4-contrat
 - [deleted]         feature/ms4-securite-evenements
 - [deleted]         feature/ms4-service
 - [deleted]         feature/ms5-transfusion-service
 - [deleted]         feature/ms7-contrat
 - [deleted]         feature/ms7-securite-docs
 - [deleted]         feature/ms7-service
 - [deleted]         integration/v1
 - [deleted]         laboratoire
$ git branch -D docs/lot-c-valide
Deleted branch docs/lot-c-valide (was 6f682e9).
$ git fetch --prune origin
$ git ls-remote --heads origin
83a2046487875bae28e6ac7bb1b78b02d0d854fa	refs/heads/develop
456a876bef8c010e95fae03007caa87bc01037e0	refs/heads/main
$ git branch -a
* develop
  remotes/origin/HEAD -> origin/develop
  remotes/origin/develop
  remotes/origin/main
```

15 branches distantes et 1 branche locale supprimées. `feature/infra-keycloak` n’existait plus à distance : elle est seulement archivée.

## 4. Worktree `DamLink-ms7` (G2.2)

Commandes lancées sur `Desktop\DamLink`, qui possède le worktree. Aucun changement non commité ; `--force` non utilisé. Le `keycloak/secrets.local.txt` (ignoré par Git) du worktree était identique à celui de ce dépôt.

```text
$ git -C C:/Users/Amine/Desktop/DamLink worktree list
C:/Users/Amine/Desktop/DamLink     20f4903 [integration/v1]
C:/Users/Amine/Desktop/DamLink-ms7 a258718 [feature/ms7-securite-docs]
$ git -C C:/Users/Amine/Desktop/DamLink-ms7 status --short
$ git -C C:/Users/Amine/Desktop/DamLink worktree remove C:/Users/Amine/Desktop/DamLink-ms7
$ echo 'code retour : 0'
code retour : 0
$ git -C C:/Users/Amine/Desktop/DamLink worktree list
C:/Users/Amine/Desktop/DamLink 20f4903 [integration/v1]
$ ls -A C:/Users/Amine/Desktop/DamLink-ms7
ls: cannot access 'C:/Users/Amine/Desktop/DamLink-ms7': No such file or directory
$ git -C C:/Users/Amine/Desktop/DamLink worktree prune -v
(rien à nettoyer, code retour 0)
```

**Non fait** : les 9 branches locales du §7 et `integration/v1` restent dans l’ancien dépôt `Desktop\DamLink`, en lecture seule. Elles disparaîtront avec ce dossier, qu’Amin archive lui-même ; leurs commits sont tous archivés sur GitHub.

## 5. Justification des 16 tags d'archive

Chaque tag correspond à une branche approuvée par Amin : une ligne du §7 de [RAPPORT-BRANCHES.md](RAPPORT-BRANCHES.md), ou une branche ajoutée par son approbation écrite du 21/12.

| # | Tag | Branche | Approbation |
|---|---|---|---|
| 1 | `archive/feature/infra-keycloak` | `feature/infra-keycloak` | §7, SUPPRIMABLE (locale seulement) |
| 2 | `archive/feature/infra-release` | `feature/infra-release` | §7, SUPPRIMABLE |
| 3 | `archive/feature/infra-template` | `feature/infra-template` | §7, SUPPRIMABLE |
| 4 | `archive/feature/ms4-contrat` | `feature/ms4-contrat` | §7, SUPPRIMABLE |
| 5 | `archive/feature/ms4-service` | `feature/ms4-service` | §7, SUPPRIMABLE |
| 6 | `archive/feature/ms4-securite-evenements` | `feature/ms4-securite-evenements` | §7, SUPPRIMABLE |
| 7 | `archive/feature/ms7-contrat` | `feature/ms7-contrat` | §7, SUPPRIMABLE |
| 8 | `archive/feature/ms7-service` | `feature/ms7-service` | §7, SUPPRIMABLE |
| 9 | `archive/feature/ms7-securite-docs` | `feature/ms7-securite-docs` | §7, SUPPRIMABLE (et le worktree `DamLink-ms7`) |
| 10 | `archive/feature/ms1-donor-service` | `feature/ms1-donor-service` | §7, FUSIONNÉES AU LOT C |
| 11 | `archive/feature/ms2-contrat` | `feature/ms2-contrat` | §7, FUSIONNÉES AU LOT C |
| 12 | `archive/feature/ms2-collection-service` | `feature/ms2-collection-service` | §7, FUSIONNÉES AU LOT C |
| 13 | `archive/feature/ms5-transfusion-service` | `feature/ms5-transfusion-service` | §7, FUSIONNÉES AU LOT C |
| 14 | `archive/laboratoire` | `laboratoire` | §7, FUSIONNÉES AU LOT C |
| 15 | `archive/integration/v1` | `integration/v1` | §7, BRANCHE DE PUBLICATION ; citée aussi dans l'approbation du 21/12 |
| 16 | `archive/docs/lot-c-valide` | `docs/lot-c-valide` | approbation du 21/12 (hors §7) |

**Aucune branche hors de ce périmètre n'a été archivée ni supprimée.** Total : 9 + 5 + 1 + 1 = 16.

## 6. Tests et état d'exécution

- `mvnw clean test` sur `83a2046`, Java 17.0.18, dans un clone jetable : **921 tests, 0 échec**, 10 builds réussis sur 10 (Eureka 1, Config 2, Gateway 43, modèle 24, MS1 188, MS2 137, MS3 110, MS4 247, MS5 82, MS7 87).
- 21/12/2026, 18:59 : **8 applications UP** dans Eureka ; `/actuator/health` 200 `UP` sur les ports 8761, 8888, 8090, 8081, 8082, 8083, 8084, 8085 et 8087 ; 401 sans jeton via la Gateway sur `/donors/me`, `/units` et `/geo/donors/nearby` ; toutes les JVM en Temurin 17.0.18.
- Keycloak ne répondait pas à ce moment-là : aucun appel avec jeton n'a été rejoué.
- MySQL : aucune requête `damlink_*` en cours, aucun fichier `#sql-*.ibd`, `CHECK TABLE` OK sur `blood_unit` et `order_line`.
