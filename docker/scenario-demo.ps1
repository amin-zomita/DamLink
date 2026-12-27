# =============================================================================
#  DamLink (lot D) : scenario de docs\DEMO-FINALE.md, joue et verifie contre la
#  pile Docker. A lancer sur des donnees NEUVES (premier demarrage, ou apres
#  "docker compose down -v" avec l'accord d'Amin) :
#    powershell -ExecutionPolicy Bypass -File docker\scenario-demo.ps1
#  Memes appels que la demo, via la Gateway ; la panne de MS5 (etape 6) est
#  simulee par "docker compose stop/start transfusion-service" au lieu de
#  Arreter/Demarrer du terminal natif.
#  Preuve : docs\verification\integration\D-scenario.txt (ou -Rapport).
# =============================================================================
param([string]$Rapport = 'docs\verification\integration\D-scenario.txt')
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'commun-docker.ps1')

function Niveau([string]$Groupe = 'O_NEG') {
    Code GET '/units/summary?centerId=1' stock1 -Bref | Out-Null
    $global:R | Where-Object bloodGroup -eq $Groupe
}

Noter-Entete 'scenario DEMO-FINALE contre la pile Docker'

# --- 1.3 Preparation ------------------------------------------------------------
Noter '== Preparation (DEMO-FINALE 1.3)'
Preparer-Demo | Out-Null
Verifier 'Preparer-Demo : site, creneau et patient crees' ($global:Creneau -and $global:Patient) "creneau $global:Creneau, patient $global:Patient"
$n = Niveau
Verifier 'Stock O_NEG initial : available 11, threshold 10' ($n.available -eq 11 -and $n.threshold -eq 10) "available=$($n.available) threshold=$($n.threshold)"
$files = Get-FilesRabbit
Verifier '10 files avec consommateur, DLQ vides' (@($files | Where-Object { $_.name -notlike '*.dlq' -and $_.consumers -ge 1 }).Count -eq 10 -and @($files | Where-Object { $_.name -like '*.dlq' -and $_.messages -gt 0 }).Count -eq 0)
Noter ''

# --- 0. Eureka --------------------------------------------------------------------
$e = Invoke-RestMethod 'http://localhost:8761/eureka/apps' -Headers @{ Accept = 'application/json' }
$up = @($e.applications.application | ForEach-Object { foreach ($i in $_.instance) { if ($i.status -eq 'UP') { $_.name } } })
Verifier 'Etape 0 : 8 applications UP dans Eureka' ($up.Count -eq 8) ($up -join ', ')
Noter ''

# --- 1. La penurie ----------------------------------------------------------------
Noter '== Etape 1 : la penurie (MS4 -> MS5 par Feign, stock.level.critical -> MS7)'
Code POST /orders hospital1 @{ bloodGroup='O_NEG'; productType='RED_CELLS'; quantity=2; urgency='URGENT'; centerId=1 } -Bref | Out-Null
$cmd = $global:R.id
Verifier 'POST /orders [hospital1] -> 201 PENDING, hospitalId 1 (pris dans le jeton)' ($global:C -eq 201 -and $global:R.status -eq 'PENDING' -and $global:R.hospitalId -eq 1) "recu $global:C, status=$($global:R.status), hospitalId=$($global:R.hospitalId)"
Code PATCH "/orders/$cmd/status" stock1 @{ status='RESERVED' } -Bref | Out-Null
$u1 = $global:R.lines[0].unitCode
$lignes = @($global:R.lines | ForEach-Object { $_.unitCode }) -join ', '
Verifier 'PATCH RESERVED [stock1] -> 200, poches FEFO DL-2026-900004 et 900005' ($global:C -eq 200 -and $global:R.status -eq 'RESERVED' -and $lignes -eq 'DL-2026-900004, DL-2026-900005') "recu $global:C, lignes $lignes"
$n = Niveau
Verifier 'Stock O_NEG : 9, critical True' ($n.available -eq 9 -and $n.critical -eq $true) "available=$($n.available) critical=$($n.critical)"
$d = Attendre-Condition { Code GET '/geo/alerts?status=OPEN' stock1 -Bref | Out-Null; @($global:R.content).Count -ge 1 } 60
$alerte = $global:R.content[0].id
Verifier 'MS7 : alerte O_NEG OPEN creee (evenement stock.level.critical)' ($d -ge 0 -and $global:R.content[0].bloodGroup -eq 'O_NEG') "apres $d s, alerte $alerte"
Code GET /geo/alerts/me donor1 -Bref | Out-Null
$vue = @($global:R)
Verifier 'GET /geo/alerts/me [donor1] -> alerte visible (donneur O_NEG proche)' ($global:C -eq 200 -and $vue.Count -ge 1) "recu $global:C, $($vue.Count) alerte(s), distance $($vue[0].distanceKm) km"
Code GET /geo/alerts/me donor2 -Bref | Out-Null
Verifier 'GET /geo/alerts/me [donor2] -> [] (A_POS, non sollicite)' ($global:C -eq 200 -and @($global:R | Where-Object { $_ }).Count -eq 0) "recu $global:C"
Noter ''

