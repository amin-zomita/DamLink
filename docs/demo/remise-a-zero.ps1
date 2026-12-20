# DamLink - remise a zero des donnees de demonstration (lot B8). Windows PowerShell 5.1, fichier en ASCII.
# 1) sauvegarde tout dans un dossier date HORS du depot ; 2) reinitialise MS1 a MS5 et MS7 ensemble.
# Les DataInitializer recreent les donnees de docs\contracts\demo-data.md au prochain demarrage.
# Keycloak et RabbitMQ ne sont pas touches. Services DamLink arretes ; MySQL et PostgreSQL demarres.
#   .\docs\demo\remise-a-zero.ps1 -Confirmer
param([switch]$Confirmer)
$ErrorActionPreference = 'Stop'
if (-not $Confirmer) { Write-Host 'Rien n''a ete fait. Relancer avec -Confirmer (sauvegarde, puis reinitialisation).'; return }

$racine = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
Set-Location -LiteralPath $racine
foreach ($p in 8081, 8082, 8083, 8084, 8085, 8087) {
    if (Get-NetTCPConnection -LocalPort $p -State Listen -ErrorAction SilentlyContinue) { throw "Port $p occupe : arreter d'abord les services (Arreter-Tout)" }
}
$mysql = 'C:\xampp\mysql\bin\mysql.exe'; $mysqldump = 'C:\xampp\mysql\bin\mysqldump.exe'
$psql = 'C:\Program Files\PostgreSQL\17\bin\psql.exe'; $pgdump = 'C:\Program Files\PostgreSQL\17\bin\pg_dump.exe'

# --- 1. Sauvegarde ---
# Une base MySQL absente (remise a zero deja faite, premier lancement) est creee vide : le dump passe dans tous les cas
foreach ($d in 'damlink_stock', 'damlink_transfusion') {
    $existe = & $mysql -uroot -N -e "SHOW DATABASES LIKE '$d'"
    if ($LASTEXITCODE -ne 0) { throw 'MySQL injoignable : rien n''a ete reinitialise' }
    if (-not $existe) {
        & $mysql -uroot -e "CREATE DATABASE IF NOT EXISTS $d"
        if ($LASTEXITCODE -ne 0) { throw "Creation de $d en echec : rien n'a ete reinitialise" }
        Write-Host "$d absente : creee vide"
    }
}
$s = Join-Path (Split-Path $racine -Parent) ('DamLink-sauvegardes\demo-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Path $s | Out-Null
& $mysqldump -uroot --single-transaction "--result-file=$s\damlink_stock.sql" damlink_stock
if ($LASTEXITCODE -ne 0) { throw 'mysqldump damlink_stock en echec : rien n''a ete reinitialise' }
& $mysqldump -uroot --single-transaction "--result-file=$s\damlink_transfusion.sql" damlink_transfusion
if ($LASTEXITCODE -ne 0) { throw 'mysqldump damlink_transfusion en echec : rien n''a ete reinitialise' }
foreach ($d in 'damlink_stock', 'damlink_transfusion') {
    if ((Get-Content -LiteralPath "$s\$d.sql" -Tail 1) -notlike '*Dump completed*') { throw "Sauvegarde $d incomplete : rien n'a ete reinitialise" }
}
$env:PGPASSWORD = [Environment]::GetEnvironmentVariable('DAMLINK_GEO_DB_PASSWORD', 'User')
try {
    & $pgdump -h localhost -U postgres -Fc -f "$s\damlink_geo.dump" damlink_geo
    if ($LASTEXITCODE -ne 0) { throw 'pg_dump damlink_geo en echec : rien n''a ete reinitialise' }

    # --- 2. Reinitialisation. H2 : les fichiers sont DEPLACES dans la sauvegarde, aucun n'est supprime ---
    if (Test-Path -LiteralPath 'services\donor-service\data\donor-service.mv.db') { Move-Item -LiteralPath 'services\donor-service\data\donor-service.mv.db' -Destination $s }
    if (Test-Path -LiteralPath 'services\collection-service\data\collection-service.mv.db') { Move-Item -LiteralPath 'services\collection-service\data\collection-service.mv.db' -Destination $s }
    if (Test-Path -LiteralPath 'services\lab-service\data\lab-service.mv.db') { Move-Item -LiteralPath 'services\lab-service\data\lab-service.mv.db' -Destination $s }
    & $mysql -uroot -e 'DROP DATABASE IF EXISTS damlink_stock; DROP DATABASE IF EXISTS damlink_transfusion; CREATE DATABASE damlink_stock; CREATE DATABASE damlink_transfusion;'
    if ($LASTEXITCODE -ne 0) { throw 'Reinitialisation MySQL en echec' }
    & $psql -h localhost -U postgres -d damlink_geo -q -v ON_ERROR_STOP=1 -c 'TRUNCATE TABLE alert_recipients, emergency_alerts, donor_locations RESTART IDENTITY;'
    if ($LASTEXITCODE -ne 0) { throw 'Reinitialisation PostgreSQL en echec' }
} finally { $env:PGPASSWORD = $null }
Write-Host "Sauvegarde : $s"
Write-Host 'Donnees reinitialisees. Demarrer les services (Demarrer-Tout), puis Preparer-Demo.'
