# DamLink - terminal de demonstration (lot B8). Windows PowerShell 5.1, fichier en ASCII.
# Charger depuis la racine du projet :   . .\docs\demo\terminal-demo.ps1
# Le secret client est lu en memoire ; aucun jeton ni secret n'est affiche ni ecrit.

$script:Racine = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$script:Api = 'http://localhost:8090/api/v1'
$script:Jetons = @{}
Add-Type -AssemblyName System.Net.Http
if (-not ('DamLink.Console' -as [type])) {
    Add-Type -Namespace DamLink -Name Console -MemberDefinition '[DllImport("kernel32.dll")] public static extern bool SetConsoleCtrlHandler(IntPtr h, bool a);'
}
$script:Http = New-Object System.Net.Http.HttpClient
$script:Http.Timeout = [TimeSpan]::FromSeconds(30)
[Console]::OutputEncoding = [Text.Encoding]::UTF8

# Composants dans l'ordre de demarrage : nom, dossier, port
$script:Composants = @(
    @('eureka-server', 'infrastructure\eureka-server', 8761),
    @('config-server', 'infrastructure\config-server', 8888),
    @('donor-service', 'services\donor-service', 8081),
    @('collection-service', 'services\collection-service', 8082),
    @('lab-service', 'services\lab-service', 8083),
    @('stock-service', 'services\stock-service', 8084),
    @('transfusion-service', 'services\transfusion-service', 8085),
    @('geo-service', 'services\geo-service', 8087),
    @('gateway-service', 'infrastructure\gateway-service', 8090)
)

function Get-SecretClient {
    # Fichier ignore par git, cree par keycloak\setup-realm.cmd ; a defaut, celui du dossier de reference (lecture seule)
    foreach ($f in (Join-Path $script:Racine 'keycloak\secrets.local.txt'),
                   (Join-Path $env:USERPROFILE 'Desktop\DamLink\keycloak\secrets.local.txt')) {
        if (Test-Path -LiteralPath $f) {
            foreach ($l in Get-Content -LiteralPath $f) {
                if ($l -match '^damlink-postman\.client_secret=(.+)$') { return $Matches[1].Trim() }
            }
        }
    }
    throw 'keycloak\secrets.local.txt introuvable : lancer keycloak\setup-realm.cmd'
}

# Auth donor1 : ouvre (ou reutilise) la session Keycloak d'un utilisateur de demo, jeton garde en memoire
function Auth {
    param([Parameter(Mandatory)][string]$Utilisateur, [switch]$Silencieux)
    $j = $script:Jetons[$Utilisateur]
    if (-not $j -or $j.Fin -lt (Get-Date)) {
        $r = Invoke-RestMethod -Method Post -Uri 'http://localhost:8089/realms/damlink/protocol/openid-connect/token' -Body @{
            grant_type = 'password'; client_id = 'damlink-postman'; client_secret = (Get-SecretClient)
            username = $Utilisateur; password = 'damlink123' }
        $j = @{ Valeur = $r.access_token; Fin = (Get-Date).AddSeconds($r.expires_in - 30) }
        $script:Jetons[$Utilisateur] = $j
    }
    if (-not $Silencieux) { Write-Host "Connecte : $Utilisateur (jeton en memoire jusqu'a $($j.Fin.ToString('HH:mm:ss')))" }
}

# Code GET /units/summary stock1 : appel via la Gateway, affiche le code HTTP et le JSON ; la reponse reste dans $R (texte brut : $J), le code dans $C
# Sans utilisateur (ou '-') : appel sans jeton. -Corps : table PowerShell envoyee en JSON UTF-8.
function Code {
    param([Parameter(Mandatory)][string]$Methode, [Parameter(Mandatory)][string]$Chemin,
          [string]$Utilisateur = '-', $Corps, [switch]$Bref)
    $q = New-Object System.Net.Http.HttpRequestMessage (New-Object System.Net.Http.HttpMethod $Methode.ToUpper()), ($script:Api + $Chemin)
    if ($Utilisateur -ne '-') {
        Auth $Utilisateur -Silencieux
        $q.Headers.Authorization = New-Object System.Net.Http.Headers.AuthenticationHeaderValue 'Bearer', $script:Jetons[$Utilisateur].Valeur
    }
    if ($null -ne $Corps) {
        $q.Content = New-Object System.Net.Http.StringContent (($Corps | ConvertTo-Json -Depth 5), [Text.Encoding]::UTF8, 'application/json')
    }
    $p = $script:Http.SendAsync($q).GetAwaiter().GetResult()
    $t = [Text.Encoding]::UTF8.GetString($p.Content.ReadAsByteArrayAsync().GetAwaiter().GetResult())
    $global:C = [int]$p.StatusCode
    # Affectation directe : un if/else aplatirait un tableau JSON vide ou a un element
    $global:J = $t; $global:R = $null
    if ($t) { try { $global:R = ConvertFrom-Json $t } catch { $global:R = $t } }
    $couleur = if ($global:C -lt 300) { 'Green' } elseif ($global:C -lt 500) { 'Yellow' } else { 'Red' }
    Write-Host ("{0} {1} [{2}] -> {3}" -f $Methode.ToUpper(), $Chemin, $Utilisateur, $global:C) -ForegroundColor $couleur
    if ($t -and -not $Bref) {
        # Tableau : sans son enveloppe PSObject, que ConvertTo-Json afficherait en { value, Count }
        $o = if ($global:R -is [array]) { , $global:R.psobject.BaseObject } else { $global:R }
        Write-Host ((ConvertTo-Json -InputObject $o -Depth 6).Replace('\u0027', "'"))
    }
}

