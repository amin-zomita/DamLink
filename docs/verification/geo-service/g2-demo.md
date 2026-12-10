# Démonstration de validation — pénurie O_NEG à Tunis → alerte MS7 → donor1

Scénario du guide §19.3, étape 7, et du contrat MS7 §10 : une réservation fait passer le stock O_NEG du centre 1 (CNTS Tunis) sous le seuil (MS4 : 11 unités, seuil 10, commande de 2 → 9), MS4 publie `stock.level.critical`, MS7 crée l'alerte ; `donor1` (O_NEG, ≈ 3 km) la voit, `donor2` (A_POS) ne la voit pas.

Joué de bout en bout **après la fusion des branches MS4 et MS7**. En G-2, seule la partie MS7 a été jouée, avec une publication manuelle de l'événement (`g2-demo-ms7.txt`, message `g2-pub-critical-oneg.json`).

Commandes PowerShell, à lancer depuis la racine du dépôt. Aucun jeton n'est écrit : ils sont demandés à Keycloak à chaque étape (mots de passe de démonstration, `keycloak/README.md`).

## 1. Préparation (une fois)

Infrastructure démarrée (guide §19.1), puis `stock-service` et `geo-service` en profil `dev` (données de démonstration de MS4 et des 4 donneurs de MS7).

```powershell
$gw = 'http://localhost:8090/api/v1'
$s = @{}; Get-Content keycloak\secrets.local.txt | Where-Object { $_ -match '^[^#].*=' } | ForEach-Object { $k, $v = $_ -split '=', 2; $s[$k] = $v }
function Get-DemoAuth($user) {
  $r = Invoke-RestMethod -Method Post -Uri http://localhost:8089/realms/damlink/protocol/openid-connect/token -Body @{
    grant_type = 'password'; client_id = 'damlink-postman'; client_secret = $s['damlink-postman.client_secret']; username = $user; password = 'damlink123' }
  @{ Authorization = "Bearer $($r.access_token)" }
}
# Clôturer une éventuelle alerte O_NEG du centre 1 encore ouverte (sinon l'anti-doublon de MS7 n'en crée pas de nouvelle)
(Invoke-RestMethod "$gw/geo/alerts?status=OPEN" -Headers (Get-DemoAuth stock1)).content |
  Where-Object { $_.centerId -eq 1 -and $_.bloodGroup -eq 'O_NEG' } | ForEach-Object {
    Invoke-RestMethod -Method Patch "$gw/geo/alerts/$($_.id)/status" -Headers (Get-DemoAuth stock1) -ContentType 'application/json' -Body '{"status":"CLOSED","reason":"Remise a zero avant la demo"}' }
```

## 2. hospital1 commande 2 poches O_NEG au centre 1 (MS4) → 201

```powershell
$order = Invoke-RestMethod -Method Post "$gw/orders" -Headers (Get-DemoAuth hospital1) -ContentType 'application/json' -Body '{"bloodGroup":"O_NEG","productType":"RED_CELLS","quantity":2,"urgency":"VITAL","centerId":1,"note":"Demo alerte O_NEG"}'
$order | Select-Object id, status, bloodGroup, quantity
```

## 3. stock1 réserve la commande (FEFO) → 200 ; le stock O_NEG passe de 11 à 9 → `stock.level.critical`

```powershell
Invoke-RestMethod -Method Patch "$gw/orders/$($order.id)/status" -Headers (Get-DemoAuth stock1) -ContentType 'application/json' -Body '{"status":"RESERVED"}' | Select-Object id, status
```

## 4. stock1 voit l'alerte O_NEG du centre 1 (MS7) → 200

```powershell
(Invoke-RestMethod "$gw/geo/alerts?status=OPEN" -Headers (Get-DemoAuth stock1)).content | Format-Table id, centerName, bloodGroup, availableUnits, threshold, recipientCount, status
```

Attendu : une alerte `CNTS Tunis`, `O_NEG`, `availableUnits` 9, `threshold` 10, `recipientCount` 1 (donor1 ; 9001 hors rayon, 9002 non éligible).

## 5. donor1 (O_NEG, près de Tunis) voit l'alerte → 200

```powershell
Invoke-RestMethod "$gw/geo/alerts/me" -Headers (Get-DemoAuth donor1) | Format-Table alertId, centerName, bloodGroup, distanceKm, createdAt
```

Attendu : l'alerte de l'étape 4, `distanceKm` ≈ 3.01 (calcul `earthdistance`, Terre sphérique).

## 6. donor2 (A_POS, incompatible) ne la voit pas → 200, liste vide

```powershell
@(Invoke-RestMethod "$gw/geo/alerts/me" -Headers (Get-DemoAuth donor2)).Count   # 0
```

Pour finir, `stock1` peut clôturer l'alerte (`PATCH /geo/alerts/{id}/status` avec `{"status":"CLOSED"}` → 200, puis 409 au second appel) : la commande de la démo du guide §19.3 continue ensuite côté MS4 (délivrance).
