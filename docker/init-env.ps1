# =============================================================================
#  DamLink (lot D) : cree ou complete le fichier .env de docker-compose.yml.
#  Usage, a la racine du depot :
#    powershell -ExecutionPolicy Bypass -File docker\init-env.ps1
#  - copie .env.example en .env s'il n'existe pas ;
#  - remplit SEULEMENT les valeurs vides (relancer le script ne change rien) ;
#  - n'affiche jamais un secret (seulement les noms des variables remplies).
#  .env est ignore par git : ne jamais le commiter ni le copier dans un rapport.
# =============================================================================
$ErrorActionPreference = 'Stop'
$racine = Split-Path -Parent $PSScriptRoot
$modele = Join-Path $racine '.env.example'
$cible = Join-Path $racine '.env'
$secretsKeycloak = Join-Path $racine 'keycloak\secrets.local.txt'
$utf8 = New-Object System.Text.UTF8Encoding $false

function New-Secret([int]$Longueur = 32) {
    $alphabet = [char[]]'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'
    $octets = New-Object byte[] $Longueur
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    $rng.GetBytes($octets)
    $rng.Dispose()
    -join ($octets | ForEach-Object { $alphabet[$_ % $alphabet.Length] })
}

if (-not (Test-Path $cible)) {
    Copy-Item $modele $cible
    Write-Host '.env cree depuis .env.example'
}

# Secrets clients du Keycloak natif : les reprendre garde Postman et
# docs\demo\terminal-demo.ps1 utilisables tels quels avec le Keycloak Docker.
$natif = @{}
if (Test-Path $secretsKeycloak) {
    Get-Content $secretsKeycloak | Where-Object { $_ -match '^[^#].*=' } | ForEach-Object {
        $k, $v = $_ -split '=', 2
        $natif[$k.Trim()] = $v.Trim()
    }
}

$valeurs = @{
    'KEYCLOAK_ADMIN_PASSWORD'       = { New-Secret 24 }
    # Mot de passe de DEMO des 9 utilisateurs, deja public dans keycloak/README.md.
    'DAMLINK_DEMO_PASSWORD'         = { 'damlink123' }
    'DAMLINK_POSTMAN_CLIENT_SECRET' = { if ($natif['damlink-postman.client_secret']) { $natif['damlink-postman.client_secret'] } else { New-Secret 48 } }
    'DAMLINK_GATEWAY_CLIENT_SECRET' = { if ($natif['damlink-gateway.client_secret']) { $natif['damlink-gateway.client_secret'] } else { New-Secret 48 } }
    'MARIADB_ROOT_PASSWORD'         = { New-Secret 24 }
    'MARIADB_PASSWORD'              = { New-Secret 24 }
    'POSTGRES_PASSWORD'             = { New-Secret 24 }
    'RABBITMQ_PASSWORD'             = { New-Secret 24 }
}

$remplies = @()
$lignes = foreach ($ligne in [System.IO.File]::ReadAllLines($cible, $utf8)) {
    if ($ligne -match '^([A-Z_]+)=\s*$' -and $valeurs.ContainsKey($Matches[1])) {
        $nom = $Matches[1]
        $remplies += $nom
        "$nom=$(& $valeurs[$nom])"
    } else {
        $ligne
    }
}
[System.IO.File]::WriteAllText($cible, (($lignes -join "`n") + "`n"), $utf8)

if ($remplies.Count -gt 0) {
    Write-Host ("Valeurs generees : " + ($remplies -join ', '))
} else {
    Write-Host 'Aucune valeur vide : .env inchange'
}
if ($natif.Count -gt 0) {
    Write-Host 'Secrets clients repris de keycloak\secrets.local.txt (si les valeurs etaient vides).'
}
Write-Host 'Etape suivante : docker compose up -d --build'