# Attendre { condition } : interroge chaque seconde, pour les effets asynchrones (RabbitMQ)
function Attendre {
    param([Parameter(Mandatory)][scriptblock]$Condition, [int]$Secondes = 30, [string]$Quoi = 'evenement')
    $d = Get-Date
    while (((Get-Date) - $d).TotalSeconds -lt $Secondes) {
        if (& $Condition) { Write-Host ("OK : {0} ({1:N1} s)" -f $Quoi, ((Get-Date) - $d).TotalSeconds) -ForegroundColor Green; return }
        Start-Sleep -Seconds 1
    }
    Write-Host "PAS ENCORE : $Quoi apres $Secondes s" -ForegroundColor Red
}

# Stock O_NEG : niveau du centre 1 pour un groupe
function Stock {
    param([string]$Groupe = 'O_NEG')
    Code GET '/units/summary?centerId=1' stock1 -Bref
    $global:R | Where-Object bloodGroup -eq $Groupe | Format-Table bloodGroup, available, threshold, critical -AutoSize | Out-Host
}

# Files RabbitMQ DamLink : messages et consommateurs ; signale toute DLQ non vide
function Files {
    $a = @{ Authorization = 'Basic ' + [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes('guest:guest')) }
    $f = (Invoke-RestMethod 'http://localhost:15672/api/queues/%2F' -Headers $a) | Where-Object { $_.name -match '^(donor|lab|stock|geo)-service\.' }
    $f | Where-Object name -notlike '*.dlq' | Format-Table name, messages, consumers -AutoSize | Out-Host
    $n = @($f | Where-Object { $_.name -like '*.dlq' -and $_.messages -gt 0 })
    if ($n) { $n | Format-Table name, messages | Out-Host } else { Write-Host "DLQ : $(@($f | Where-Object name -like '*.dlq').Count) files, toutes vides" -ForegroundColor Green }
}

# Etat : applications UP dans Eureka
function Etat {
    $e = Invoke-RestMethod 'http://localhost:8761/eureka/apps' -Headers @{ Accept = 'application/json' }
    $l = @($e.applications.application | ForEach-Object { foreach ($i in $_.instance) { [pscustomobject]@{ Application = $_.name; Port = $i.port.'$'; Statut = $i.status } } })
    $l | Sort-Object Port | Format-Table -AutoSize | Out-Host
    Write-Host "$(@($l | Where-Object Statut -eq 'UP').Count) applications UP (8 attendues ; Eureka ne s'inscrit pas lui-meme)"
}

function Test-Port { param([int]$Port) [bool](Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue) }

# Demarrer transfusion-service : une fenetre par composant, depuis son dossier (java -jar) ; journal dans target\run.log
function Demarrer {
    param([Parameter(Mandatory)][string]$Nom, [switch]$SansAttendre)
    $c = $script:Composants | Where-Object { $_[0] -eq $Nom }
    if (-not $c) { throw "Composant inconnu : $Nom" }
    if (Test-Port $c[2]) { Write-Host "$Nom : port $($c[2]) deja occupe"; return }
    $d = Join-Path $script:Racine $c[1]
    # Une console lancee par un script peut ignorer Ctrl+C, et java en heriterait : on le retablit d'abord
    [void][DamLink.Console]::SetConsoleCtrlHandler([IntPtr]::Zero, $false)
    # Options de demarrage rapide, pour la demonstration seulement ; journal en UTF-8
    Start-Process java -WorkingDirectory $d -WindowStyle Minimized -ArgumentList '-XX:TieredStopAtLevel=1', '-XX:+UseSerialGC', '-Dfile.encoding=UTF-8', '-jar', "target\$Nom-1.0.0-SNAPSHOT.jar", '--logging.file.name=target/run.log'
    if (-not $SansAttendre) { Attendre-Up $Nom }
}

function Attendre-Up {
    param([Parameter(Mandatory)][string]$Nom)
    $c = $script:Composants | Where-Object { $_[0] -eq $Nom }
    $t = Get-Date
    while (((Get-Date) - $t).TotalSeconds -lt 240) {
        try { if ((Invoke-RestMethod "http://localhost:$($c[2])/actuator/health" -TimeoutSec 3).status -eq 'UP') {
            Write-Host ("{0} UP en {1:N0} s" -f $Nom, ((Get-Date) - $t).TotalSeconds) -ForegroundColor Green; return } } catch { }
        Start-Sleep -Seconds 1
    }
    Write-Host "$Nom n'est pas UP apres 240 s : voir $($c[1])\target\run.log" -ForegroundColor Red
}

