# Keycloak — realm `damlink`

Responsable : Amin (coordinateur infra) · Port : **8089** · Realm : `damlink` · Version : Keycloak 26.8.2

Le realm est entièrement **scripté** et **rejouable** : `setup-realm.cmd` peut être relancé autant de fois que nécessaire (aucune erreur, aucun doublon). Il ne modifie que le realm `damlink` ; les autres realms de l'installation (ateliers) ne sont pas touchés.

## Prérequis
- Keycloak 26 installé dans `C:\tools\keycloak-26.8.2` (sinon, modifier `KC_HOME` en tête des deux scripts).
- Java 17 (suffisant pour Keycloak 26.8.2).
- Compte administrateur local `admin` / `admin` : c'est le compte du Keycloak du **poste de développement**, créé au tout premier démarrage, pas un secret du projet.

## Ordre
```bat
keycloak\start-keycloak.cmd     :: laisse la fenêtre ouverte (start-dev, port 8089)
keycloak\setup-realm.cmd        :: dans une autre fenêtre, au premier lancement ou après une modification
```
Console d'administration : http://localhost:8089/admin → realm `damlink`.

## Ce que crée `setup-realm.cmd`

| Élément | Détail |
|---|---|
| Realm `damlink` | `enabled=true`, `accessTokenLifespan=900` (voir « Durée des jetons ») |
| 7 rôles de realm | `DONOR`, `COLLECTION_AGENT`, `LAB_TECHNICIAN`, `STOCK_MANAGER`, `HOSPITAL`, `QUALITY_AGENT`, `ADMIN` |
| User Profile | [`user-profile.json`](user-profile.json) : profil par défaut de Keycloak 26 (`username`, `email`, `firstName`, `lastName`) + attribut **`hospitalId`** (affiché « Hôpital », entier ≥ 1, lecture admin et utilisateur, écriture admin seulement) |
| Client scope `damlink-claims` | [`damlink-claims-scope.json`](damlink-claims-scope.json) (openid-connect, `include.in.token.scope=false`) avec le mapper [`hospital-id-mapper.json`](hospital-id-mapper.json) : attribut `hospitalId` → claim **`hospital_id`** de type `long` (jeton d'accès, jeton d'identité, userinfo). Ajouté aux scopes par défaut du realm **et** des trois clients |
| Client `damlink-web` | [`clients/damlink-web.json`](clients/damlink-web.json) : public, Standard flow + PKCE S256, redirection `http://localhost:4200/*`, origine `http://localhost:4200`, déconnexion vers `http://localhost:4200/*` |
| Client `damlink-postman` | [`clients/damlink-postman.json`](clients/damlink-postman.json) : confidentiel, Direct access grants seulement (**développement uniquement**) |
| Client `damlink-gateway` | [`clients/damlink-gateway.json`](clients/damlink-gateway.json) : confidentiel, Service accounts seulement (tests Client Credentials) |
| 9 utilisateurs | voir ci-dessous |
| `secrets.local.txt` | secrets de `damlink-postman` et `damlink-gateway` (voir « Secrets ») |

