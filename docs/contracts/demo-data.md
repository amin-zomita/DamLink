# Données de démonstration DamLink

> **Statut : validé**
> Version : 1.1 — 2026-12-19
> But : aligner les identifiants de démonstration entre services (guide §8). Chaque `DataInitializer` n'insère que si sa table est vide. Il est actif en profil `dev` (profil par défaut) dans MS3, MS4 et MS7, et dans tout profil sauf `test` dans MS1 et MS5. **MS2 ne charge aucune donnée** : sites, campagnes et créneaux se créent par l'API.

## 1. Utilisateurs Keycloak ↔ rôle ↔ identifiant métier

Créés par `keycloak/setup-realm.cmd` (e-mail `<utilisateur>@damlink.local`). Les autres utilisateurs n'ont pas de claim `hospital_id`.

| Utilisateur Keycloak | Rôle de realm | Identifiant métier | Remarque |
|---|---|---|---|
| `donor1` | `DONOR` | donneur 1 (MS1) | groupe O_NEG, domicilié près de Tunis : voit l'alerte O_NEG de la démonstration finale (guide §19.3) |
| `donor2` | `DONOR` | donneur 2 (MS1) | groupe A_POS : ne voit **pas** l'alerte O_NEG (contre-exemple) |
| `agent1` | `COLLECTION_AGENT` | — | |
| `lab1` | `LAB_TECHNICIAN` | — | |
| `stock1` | `STOCK_MANAGER` | centre de stockage 1 (MS4) | |
| `hospital1` | `HOSPITAL` | hôpital 1 (MS5) | attribut Keycloak `hospitalId=1` → claim `hospital_id` (nombre) |
| `hospital2` | `HOSPITAL` | hôpital 2 (MS5) | attribut Keycloak `hospitalId=2` → claim `hospital_id` (nombre) |
| `quality1` | `QUALITY_AGENT` | — | trace MS5 (`GET /transfusions/units/{code}/trace`) et `GET /appointments/{id}` de MS2 |
| `admin1` | `ADMIN` | — | |

## 2. Données de référence

| Donnée | Identifiant | Libellé | Service propriétaire |
|---|---|---|---|
| Centre de stockage | 1 | CNTS Tunis — code `CNTS-TUNIS`, Tunis (36.8065, 10.1815) | MS4 `stock-service` |
| Centre de stockage | 2 | CRTS Sfax — code `CRTS-SFAX`, Sfax (34.7406, 10.7603) | MS4 `stock-service` |
| Unités de stock | `DL-2026-900001` à `DL-2026-900039` | 39 unités au centre 1 ; `DL-2026-900003` (O_POS) délivrée à l'hôpital 1 ([stock-service.md](stock-service.md) §10) | MS4 `stock-service` |
| Commande | 1 | hôpital 1, O_POS, 1 `RED_CELLS`, `DELIVERED`, unité `DL-2026-900003` | MS4 `stock-service` |
| Hôpital | 1 | CHU démo Tunis, Tunis, actif | MS5 `transfusion-service` |
| Hôpital | 2 | Hôpital démo Sfax, Sfax, actif | MS5 `transfusion-service` |
| Donneur | 1 | `donor1`, O_NEG, Tunis (36.8335, 10.1815), éligible | MS1 `donor-service`, copie dans MS7 |
| Donneur | 2 | `donor2`, A_POS, Tunis (36.8065, 10.2488), ajourné | MS1 `donor-service`, copie dans MS7 |
| Donneur de test | 9001 | sans compte, O_NEG, Sfax (34.7406, 10.7603), éligible : hors rayon de Tunis | MS7 `geo-service` seulement |
| Donneur de test | 9002 | sans compte, O_NEG, Tunis (36.8200, 10.1700), non éligible | MS7 `geo-service` seulement |

MS5 ne charge que les hôpitaux : ni patient, ni transfusion.

Les positions des donneurs sont identiques dans MS1 et MS7 ([geo-service.md](geo-service.md) §10).

`donor2` est ajourné dans MS1 (fin 14 jours après le premier démarrage) et non éligible dans MS7 (`nextEligibleDate` = premier démarrage + 15 jours). Les données de démonstration ne publient rien. E-mails de MS1 : `<utilisateur>@damlink.local`, comme dans Keycloak.

Réinitialiser la base de MS1 et la table `donor_locations` de MS7 **ensemble** : sinon MS1 réattribue des identifiants que MS7 associe encore aux anciens donneurs.

## 3. Conventions de codes

| Objet | Format | Exemple | Service |
|---|---|---|---|
| Poche / unité | `DL-AAAA-NNNNNN` (année, 6 chiffres) | `DL-2026-000001` | MS2 (création, [collection-service.md](collection-service.md) §2.2), repris par MS3, MS4, MS5 ; plages ci-dessous |
| Centre de stockage | `<ORGANISME>-<VILLE>` | `CNTS-TUNIS` | MS4 |

Plages de numéros des codes de poche :

| Numéros | Usage |
|---|---|
| `000001`–`000999` | réservés : analyses de démo de MS3 (`000001` à `000004`) et exemples des contrats |
| `001000`–`899999` | codes générés par MS2, sans remise à zéro annuelle (décision confirmée par Amin le 14/12/2026) |
| `900000`–`999999` | jamais générés par MS2 ; `9000xx` = unités de démo de MS4 (contrat stock-service §10) |

