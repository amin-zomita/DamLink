# =============================================================================
#  DamLink (lot D) : verification de la pile Docker, via la Gateway uniquement.
#  Usage, a la racine du depot, pile demarree (docker compose up -d --build) :
#    powershell -ExecutionPolicy Bypass -File docker\verifier-pile.ps1
#    powershell -ExecutionPolicy Bypass -File docker\verifier-pile.ps1 -Persistance
#  Controles :
#    1. conteneurs : tous "running" et "healthy" ;
#    2. Eureka : les 8 applications UP ;
#    3. securite via la Gateway (matrice du lot B6) : 401 sans jeton, 403 mauvais
#       role, 200 bon role, pour chaque service ;
#    4. RabbitMQ : 10 files avec consommateur, DLQ vides ;
#    5. (-Persistance) donnees conservees apres "docker compose down" puis "up"
#       (H2 de MS2, MariaDB de MS4, PostgreSQL de MS7, realm Keycloak).
#  Reutilise Auth et Code de docs\demo\terminal-demo.ps1. Jetons et secrets
#  restent en memoire : rien de sensible n'est affiche ni ecrit.
#  Preuve ecrite dans docs\verification\integration\D-verification.txt (ou -Rapport).
# =============================================================================
param(
    [switch]$Persistance,
    [string]$Rapport = 'docs\verification\integration\D-verification.txt'
)
$ErrorActionPreference = 'Stop'
$racine = Split-Path -Parent $PSScriptRoot
Set-Location $racine
. (Join-Path $racine 'docs\demo\terminal-demo.ps1') | Out-Null

# --- Secrets lus dans .env, en memoire ----------------------------------------
$script:Env = @{}
foreach ($l in Get-Content (Join-Path $racine '.env')) {
    if ($l -match '^([A-Z_]+)=(.*)$') { $script:Env[$Matches[1]] = $Matches[2] }
}
# Remplace la lecture de keycloak\secrets.local.txt du terminal de demo :
# le Keycloak Docker utilise le secret de .env.
function Get-SecretClient { $script:Env['DAMLINK_POSTMAN_CLIENT_SECRET'] }

$script:Lignes = New-Object System.Collections.Generic.List[string]
$script:Echecs = 0
function Noter([string]$Texte, [string]$Couleur = 'Gray') {
    $script:Lignes.Add($Texte); Write-Host $Texte -ForegroundColor $Couleur
}
function Verifier([string]$Libelle, [bool]$Ok, [string]$Detail = '') {
    if (-not $Ok) { $script:Echecs++ }
    $etat = if ($Ok) { 'OK ' } else { 'KO ' }
    Noter ("{0} {1}{2}" -f $etat, $Libelle, $(if ($Detail) { " ($Detail)" } else { '' })) $(if ($Ok) { 'Green' } else { 'Red' })
}

$attendus = 'mariadb','postgres','rabbitmq','keycloak','eureka-server','config-server','gateway-service',
            'donor-service','collection-service','lab-service','stock-service','transfusion-service','geo-service'

function Get-EtatConteneurs {
    $brut = (& docker compose ps --all --format json) -join "`n"
    $liste = if ($brut.TrimStart().StartsWith('[')) { $brut | ConvertFrom-Json } else { $brut -split "`n" | Where-Object { $_.Trim() } | ForEach-Object { $_ | ConvertFrom-Json } }
    $etat = @{}
    foreach ($c in $liste) { $etat[$c.Service] = [pscustomobject]@{ State = $c.State; Health = $c.Health } }
    $etat
}

function Attendre-Pile([int]$Secondes = 600) {
    $debut = Get-Date
    while (((Get-Date) - $debut).TotalSeconds -lt $Secondes) {
        $e = Get-EtatConteneurs
        $prets = @($attendus | Where-Object { $e[$_] -and $e[$_].State -eq 'running' -and $e[$_].Health -eq 'healthy' })
        if ($prets.Count -eq $attendus.Count) { return [int]((Get-Date) - $debut).TotalSeconds }
        Start-Sleep -Seconds 5
    }
    return -1
}