Le compte de service de `damlink-gateway` ne reçoit **aucun rôle de realm DamLink** : son jeton ne porte que les rôles par défaut (`default-roles-damlink`, `offline_access`, `uma_authorization`). Il sert à tester le Client Credentials : **un tel jeton passe la Gateway mais doit donner 403 sur tout endpoint métier** des services (aucun `@PreAuthorize` ne l'accepte).

## Utilisateurs de démonstration

> **Mot de passe : `damlink123` pour tous — DÉMO UNIQUEMENT, jamais en production.** Mot de passe non temporaire, aucune action requise (sinon le password grant répond « Account is not fully set up »).

| Utilisateur | Rôle de realm | `hospitalId` → claim `hospital_id` | Prénom Nom | E-mail |
|---|---|---|---|---|
| `donor1` | `DONOR` | — | Donneur Un | donor1@damlink.local |
| `donor2` | `DONOR` | — | Donneur Deux | donor2@damlink.local |
| `agent1` | `COLLECTION_AGENT` | — | Agent Collecte | agent1@damlink.local |
| `lab1` | `LAB_TECHNICIAN` | — | Technicien Laboratoire | lab1@damlink.local |
| `stock1` | `STOCK_MANAGER` | — | Gestionnaire Stock | stock1@damlink.local |
| `hospital1` | `HOSPITAL` | `1` | Hopital Un | hospital1@damlink.local |
| `hospital2` | `HOSPITAL` | `2` | Hopital Deux | hospital2@damlink.local |
| `quality1` | `QUALITY_AGENT` | — | Agent Qualite | quality1@damlink.local |
| `admin1` | `ADMIN` | — | Admin DamLink | admin1@damlink.local |

Les noms sont sans accents (le script `.cmd` reste en ASCII). Correspondance avec les données métier : [`docs/contracts/demo-data.md`](../docs/contracts/demo-data.md).

## Secrets
`setup-realm.cmd` lit les secrets générés par Keycloak et les écrit dans **`keycloak\secrets.local.txt`** (format `clé=valeur`, réécrit à chaque exécution, **ignoré par git**) :
```
token_endpoint=http://localhost:8089/realms/damlink/protocol/openid-connect/token
damlink-postman.client_secret=...
damlink-gateway.client_secret=...
```
Ils changent d'un poste à l'autre : chacun lance le script chez lui. La session d'administration de kcadm est gardée dans `keycloak\target\kcadm.config` (ignoré par git), pas dans `%USERPROFILE%\.keycloak`.

## Durée des jetons
`accessTokenLifespan=900` (15 min) **en développement** : on peut enchaîner les requêtes Postman/curl sans régénérer le jeton à chaque minute. **Pour la démonstration, ramener à 300 s (5 min)** (variable `TOKEN_LIFESPAN` du script, ou console : *Realm settings → Tokens*) : un jeton volé reste utilisable moins longtemps, et le front Angular renouvelle son jeton de lui-même. En cas de 401 inattendu, régénérer le jeton.

## Obtenir un jeton

### PowerShell
```powershell
$s = @{}; Get-Content keycloak\secrets.local.txt | Where-Object { $_ -match '^[^#].*=' } |
  ForEach-Object { $k, $v = $_ -split '=', 2; $s[$k] = $v }
$r = Invoke-RestMethod -Method Post -Uri http://localhost:8089/realms/damlink/protocol/openid-connect/token -Body @{
  grant_type = 'password'; client_id = 'damlink-postman'; client_secret = $s['damlink-postman.client_secret']
  username = 'hospital1'; password = 'damlink123' }
$token = $r.access_token
Invoke-RestMethod http://localhost:8090/api/v1/... -Headers @{ Authorization = "Bearer $token" }
```

### curl.exe
```bat
curl.exe -s http://localhost:8089/realms/damlink/protocol/openid-connect/token ^
  -d grant_type=password -d client_id=damlink-postman ^
  --data-urlencode "client_secret=<secret de secrets.local.txt>" ^
  --data-urlencode username=hospital1 --data-urlencode password=damlink123
```
Un mauvais mot de passe donne **400** `{"error":"invalid_grant","error_description":"Invalid user credentials"}` (Keycloak 26 suit la RFC 6749 §5.2), et non 401.

### Décoder le payload (PowerShell)
Partie 2 du JWT, base64url → base64 (remplacer `-` par `+`, `_` par `/`, compléter avec `=`) :
```powershell
$p = $token.Split('.')[1].Replace('-', '+').Replace('_', '/')
switch ($p.Length % 4) { 2 { $p += '==' } 3 { $p += '=' } }
[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($p)) | ConvertFrom-Json
```
À contrôler : `iss = http://localhost:8089/realms/damlink`, `azp`, `realm_access.roles`, `hospital_id` (nombre, seulement pour `hospital1`/`hospital2`), `exp - iat = 900`. Ne jamais coller un jeton dans un fichier suivi par git.

### Client Credentials (`damlink-gateway`)
```powershell
$r = Invoke-RestMethod -Method Post -Uri http://localhost:8089/realms/damlink/protocol/openid-connect/token -Body @{
  grant_type = 'client_credentials'; client_id = 'damlink-gateway'; client_secret = $s['damlink-gateway.client_secret'] }
```
Jeton valide mais sans rôle métier : la Gateway l'accepte (503 tant que le service visé n'est pas inscrit dans Eureka), puis le service répond **403**.

## Choix techniques
- **Style kcadm rejouable** (repris de l'atelier 6) : chaque objet est d'abord cherché (`get … -q`, `ERRORLEVEL`), puis créé ou mis à jour. Les clients et le mapper sont décrits par des fichiers JSON versionnés et fusionnés (`update -f … -m`) : le secret d'un client existant est conservé.
- **Ajout d'un scope par défaut** : Keycloak répond 409 si le scope est déjà présent ; le script vérifie donc la liste avant le `PUT` (sous-programme `:ensure_default_scope`).
- **User Profile** : méthode retenue = profil déclaré (`user-profile.json` appliqué par `kcadm update users/profile`). Repli non utilisé, à garder en tête si l'application du profil échouait : `unmanagedAttributePolicy=ADMIN_EDIT` dans le profil (attributs non déclarés modifiables par l'administrateur).
- **Attribut multivalué sous cmd** : `-s attributes.hospitalId=[\"1\"]`. Attention, `kcadm get … --fields attributes` affiche `{}` même quand l'attribut existe ; utiliser `kcadm get users/<id>` sans filtre.
- **Rôles de realm** (et non de client) : partagés par tous les services, lus par `KeycloakRealmRoleConverter` (guide §10.2).