# --- 2. Le rendez-vous ------------------------------------------------------------
Noter '== Etape 2 : le rendez-vous (MS2 -> MS1 par Feign, jeton du donneur relaye)'
Code POST /appointments donor1 @{ slotId=$global:Creneau } -Bref | Out-Null
$rdv = $global:R.id
Verifier 'POST /appointments [donor1] -> 201 CONFIRMED, donorId 1' ($global:C -eq 201 -and $global:R.status -eq 'CONFIRMED' -and $global:R.donorId -eq 1) "recu $global:C, status=$($global:R.status), donorId=$($global:R.donorId)"
Noter ''

# --- 3. Le prelevement ------------------------------------------------------------
Noter '== Etape 3 : le prelevement (donation.collected -> MS3 et MS1 ; donor.eligibility.changed -> MS7)'
Code POST /donations agent1 @{ appointmentId=$rdv; bloodGroup='O_NEG'; volumeMl=450 } -Bref | Out-Null
$bag = $global:R.bagCode
Verifier 'POST /donations [agent1] -> 201, bagCode DL-AAAA-NNNNNN' ($global:C -eq 201 -and $bag -match '^DL-\d{4}-\d{6}$') "recu $global:C, bagCode $bag"
$global:analyse = $null
$d = Attendre-Condition { Code GET '/analyses?status=PENDING&size=50' lab1 -Bref | Out-Null; $global:analyse = $global:R.content | Where-Object bagCode -eq $bag; [bool]$global:analyse } 60
Verifier 'MS3 : analyse PENDING creee pour la poche' ($d -ge 0) "apres $d s"
$attendue = (Get-Date).AddDays(56).ToString('yyyy-MM-dd')
$d = Attendre-Condition { Code GET /donors/me/eligibility donor1 -Bref | Out-Null; $global:R.eligible -eq $false } 60
Verifier "MS1 : donor1 ineligible, nextEligibleDate = $attendue" ($d -ge 0 -and $global:R.nextEligibleDate -eq $attendue) "eligible=$($global:R.eligible), nextEligibleDate=$($global:R.nextEligibleDate)"
$d = Attendre-Condition { Code GET '/geo/donors/nearby?lat=36.8065&lon=10.1815&bloodGroup=O_NEG' stock1 -Bref | Out-Null; $global:C -eq 200 -and @($global:R | Where-Object donorId -eq 1).Count -eq 0 } 60
Verifier 'MS7 : donor1 retire de la recherche de proximite' ($d -ge 0) "apres $d s"
Noter ''

# --- 4. Le laboratoire ------------------------------------------------------------
Noter '== Etape 4 : le laboratoire (bag.qualified -> MS4)'
Code PUT "/analyses/$($global:analyse.id)/results" lab1 @{ hiv='NEGATIVE'; hbv='NEGATIVE'; hcv='NEGATIVE'; syphilis='NEGATIVE'; hemoglobin=14.5; confirmedBloodGroup='O_NEG' } -Bref | Out-Null
Verifier 'PUT results [lab1] -> 200' ($global:C -eq 200) "recu $global:C"
Code PATCH "/analyses/$($global:analyse.id)/decision" lab1 @{ decision='QUALIFIED' } -Bref | Out-Null
Verifier 'PATCH decision QUALIFIED [lab1] -> 200' ($global:C -eq 200) "recu $global:C"
$d = Attendre-Condition { Code GET "/units/$bag" stock1 -Bref | Out-Null; $global:C -eq 200 } 60
Verifier "MS4 : unite $bag AVAILABLE" ($d -ge 0 -and $global:R.status -eq 'AVAILABLE') "apres $d s, status=$($global:R.status)"
$n = Niveau
Verifier 'Stock O_NEG : 10, critical False' ($n.available -eq 10 -and $n.critical -eq $false) "available=$($n.available) critical=$($n.critical)"
Noter ''