Analyses de démo de MS3 (`collectedAt` = premier démarrage − 2 jours, pour que la péremption reste valable le jour de la démonstration) :

| Code | Don | Donneur | Groupe | État |
|---|---|---|---|---|
| `DL-2026-000001` | 1 | 1 | O_NEG | `PENDING`, sans résultats |
| `DL-2026-000002` | 2 | 2 | A_POS | `PENDING`, résultats négatifs saisis, prête à être décidée |
| `DL-2026-000003` | 3 | 3 | B_POS | `QUALIFIED` |
| `DL-2026-000004` | 4 | 4 | AB_NEG | `REJECTED` (test VHB positif, catégorie `MEDICAL`) |

**Attention, `donationId` ambigus** : ces analyses portent les dons 1 à 4, qui n'existent pas dans MS2 au premier démarrage. Les quatre premiers dons réels de MS2 reçoivent les mêmes identifiants. En démonstration, suivre une poche par son **`bagCode`**, jamais par son `donationId`. De même, les donneurs 3 et 4 n'existent pas dans MS1 au premier démarrage.

Réinitialiser les bases de MS2, MS3, MS4 et MS5 **ensemble** (script [remise-a-zero.ps1](../demo/remise-a-zero.ps1), avec MS1 et MS7, [DEMO-FINALE.md](../DEMO-FINALE.md) §5) :

- si seule celle de MS2 est réinitialisée, la numérotation repart à `001000` et MS3 ignore les codes qu'il connaît déjà (WARN dans le journal) ;
- si celle de MS4 l'est sans MS5, MS5 refuse en 409 `UNIT_ALREADY_TRANSFUSED` les unités de démo déjà transfusées.

## 4. Lien avec Keycloak

Le claim `sub` (UUID de l'utilisateur) est généré par Keycloak au moment de la création de l'utilisateur : il **change d'un poste à l'autre** dès que le realm est recréé par `keycloak/setup-realm.cmd`. On ne peut donc pas l'écrire en dur dans les données de démonstration.

**Décision (13/12/2026, Amin, lot B1)** :

- les données de démonstration sont rattachées à l'utilisateur par son `preferred_username` (`donor1`, `hospital1`…), stocké dans l'entité ;
- au premier appel `/me` (ou au premier appel authentifié qui en a besoin), le service retrouve la donnée par `preferred_username`, enregistre le `sub` du jeton dans `keycloakUserId`, puis travaille ensuite par `sub` (guide §8) ;
- les hôpitaux restent identifiés par le claim `hospital_id`, stable puisqu'il vient d'un attribut fixé par le script.

Appliqué dans MS1 (lot B1) : `donor1` → donneur 1 et `donor2` → donneur 2 par `keycloakUsername` ; le `sub` est enregistré au premier appel authentifié, puis un `sub` différent donne 409 `DONOR_IDENTITY_MISMATCH` (après recréation du realm, réinitialiser la base H2 de démo de MS1). MS2 obtient le `donorId` via MS1 (`/donors/me/eligibility`). Les hôpitaux restent identifiés par `hospital_id`.

## 5. Mots de passe

Aucun mot de passe ici : voir [keycloak/README.md](../../keycloak/README.md) (section « Utilisateurs de démonstration », « démo uniquement »).

## 6. Historique des versions

| Date | Version | Auteur | Changement |
|---|---|---|---|
| 2026-12-09 | 0.1 | Amin | création (I-0) |
| 2026-12-09 | 0.2 | Amin | I-3 : realm scripté, claim `hospital_id` numérique, lien vers le README Keycloak |
| 2026-12-09 | 0.3 | Amin | S-0 MS4 : centres 1 « CNTS Tunis » et 2 « CRTS Sfax » avec coordonnées ; l'alerte O_NEG de la démo est vue par `donor1` (O_NEG, près de Tunis), pas par `donor2` (A_POS) |
| 2026-12-13 | 0.4 | Amin | B1 : rattachement par `preferred_username` validé et appliqué dans MS1 |
| 2026-12-14 | 0.5 | Amin | 14/12, lot B5 : plages de numéros des codes de poche, analyses de démo de MS3, réinitialisation conjointe de MS2, MS3 et MS4 |
| 2026-12-14 | 0.6 | Amin | 14/12, lot B4 : donneurs 1 et 2 avec position (§2), écart d'éligibilité de `donor2`, réinitialisation conjointe de MS1 et MS7, plage des codes de poche confirmée |
| 2026-12-18 | 0.7 | Amin | lot B7a : `donor2` non éligible dans MS7 comme dans MS1, e-mails de MS1 en `@damlink.local` |
| 2026-12-18 | 1.0 | Amin | lot B7b : statut validé ; code de réclamation `REC-AAAA-NNNN` retiré avec MS6 `quality-service`, `QUALITY_AGENT` et `quality1` conservés ; données alignées sur les `DataInitializer` (unités et commande de MS4, donneurs de test de MS7, MS2 sans données) ; `donationId` 1 à 4 ambigus signalés ; MS5 ajouté à la réinitialisation conjointe |
| 2026-12-19 | 1.1 | Amin | lot B8 : données recréées et contrôlées une à une (aucun écart) ; réinitialisation conjointe par `docs/demo/remise-a-zero.ps1` |
