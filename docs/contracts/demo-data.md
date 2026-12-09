# Données de démonstration DamLink

> **Statut : brouillon**
> But : aligner les identifiants de démonstration entre services (guide §8). Chaque `DataInitializer` (profil `dev`, insertion seulement si la table est vide) respecte ce fichier.
> Chaque service déclare ici les données de démo qu'il crée et les codes qu'il utilise.

## 1. Utilisateurs Keycloak ↔ rôle ↔ identifiant métier

Créés par `keycloak/setup-realm.cmd` (e-mail `<utilisateur>@damlink.local`). Les autres utilisateurs n'ont pas de claim `hospital_id`.

| Utilisateur Keycloak | Rôle de realm | Identifiant métier | Remarque |
|---|---|---|---|
| `donor1` | `DONOR` | donneur 1 (MS1) | |
| `donor2` | `DONOR` | donneur 2 (MS1) | voit l'alerte de la démonstration finale (guide §19.3) |
| `agent1` | `COLLECTION_AGENT` | — | |
| `lab1` | `LAB_TECHNICIAN` | — | |
| `stock1` | `STOCK_MANAGER` | centre de stockage 1 (MS4) | |
| `hospital1` | `HOSPITAL` | hôpital 1 (MS5) | attribut Keycloak `hospitalId=1` → claim `hospital_id` (nombre) |
| `hospital2` | `HOSPITAL` | hôpital 2 (MS5) | attribut Keycloak `hospitalId=2` → claim `hospital_id` (nombre) |
| `quality1` | `QUALITY_AGENT` | — | |
| `admin1` | `ADMIN` | — | |

## 2. Données de référence

| Donnée | Identifiant | Libellé | Service propriétaire |
|---|---|---|---|
| Centre de stockage | 1 | Centre régional de transfusion sanguine de Tunis | MS4 `stock-service` |
| Hôpital | 1 | CHU démo Tunis | MS5 `transfusion-service` |
| Hôpital | 2 | Hôpital démo Sfax | MS5 `transfusion-service` |

Les autres services (sites, campagnes, donneurs, positions…) complètent ce tableau pendant leur phase 0.

## 3. Conventions de codes

| Objet | Format | Exemple | Service |
|---|---|---|---|
| Poche / unité | `DL-AAAA-NNNNNN` (année, 6 chiffres) | `DL-2026-000001` | MS2 (création), repris par MS3, MS4, MS5 |
| Réclamation | `REC-AAAA-NNNN` (année, 4 chiffres) | `REC-2026-0001` | MS6 `quality-service` |
| _autres codes_ | à déclarer ici par leur service | | |

## 4. Lien avec Keycloak

Le claim `sub` (UUID de l'utilisateur) est généré par Keycloak au moment de la création de l'utilisateur : il **change d'un poste à l'autre** dès que le realm est recréé par `keycloak/setup-realm.cmd`. On ne peut donc pas l'écrire en dur dans les données de démonstration.

**Proposition à valider en équipe** :

- les données de démonstration sont rattachées à l'utilisateur par son `preferred_username` (`donor1`, `hospital1`…), stocké dans l'entité ;
- au premier appel `/me` (ou au premier appel authentifié qui en a besoin), le service retrouve la donnée par `preferred_username`, enregistre le `sub` du jeton dans `keycloakUserId`, puis travaille ensuite par `sub` (guide §8) ;
- les hôpitaux restent identifiés par le claim `hospital_id`, stable puisqu'il vient d'un attribut fixé par le script.

Cette décision conditionne MS1 (donneurs), MS4 (centre de `stock1`) et MS5 (hôpitaux) : à confirmer avant leur phase 0.

## 5. Mots de passe

Aucun mot de passe ici : voir [keycloak/README.md](../../keycloak/README.md) (section « Utilisateurs de démonstration », « démo uniquement »).

## 6. Historique des versions

| Date | Version | Auteur | Changement |
|---|---|---|---|
| 2026-12-09 | 0.1 | Amin | création (I-0) |
| 2026-12-09 | 0.2 | Amin | I-3 : realm scripté, claim `hospital_id` numérique, lien vers le README Keycloak |