# Eureka et Config Server d'abord, puis les autres ensemble
function Demarrer-Tout {
    Demarrer eureka-server
    Demarrer config-server
    $autres = $script:Composants | Select-Object -Skip 2
    foreach ($c in $autres) { Demarrer $c[0] -SansAttendre }
    foreach ($c in $autres) { Attendre-Up $c[0] }
}

# Arreter transfusion-service : envoie Ctrl+C a la console du composant (arret propre, obligatoire pour les bases H2)
function Arreter {
    param([Parameter(Mandatory)][string]$Nom)
    $c = $script:Composants | Where-Object { $_[0] -eq $Nom }
    if (-not $c) { throw "Composant inconnu : $Nom" }
    $l = Get-NetTCPConnection -LocalPort $c[2] -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $l) { Write-Host "$Nom : deja arrete"; return }
    $id = [int]$l.OwningProcess
    if ((Get-Process -Id $id).ProcessName -ne 'java') { throw "Le port $($c[2]) n'appartient pas a un processus java" }
    $code = @'
$s = '[DllImport("kernel32.dll")] public static extern bool FreeConsole(); [DllImport("kernel32.dll")] public static extern bool AttachConsole(uint p); [DllImport("kernel32.dll")] public static extern bool SetConsoleCtrlHandler(IntPtr h, bool a); [DllImport("kernel32.dll")] public static extern bool GenerateConsoleCtrlEvent(uint e, uint g);'
$k = Add-Type -MemberDefinition $s -Name K -Namespace W -PassThru
[void]$k::FreeConsole()
if ($k::AttachConsole(__ID__)) { [void]$k::SetConsoleCtrlHandler([IntPtr]::Zero, $true); [void]$k::GenerateConsoleCtrlEvent(0, 0); Start-Sleep -Milliseconds 500 }
'@.Replace('__ID__', "$id")
    $b64 = [Convert]::ToBase64String([Text.Encoding]::Unicode.GetBytes($code))
    $j = Join-Path $script:Racine "$($c[1])\target\run.log"
    $avant = @(Select-String -LiteralPath $j -Pattern 'Graceful shutdown complete').Count
    Start-Process powershell -WindowStyle Hidden -Wait -ArgumentList '-NoProfile', '-EncodedCommand', $b64
    $t = Get-Date
    while ((Get-Process -Id $id -ErrorAction SilentlyContinue) -and ((Get-Date) - $t).TotalSeconds -lt 40) { Start-Sleep -Milliseconds 500 }
    $propre = @(Select-String -LiteralPath $j -Pattern 'Graceful shutdown complete').Count -gt $avant
    if (Get-Process -Id $id -ErrorAction SilentlyContinue) { Write-Host "$Nom tourne encore : faire Ctrl+C dans sa fenetre (jamais de kill)" -ForegroundColor Red }
    else { Write-Host "$Nom arrete (Graceful shutdown complete dans le journal : $propre)" -ForegroundColor Green }
}

function Arreter-Tout { for ($i = $script:Composants.Count - 1; $i -ge 0; $i--) { Arreter $script:Composants[$i][0] } }

# Preparer-Demo : MS2 et les patients n'ont pas de donnees de demo ; cree un site, un creneau et un patient.
# Remplit $Creneau et $Patient. A lancer une fois, avant l'arrivee du jury, sur des donnees remises a zero.
function Preparer-Demo {
    Code POST /sites admin1 @{ name = 'CNTS Tunis'; address = 'Rue Djebel Lakhdhar'; city = 'Tunis'; latitude = 36.8065; longitude = 10.1815 } -Bref
    if ($global:C -ne 201) { throw 'Creation du site refusee' }
    $jour = (Get-Date).ToString('yyyy-MM-dd')
    Code POST /slots agent1 @{ siteId = $global:R.id; slotDate = $jour; startTime = '09:00'; endTime = '17:00'; capacity = 10 } -Bref
    if ($global:C -ne 201) { throw 'Creation du creneau refusee' }
    $global:Creneau = $global:R.id
    Code POST /patients hospital1 @{ anonymousCode = 'PAT-DEMO-1'; bloodGroup = 'O_NEG'; birthYear = 1980 } -Bref
    if ($global:C -ne 201) { throw 'Creation du patient refusee' }
    $global:Patient = $global:R.id
    Write-Host "Pret : creneau $global:Creneau, patient $global:Patient" -ForegroundColor Green
}

Write-Host 'Terminal DamLink pret : Auth, Code, Attendre, Stock, Files, Etat, Demarrer, Demarrer-Tout, Arreter, Arreter-Tout, Preparer-Demo'
