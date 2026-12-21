# DamLink — démonstration finale (10 minutes)

> Scénario du guide §19.3, raconté à partir de la pénurie. Répété en entier le 19/12/2026 : [B8-scenario.txt](verification/integration/B8-scenario.txt).
> L'histoire en une phrase : **un hôpital vide le stock O négatif, le système alerte le bon donneur, son don remonte le stock et la poche finit chez le patient, tracée de bout en bout.**

## 1. Avant l'arrivée du jury (15 min avant)

### Avant de démarrer — MySQL (XAMPP)

**1. Démarrer MySQL avant les services**, puis vérifier qu'aucune requête n'est bloquée :

```powershell
C:\xampp\mysql\bin\mysql.exe -u root -e "SHOW FULL PROCESSLIST;"
```

Attendu : aucune ligne `damlink_*` en état `Query`. Quand les services tournent, des lignes `Sleep` sont normales.

**2. Ordre de démarrage** : Eureka, Config Server, Gateway, puis MS1, MS2, MS3 et MS7, puis `stock-service` (attendre « Started »), et enfin `transfusion-service`. `Demarrer-Tout` ne suit pas cet ordre : après Eureka et Config Server, il lance tous les autres en parallèle, MS4 et MS5 compris, la Gateway en dernier. Pour le respecter, lancer les composants un par un ; sans `-SansAttendre`, `Demarrer` attend l'état `UP` (240 s au plus) avant de rendre la main :

```powershell
. .\docs\demo\terminal-demo.ps1
Demarrer eureka-server
Demarrer config-server
Demarrer gateway-service
Demarrer donor-service
Demarrer collection-service
Demarrer lab-service
Demarrer geo-service
Demarrer stock-service
Demarrer transfusion-service
Etat
```

Si un composant n'est « pas UP après 240 s », s'arrêter là et lire son journal avant de lancer le suivant.

**3. Ordre d'arrêt** : toujours les services **avant** MySQL. Arrêter MySQL proprement, **jamais** en tuant `mysqld.exe` :

```powershell
Arreter-Tout
C:\xampp\mysql\bin\mysqladmin.exe -u root shutdown
```

**4. Dépannage** : MySQL plante ou se fige au démarrage de MS4 ou MS5, et `C:\xampp\mysql\data\mysql_error.log` cite un fichier orphelin `#sql-*.ibd`. Arrêter les services, redémarrer MySQL, puis supprimer et recréer **uniquement** `damlink_stock` et `damlink_transfusion` :

```powershell
C:\xampp\mysql\bin\mysql.exe -u root -e "DROP DATABASE IF EXISTS damlink_stock; DROP DATABASE IF EXISTS damlink_transfusion; CREATE DATABASE damlink_stock; CREATE DATABASE damlink_transfusion;"
```

- **Attention : ces deux bases perdent toutes leurs données, sans sauvegarde.** Ne jamais toucher aux autres bases.
- Les `DataInitializer` de MS4 et MS5 recréent les données de démo au démarrage suivant.
- MS2 et MS3 gardent leurs anciennes données et ne correspondent plus à MS4 et MS5 : avant une démo, faire ensuite la remise à zéro complète (§5).

**5. Java 17** : les configurations Run d'IntelliJ doivent utiliser Java 17. Contrôle : la ligne « Starting … using Java 17 » au début du journal de chaque service.

### 1.1 Prérequis

MySQL (XAMPP, voir ci-dessus), PostgreSQL 17, RabbitMQ et Keycloak (`keycloak\start-keycloak.cmd`) démarrés. Jars construits : dans chaque projet, `.\mvnw.cmd clean package` (à refaire seulement si le code a changé).

Le terminal lit le secret client dans `keycloak\secrets.local.txt` (créé par `keycloak\setup-realm.cmd`, ignoré par git), **en mémoire** : rien n'est affiché. Ne pas relancer `setup-realm.cmd` juste avant la démo.

### 1.2 Ouvrir le terminal et tout démarrer