function Attendre-Eureka([int]$Secondes = 120) {
    $debut = Get-Date
    while (((Get-Date) - $debut).TotalSeconds -lt $Secondes) {
        try {
            $e = Invoke-RestMethod 'http://localhost:8761/eureka/apps' -Headers @{ Accept = 'application/json' }
            $up = @($e.applications.application | ForEach-Object { foreach ($i in $_.instance) { if ($i.status -eq 'UP') { $_.name } } })
            if ($up.Count -ge 8) { return $up }
        } catch { }
        Start-Sleep -Seconds 3
    }
    return $up
}

Noter "DamLink - verification de la pile Docker - $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')"
Noter "Branche : $(git rev-parse --abbrev-ref HEAD) ; commit : $(git rev-parse --short HEAD)"
Noter "Docker : $((& docker version --format '{{.Server.Version}}') 2>$null) ; Compose : $((& docker compose version --short) 2>$null)"
Noter ''

# --- 1. Conteneurs --------------------------------------------------------------
Noter '== 1. Conteneurs (docker compose ps)'
$t = Attendre-Pile 600
Verifier "13 conteneurs running et healthy" ($t -ge 0) $(if ($t -ge 0) { "prets apres $t s d'attente" } else { 'delai de 600 s depasse' })
$e = Get-EtatConteneurs
foreach ($s in $attendus) { Noter ("    {0,-20} {1,-8} {2}" -f $s, $e[$s].State, $e[$s].Health) }
Noter ''

# --- 2. Eureka ------------------------------------------------------------------
Noter '== 2. Eureka (http://localhost:8761/eureka/apps)'
$up = @(Attendre-Eureka 120)
$apps = 'GATEWAY-SERVICE','CONFIG-SERVER','DONOR-SERVICE','COLLECTION-SERVICE','LAB-SERVICE','STOCK-SERVICE','TRANSFUSION-SERVICE','GEO-SERVICE'
foreach ($a in $apps) { Verifier "Eureka : $a UP" ($up -contains $a) }
Noter ''

# --- 3. Securite via la Gateway (matrice B6) --------------------------------------
Noter '== 3. Securite via la Gateway http://localhost:8090/api/v1 (sans jeton / mauvais role / bon role)'
$matrice = @(
    @('MS1', '/donors/me',                 'hospital1', 'donor1'),
    @('MS1', '/donors?size=5',             'donor1',    'agent1'),
    @('MS2', '/campaigns',                 $null,       'donor1'),
    @('MS2', '/sites',                     $null,       'agent1'),
    @('MS3', '/analyses?size=5',           'donor1',    'lab1'),
    @('MS4', '/units?size=1',              'hospital1', 'stock1'),
    @('MS4', '/units/summary?centerId=1',  'donor1',    'stock1'),
    @('MS5', '/hospitals/1',               'donor1',    'hospital1'),
    @('MS5', '/patients/1/transfusions',   'stock1',    'hospital1'),
    @('MS7', '/geo/alerts?size=1',         'donor1',    'stock1'),
    @('MS7', '/geo/alerts/me',             'stock1',    'donor1')
)
foreach ($m in $matrice) {
    Code GET $m[1] -Bref | Out-Null
    Verifier ("{0} GET {1} sans jeton -> 401" -f $m[0], $m[1]) ($global:C -eq 401) "recu $global:C"
    if ($m[2]) {
        Code GET $m[1] $m[2] -Bref | Out-Null
        Verifier ("{0} GET {1} [{2}] -> 403" -f $m[0], $m[1], $m[2]) ($global:C -eq 403) "recu $global:C"
    }
    Code GET $m[1] $m[3] -Bref | Out-Null
    # /patients/1/transfusions : 200 (liste) ou 404 metier si le patient 1 n'existe pas encore.
    $ok = ($global:C -eq 200) -or ($m[1] -eq '/patients/1/transfusions' -and $global:C -eq 404)
    Verifier ("{0} GET {1} [{2}] -> 200" -f $m[0], $m[1], $m[3]) $ok "recu $global:C"
}
Noter ''

