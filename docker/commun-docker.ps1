# =============================================================================
#  DamLink (lot D) : fonctions communes aux scripts de verification Docker.
#  Charge par docker\verifier-pile.ps1 et docker\scenario-demo.ps1 (dot-source).
#  - reprend Auth, Code, Stock, Preparer-Demo de docs\demo\terminal-demo.ps1 ;
#  - lit .env EN MEMOIRE (secret client, identifiants RabbitMQ) : rien n'est
#    affiche ni ecrit ;
#  - Noter / Verifier / Ecrire-Preuve : journal OK/KO ecrit dans une preuve
#    sans jeton ni secret.
# =============================================================================
$script:RacineDepot = Split-Path -Parent $PSScriptRoot
Set-Location $script:RacineDepot
. (Join-Path $script:RacineDepot 'docs\demo\terminal-demo.ps1') | Out-Null

$script:Env = @{}
foreach ($l in Get-Content (Join-Path $script:RacineDepot '.env')) {
    if ($l -match '^([A-Z_]+)=(.*)$') { $script:Env[$Matches[1]] = $Matches[2] }
}

# Le Keycloak Docker utilise le secret de .env (remplace la lecture de
# keycloak\secrets.local.txt du terminal de demo).
function Get-SecretClient { $script:Env['DAMLINK_POSTMAN_CLIENT_SECRET'] }

# Console RabbitMQ Docker : port 15673, identifiants de .env.
function Get-FilesRabbit {
    $auth = 'Basic ' + [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes("$($script:Env['RABBITMQ_USER']):$($script:Env['RABBITMQ_PASSWORD'])"))
    @((Invoke-RestMethod 'http://localhost:15673/api/queues/%2F' -Headers @{ Authorization = $auth }) |
        Where-Object { $_.name -match '^(donor|lab|stock|geo)-service\.' })
}

$script:Lignes = New-Object System.Collections.Generic.List[string]
$script:Echecs = 0
$script:Controles = 0
function Noter([string]$Texte, [string]$Couleur = 'Gray') {
    $script:Lignes.Add($Texte); Write-Host $Texte -ForegroundColor $Couleur
}
function Verifier([string]$Libelle, [bool]$Ok, [string]$Detail = '') {
    $script:Controles++
    if (-not $Ok) { $script:Echecs++ }
    $etat = if ($Ok) { 'OK ' } else { 'KO ' }
    Noter ("{0} {1}{2}" -f $etat, $Libelle, $(if ($Detail) { " ($Detail)" } else { '' })) $(if ($Ok) { 'Green' } else { 'Red' })
}
# Attente d'un effet asynchrone (evenement RabbitMQ) : renvoie la duree en s, ou -1.
function Attendre-Condition([scriptblock]$Condition, [int]$Secondes = 60) {
    $d = Get-Date
    while (((Get-Date) - $d).TotalSeconds -lt $Secondes) {
        if (& $Condition) { return [math]::Round(((Get-Date) - $d).TotalSeconds, 1) }
        Start-Sleep -Seconds 1
    }
    return -1
}
function Ecrire-Preuve([string]$Chemin) {
    Noter ("== Resultat : {0}/{1} controles OK{2}" -f ($script:Controles - $script:Echecs), $script:Controles, $(if ($script:Echecs) { " ; $script:Echecs en echec" } else { '' }))
    [System.IO.File]::WriteAllLines((Join-Path $script:RacineDepot $Chemin), $script:Lignes, (New-Object System.Text.UTF8Encoding $false))
    Write-Host "Preuve ecrite : $Chemin"
}
function Noter-Entete([string]$Titre) {
    Noter "DamLink - $Titre - $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')"
    Noter "Branche : $(git rev-parse --abbrev-ref HEAD) ; commit : $(git rev-parse --short HEAD)"
    Noter "Docker : $((& docker version --format '{{.Server.Version}}') 2>$null) (Docker Desktop, backend Docker VMM) ; Compose : $((& docker compose version --short) 2>$null)"
    Noter 'Tous les appels passent par la Gateway http://localhost:8090/api/v1 ; jetons en memoire, jamais ecrits.'
    Noter ''
}