PowerShell, à la racine du projet. Si les scripts sont bloqués : `Set-ExecutionPolicy -Scope Process Bypass`.

```powershell
. .\docs\demo\terminal-demo.ps1
Demarrer-Tout
Etat
```

Durée : 1 min 30 environ. Attendu : 9 composants `UP`, puis **8 applications UP** dans Eureka (Eureka ne s'inscrit pas lui-même). Neuf fenêtres réduites s'ouvrent : **ne pas les fermer**. Pour démarrer MS4 puis MS5 l'un après l'autre : « Avant de démarrer — MySQL (XAMPP) », point 2, à la place de `Demarrer-Tout`.

### 1.3 Préparer les données

Sur des données **remises à zéro** (§5) :

```powershell
Preparer-Demo
Stock
Files
```

Attendu : `$Creneau` et `$Patient` remplis ; O_NEG `available` **11**, `threshold` 10 ; 10 files avec 1 consommateur, DLQ vides. `Preparer-Demo` crée un site, un créneau et un patient (MS2 et les patients n'ont pas de données de démo). À lancer une seule fois.

### 1.4 Onglets du navigateur

| Onglet | URL | Connexion |
|---|---|---|
| Eureka | http://localhost:8761 | — |
| RabbitMQ | http://localhost:15672/#/queues | `guest` / `guest` (poste local) |
| Keycloak, realm `damlink` | http://localhost:8089/admin | voir [keycloak/README.md](../keycloak/README.md) |
| Swagger MS1 Donneurs | http://localhost:8081/swagger-ui.html | bouton Authorize |
| Swagger MS2 Collectes | http://localhost:8082/swagger-ui.html | |
| Swagger MS3 Laboratoire | http://localhost:8083/swagger-ui.html | |
| Swagger MS4 Stock | http://localhost:8084/swagger-ui.html | |
| Swagger MS5 Transfusion | http://localhost:8085/swagger-ui.html | |
| Swagger MS7 Géo-urgence | http://localhost:8087/swagger-ui.html | |

Tous les appels de la démo passent par la **Gateway** : `http://localhost:8090/api/v1`.

### 1.5 Les fonctions du terminal

| Fonction | Rôle |
|---|---|
| `Code <méthode> <chemin> <utilisateur> [corps]` | appel via la Gateway ; affiche le code HTTP et le JSON. La réponse reste dans `$R`, le code dans `$C`. Utilisateur `-` : sans jeton |
| `Auth <utilisateur>` | ouvre la session Keycloak (fait automatiquement par `Code`, jeton renouvelé seul) |
| `Attendre { condition }` | attend l'effet d'un événement RabbitMQ |
| `Stock`, `Files`, `Etat` | niveau O_NEG ; files et DLQ ; applications Eureka |
| `Demarrer`, `Arreter <composant>` | un composant ; l'arrêt est un Ctrl+C propre |

## 2. Déroulé (10 minutes)

Garder la **même fenêtre** du début à la fin : les variables `$cmd`, `$u1`, `$bag`… servent d'une étape à l'autre.

### 0. Introduction (1 min) — Eureka

> « Six microservices, une base par service, un seul point d'entrée. Ils se trouvent par Eureka, se parlent en direct pour trois questions, et par RabbitMQ pour tout le reste. »

```powershell
Etat
```

### 1. La pénurie (2 min 30)

> « L'hôpital 1 commande deux poches O négatif. MS4 demande d'abord à MS5 si cet hôpital existe et est actif. »

```powershell
Code POST /orders hospital1 @{ bloodGroup='O_NEG'; productType='RED_CELLS'; quantity=2; urgency='URGENT'; centerId=1 }
$cmd = $R.id
```

Attendu : **201**, `status` `PENDING`, `hospitalId` 1 (pris dans le jeton, pas dans la requête).

> « Le gestionnaire réserve. Le système choisit les poches qui périment en premier. »

```powershell
Code PATCH "/orders/$cmd/status" stock1 @{ status='RESERVED' }
$u1 = $R.lines[0].unitCode
Stock
```

Attendu : **200**, `RESERVED`, lignes `DL-2026-900004` et `DL-2026-900005` ; O_NEG **9**, `critical` **True**.

> « Neuf pour un seuil de dix : MS4 publie *stock.level.critical*. MS7 cherche les donneurs compatibles, éligibles, à moins de 10 km. »

```powershell
Attendre { Code GET '/geo/alerts?status=OPEN' stock1 -Bref; @($R.content).Count -ge 1 } -Quoi 'alerte creee'
$alerte = $R.content[0].id
Code GET '/geo/alerts?status=OPEN' stock1
Code GET /geo/alerts/me donor1
Code GET /geo/alerts/me donor2
```

Attendu : une alerte O_NEG `OPEN` ; **donor1** la voit, à **≈ 3 km** ; **donor2** reçoit `[]`.

> « donor2 est A positif : il n'est pas dérangé. »

### 2. Le rendez-vous (1 min)

> « donor1 répond à l'appel. MS2 vérifie son éligibilité auprès de MS1, avec le jeton du donneur. »

```powershell
Code POST /appointments donor1 @{ slotId=$Creneau }
$rdv = $R.id
```

Attendu : **201**, `CONFIRMED`, `donorId` 1.

### 3. Le prélèvement (1 min)

> « Un seul événement, deux services réagissent : le laboratoire ouvre une analyse, et le donneur devient inéligible 56 jours. »

```powershell
Code POST /donations agent1 @{ appointmentId=$rdv; bloodGroup='O_NEG'; volumeMl=450 }
$bag = $R.bagCode
Attendre { Code GET '/analyses?status=PENDING&size=50' lab1 -Bref; $global:analyse = $R.content | Where-Object bagCode -eq $bag; $analyse } -Quoi 'analyse creee par MS3'
Code GET /donors/me/eligibility donor1
Attendre { Code GET '/geo/donors/nearby?lat=36.8065&lon=10.1815&bloodGroup=O_NEG' stock1 -Bref; $C -eq 200 -and @($R | Where-Object donorId -eq 1).Count -eq 0 } -Quoi 'donor1 retire de la recherche'
```

Attendu : **201**, `bagCode` `DL-AAAA-NNNNNN` ; `eligible` **false**, `nextEligibleDate` = aujourd'hui + 56 jours ; donor1 absent de la recherche de MS7.

### 4. Le laboratoire (1 min)

> « Quatre dépistages négatifs : la poche est qualifiée et entre en stock toute seule. »

```powershell
Code PUT "/analyses/$($analyse.id)/results" lab1 @{ hiv='NEGATIVE'; hbv='NEGATIVE'; hcv='NEGATIVE'; syphilis='NEGATIVE'; hemoglobin=14.5; confirmedBloodGroup='O_NEG' } -Bref
Code PATCH "/analyses/$($analyse.id)/decision" lab1 @{ decision='QUALIFIED' } -Bref
Attendre { Code GET "/units/$bag" stock1 -Bref; $C -eq 200 } -Quoi 'poche en stock'
Code GET "/units/$bag" stock1
Stock
```

Attendu : **200**, **200**, unité `AVAILABLE` ; O_NEG **10**, `critical` **False**. Pendant l'attente, un 404 est normal : l'événement n'est pas encore traité.

### 5. La transfusion (1 min)

> « La commande part. L'infirmière enregistre la transfusion : MS5 demande à MS4 si cette poche a bien été livrée à cet hôpital. »

```powershell
Code PATCH "/orders/$cmd/status" stock1 @{ status='DELIVERED' } -Bref
Code POST /transfusions hospital1 @{ patientId=$Patient; unitCode=$u1; nurseName='Infirmiere demo' }
Attendre { Code GET "/units/$u1" stock1 -Bref; $R.status -eq 'TRANSFUSED' } -Quoi 'unite TRANSFUSED'
Code GET "/units/$u1/movements" stock1 -Bref
$R | Format-Table type, fromStatus, toStatus, actor, occurredAt
```

Attendu : **200**, **201**, `TRANSFUSED` ; journal `AVAILABLE` → `RESERVED` → `DELIVERED` → `TRANSFUSED`.

### 6. Sécurité et pannes (2 min)

> « Et si on n'a pas le droit ? »

```powershell
Code GET /units
Code GET /units donor1
Code GET "/orders/$cmd" hospital2
```

Attendu : **401** sans jeton, **403** mauvais rôle, **403** `FORBIDDEN` : la commande appartient à un autre hôpital.

> « Une poche suspecte mise en quarantaine bloque la livraison. »

```powershell
$a = @{ bloodGroup='A_NEG'; productType='RED_CELLS'; quantity=1; urgency='NORMAL'; centerId=1 }
Code POST /orders hospital1 $a -Bref; $q = $R.id
Code PATCH "/orders/$q/status" stock1 @{ status='RESERVED' } -Bref; $uq = $R.lines[0].unitCode
Code PATCH "/units/$uq/status" stock1 @{ status='QUARANTINED'; reason='Poche suspecte' } -Bref
Code PATCH "/orders/$q/status" stock1 @{ status='DELIVERED' }
```

Attendu : 201, 200, 200, puis **409** `UNIT_NOT_DELIVERABLE`.

> « MS5 tombe : MS4 refuse proprement, sans commande non vérifiée. Il revient : tout repart, sans rien redémarrer d'autre. »

```powershell
Arreter transfusion-service
Code POST /orders hospital1 $a
Demarrer transfusion-service
Attendre { Code POST /orders hospital1 $a -Bref; $C -eq 201 } -Secondes 60 -Quoi 'MS4 retrouve MS5'
```

Attendu : **503** `REMOTE_UNAVAILABLE`, puis **201** (un ou deux 503 de plus juste après la relance sont normaux : Eureka n'a pas encore diffusé l'adresse). La relance prend 25 à 35 s : commenter l'onglet Eureka pendant ce temps.

### 7. Conclusion (30 s)

```powershell
Code PATCH "/geo/alerts/$alerte/status" stock1 @{ status='CLOSED'; reason='Stock reconstitue' } -Bref
Code PATCH "/geo/alerts/$alerte/status" stock1 @{ status='CLOSED' } -Bref
Files
```

Attendu : **200**, puis **409** (déjà close) ; DLQ toutes vides.

> « Aucun message perdu, aucune erreur 500. L'alerte est close, le stock est remonté. »

## 3. Plan de secours par étape

| Étape | Si… | Alors |
|---|---|---|
| Toutes | 401 inattendu | `$script:Jetons = @{}` puis rejouer : un nouveau jeton est demandé |
| Toutes | 503 de la Gateway juste après un démarrage | attendre 10 s (inscription dans Eureka), `Etat`, rejouer |
| Toutes | un composant ne répond plus | `Arreter <nom>` puis `Demarrer <nom>` ; journal : `<dossier>\target\run.log` |
| Toutes | la fenêtre PowerShell est fermée | rouvrir, recharger le terminal, puis retrouver les variables : `Code GET '/orders?sort=id,desc' stock1` (`$cmd`), `Code GET '/units?sort=id,desc' stock1` (`$bag`) |
| 1 | 503 à la commande | MS5 est arrêté ou pas encore vu : `Demarrer transfusion-service`, rejouer. C'est l'étape 6 en avance : l'expliquer |
| 1 | 409 `INSUFFICIENT_STOCK`, ou O_NEG ≠ 11 au départ | données déjà utilisées : remise à zéro (§5) |
| 1 | pas d'alerte | une alerte O_NEG est déjà `OPEN`, ou le stock était déjà sous le seuil. `Files` : le message est-il en DLQ ? Sinon montrer `Code GET '/geo/donors/nearby?lat=36.8065&lon=10.1815&bloodGroup=O_NEG' stock1` |
| 2 | 409 `DONOR_NOT_ELIGIBLE` | donor1 a déjà donné : remise à zéro. Le refus illustre la règle des 56 jours |
| 2 | 201 mais `PENDING_VERIFICATION` | MS1 injoignable : c'est le repli prévu. `Demarrer donor-service`, reprendre un rendez-vous |
| 2 | `$Creneau` vide | `Code POST /slots agent1 @{ siteId=1; slotDate=(Get-Date).ToString('yyyy-MM-dd'); startTime='09:00'; endTime='17:00'; capacity=10 }` puis `$Creneau = $R.id` |
| 3 | l'analyse n'arrive pas | `Files` (`lab-service.donation.collected`). Secours : finir l'étape 4 avec l'analyse de démo `DL-2026-000001` (O_NEG) : `$bag = 'DL-2026-000001'; Code GET '/analyses?sort=id' lab1 -Bref; $analyse = $R.content[0]` |
| 4 | la poche n'entre pas en stock | `Files` (`stock-service.bag.qualified`), journal de `stock-service`. L'étape 5 ne dépend pas de cette poche : continuer |
| 5 | 409 ou 503 à la transfusion | 503 : MS4 injoignable, rejouer. Sinon utiliser la deuxième poche : `$u1 = 'DL-2026-900005'` |
| 6 | `Arreter` n'arrête pas | Ctrl+C dans la fenêtre de `transfusion-service`. Jamais de kill |
| 6 | MS5 tarde à revenir | passer à l'étape 7, revenir au 201 à la fin |
| Tout | le poste ne suit pas | présenter la répétition : [B8-scenario.txt](verification/integration/B8-scenario.txt), étape par étape |

## 4. Fin de la démo

```powershell
Arreter-Tout
```

Chaque ligne doit indiquer « Graceful shutdown complete … : True ». C'est obligatoire pour les bases H2 de MS1, MS2 et MS3. Keycloak, MySQL, PostgreSQL et RabbitMQ restent en marche.

## 5. Remettre la démo à zéro

À faire **après chaque répétition** : donor1 devient inéligible 56 jours dès qu'il a donné. Durée : 2 min 30 environ (arrêt, sauvegarde, démarrage).

```powershell
. .\docs\demo\terminal-demo.ps1
Arreter-Tout
.\docs\demo\remise-a-zero.ps1 -Confirmer
Demarrer-Tout
Preparer-Demo
```

Le script [remise-a-zero.ps1](demo/remise-a-zero.ps1) :

1. refuse de continuer si un service tourne encore ;
2. **sauvegarde** dans `..\DamLink-sauvegardes\demo-<date>` (hors du dépôt) : fichiers H2 de MS1, MS2 et MS3, dumps MySQL de MS4 et MS5, dump PostgreSQL de MS7. Si un dump échoue, rien n'est réinitialisé ;
3. réinitialise MS1 à MS5 **et** `donor_locations` + alertes de MS7 ensemble ([demo-data.md](contracts/demo-data.md) §2 et §3).

Les `DataInitializer` recréent les données au démarrage suivant, avec des dates relatives au jour même (remettre à zéro **le jour de la démo**). Keycloak n'est pas touché.

**Restaurer une sauvegarde** (testé le 19/12/2026 ; services arrêtés, `$s` = dossier de la sauvegarde) :

```powershell
Copy-Item "$s\donor-service.mv.db" services\donor-service\data\
Copy-Item "$s\collection-service.mv.db" services\collection-service\data\
Copy-Item "$s\lab-service.mv.db" services\lab-service\data\
foreach ($b in 'damlink_stock', 'damlink_transfusion') {
  & C:\xampp\mysql\bin\mysql.exe -uroot -e "CREATE DATABASE IF NOT EXISTS $b"
  cmd /c "C:\xampp\mysql\bin\mysql.exe -uroot $b < `"$s\$b.sql`""
}
$env:PGPASSWORD = [Environment]::GetEnvironmentVariable('DAMLINK_GEO_DB_PASSWORD', 'User')
& 'C:\Program Files\PostgreSQL\17\bin\pg_restore.exe' -h localhost -U postgres -d damlink_geo --clean --if-exists "$s\damlink_geo.dump"
$env:PGPASSWORD = $null
```