# --- 5. La transfusion ------------------------------------------------------------
Noter '== Etape 5 : la transfusion (MS5 -> MS4 par Feign ; transfusion.recorded -> MS4)'
Code PATCH "/orders/$cmd/status" stock1 @{ status='DELIVERED' } -Bref | Out-Null
Verifier 'PATCH DELIVERED [stock1] -> 200' ($global:C -eq 200) "recu $global:C"
Code POST /transfusions hospital1 @{ patientId=$global:Patient; unitCode=$u1; nurseName='Infirmiere demo' } -Bref | Out-Null
Verifier "POST /transfusions [hospital1] unite $u1 -> 201" ($global:C -eq 201) "recu $global:C"
$d = Attendre-Condition { Code GET "/units/$u1" stock1 -Bref | Out-Null; $global:R.status -eq 'TRANSFUSED' } 60
Verifier "MS4 : unite $u1 TRANSFUSED" ($d -ge 0) "apres $d s"
Code GET "/units/$u1/movements" stock1 -Bref | Out-Null
$chaine = (@($global:R | Sort-Object occurredAt | ForEach-Object { $_.toStatus }) -join ' -> ')
Verifier 'Journal des mouvements : ... RESERVED -> DELIVERED -> TRANSFUSED' ($chaine -match 'RESERVED -> DELIVERED -> TRANSFUSED$') $chaine
Noter ''

# --- 6. Securite et pannes --------------------------------------------------------
Noter '== Etape 6 : securite et pannes'
Code GET /units -Bref | Out-Null
Verifier 'GET /units sans jeton -> 401' ($global:C -eq 401) "recu $global:C"
Code GET /units donor1 -Bref | Out-Null
Verifier 'GET /units [donor1] -> 403' ($global:C -eq 403) "recu $global:C"
Code GET "/orders/$cmd" hospital2 -Bref | Out-Null
Verifier 'GET /orders/{id} [hospital2] -> 403 FORBIDDEN (commande d''un autre hopital)' ($global:C -eq 403 -and $global:R.code -eq 'FORBIDDEN') "recu $global:C, code=$($global:R.code)"
$a = @{ bloodGroup='A_NEG'; productType='RED_CELLS'; quantity=1; urgency='NORMAL'; centerId=1 }
Code POST /orders hospital1 $a -Bref | Out-Null; $c1 = $global:C; $q = $global:R.id
Code PATCH "/orders/$q/status" stock1 @{ status='RESERVED' } -Bref | Out-Null; $c2 = $global:C; $uq = $global:R.lines[0].unitCode
Code PATCH "/units/$uq/status" stock1 @{ status='QUARANTINED'; reason='Poche suspecte' } -Bref | Out-Null; $c3 = $global:C
Code PATCH "/orders/$q/status" stock1 @{ status='DELIVERED' } -Bref | Out-Null
Verifier 'Quarantaine : 201, 200, 200 puis 409 UNIT_NOT_DELIVERABLE' ($c1 -eq 201 -and $c2 -eq 200 -and $c3 -eq 200 -and $global:C -eq 409 -and $global:R.code -eq 'UNIT_NOT_DELIVERABLE') "recus $c1, $c2, $c3, $global:C $($global:R.code)"

& docker compose stop transfusion-service 2>&1 | Out-Null
Verifier 'Panne : docker compose stop transfusion-service' ($LASTEXITCODE -eq 0)
$d = Attendre-Condition { Code POST /orders hospital1 $a -Bref | Out-Null; $global:C -eq 503 } 60
Verifier 'POST /orders pendant la panne de MS5 -> 503 REMOTE_UNAVAILABLE (aucune commande non verifiee)' ($d -ge 0 -and $global:R.code -eq 'REMOTE_UNAVAILABLE') "recu $global:C, code=$($global:R.code)"
$debut = Get-Date
& docker compose start transfusion-service 2>&1 | Out-Null
Verifier 'Retour : docker compose start transfusion-service' ($LASTEXITCODE -eq 0)
$d = Attendre-Condition { Code POST /orders hospital1 $a -Bref | Out-Null; $global:C -eq 201 } 180
Verifier 'MS4 retrouve MS5 sans autre redemarrage -> 201' ($d -ge 0) "apres $d s"
Noter ''

# --- 7. Conclusion ----------------------------------------------------------------
Noter '== Etape 7 : conclusion'
Code PATCH "/geo/alerts/$alerte/status" stock1 @{ status='CLOSED'; reason='Stock reconstitue' } -Bref | Out-Null
Verifier 'PATCH alerte CLOSED [stock1] -> 200' ($global:C -eq 200) "recu $global:C"
Code PATCH "/geo/alerts/$alerte/status" stock1 @{ status='CLOSED' } -Bref | Out-Null
Verifier 'Deuxieme fermeture -> 409 (deja close)' ($global:C -eq 409) "recu $global:C"
$files = Get-FilesRabbit
$dlq = @($files | Where-Object { $_.name -like '*.dlq' })
Verifier 'Aucun message perdu : DLQ toutes vides' (@($dlq | Where-Object { $_.messages -gt 0 }).Count -eq 0) "$($dlq.Count) DLQ"
$erreurs500 = @(& docker compose logs --no-log-prefix 2>&1 | Select-String ' 500 |status=500|"status":500').Count
Noter "    (information) lignes de journal evoquant un statut 500 : $erreurs500"
Noter ''

Ecrire-Preuve $Rapport
exit $script:Echecs