# --- 4. RabbitMQ ----------------------------------------------------------------
Noter '== 4. RabbitMQ (console http://localhost:15673, identifiants de .env)'
$auth = 'Basic ' + [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes("$($script:Env['RABBITMQ_USER']):$($script:Env['RABBITMQ_PASSWORD'])"))
$files = @((Invoke-RestMethod 'http://localhost:15673/api/queues/%2F' -Headers @{ Authorization = $auth }) | Where-Object { $_.name -match '^(donor|lab|stock|geo)-service\.' })
$principales = @($files | Where-Object { $_.name -notlike '*.dlq' })
$dlq = @($files | Where-Object { $_.name -like '*.dlq' })
foreach ($f in $principales | Sort-Object name) { Noter ("    {0,-45} messages={1} consommateurs={2}" -f $f.name, $f.messages, $f.consumers) }
Verifier '10 files metier' ($principales.Count -eq 10) "trouvees $($principales.Count)"
Verifier 'chaque file a au moins un consommateur' (@($principales | Where-Object { $_.consumers -lt 1 }).Count -eq 0)
Verifier "DLQ vides" (@($dlq | Where-Object { $_.messages -gt 0 }).Count -eq 0) "$($dlq.Count) DLQ"
Noter ''

# --- 5. Persistance -------------------------------------------------------------
if ($Persistance) {
    Noter '== 5. Persistance : docker compose down (sans -v), puis docker compose up -d'
    $nomSite = "Site persistance $(Get-Date -Format 'HHmmss')"
    Code POST /sites admin1 @{ name = $nomSite; address = 'Rue du test'; city = 'Tunis'; latitude = 36.80; longitude = 10.18 } -Bref | Out-Null
    Verifier "MS2 (H2) : site '$nomSite' cree" ($global:C -eq 201) "recu $global:C"
    Code GET '/units?size=1' stock1 -Bref | Out-Null; $unitesAvant = $global:R.totalElements
    Code GET '/geo/alerts?size=1' stock1 -Bref | Out-Null; $alertesAvant = $global:R.totalElements
    Noter "    avant : unites MS4 = $unitesAvant ; alertes MS7 = $alertesAvant"

    & docker compose down 2>&1 | Out-Null
    Verifier 'docker compose down (volumes conserves)' ($LASTEXITCODE -eq 0)
    $script:Jetons = @{}
    & docker compose up -d 2>&1 | Out-Null
    Verifier 'docker compose up -d' ($LASTEXITCODE -eq 0)
    $t = Attendre-Pile 600
    Verifier 'pile de nouveau healthy' ($t -ge 0) "apres $t s"
    $up = @(Attendre-Eureka 120)
    Verifier '8 applications UP dans Eureka' ($up.Count -ge 8) "$($up.Count) UP"

    Auth admin1 -Silencieux
    Verifier 'Keycloak : realm conserve, jeton obtenu apres redemarrage' ($null -ne $script:Jetons['admin1'])
    Code GET /sites agent1 -Bref | Out-Null
    # GET /sites : liste simple (contrat MS2) ; une page Spring est aussi acceptee.
    $sites = if ($global:R.content) { @($global:R.content) } else { @($global:R) }
    Verifier "MS2 (H2, volume collection-data) : site '$nomSite' toujours present" (@($sites | Where-Object name -eq $nomSite).Count -eq 1)
    Code GET '/units?size=1' stock1 -Bref | Out-Null
    Verifier 'MS4 (MariaDB, volume mariadb-data) : meme nombre d''unites, sans doublon du jeu de demo' ($global:R.totalElements -eq $unitesAvant) "apres : $($global:R.totalElements)"
    Code GET '/geo/alerts?size=1' stock1 -Bref | Out-Null
    Verifier 'MS7 (PostgreSQL, volume postgres-data) : alertes conservees' ($global:R.totalElements -eq $alertesAvant) "apres : $($global:R.totalElements)"
    Noter ''
}

Noter ("== Resultat : {0}" -f $(if ($script:Echecs -eq 0) { 'TOUT OK' } else { "$script:Echecs controle(s) en echec" }))
$chemin = Join-Path $racine $Rapport
[System.IO.File]::WriteAllLines($chemin, $script:Lignes, (New-Object System.Text.UTF8Encoding $false))
Write-Host "Preuve ecrite : $Rapport"
exit $script:Echecs
