@echo off
rem ===========================================================================
rem  DamLink - configuration du realm damlink (rejouable, phase I-3).
rem  Prerequis : Keycloak 26 demarre sur http://localhost:8089 (start-keycloak.cmd).
rem  Ne touche QU'AU realm damlink : chaque commande porte -r %REALM%, sauf la
rem  connexion (realm master, lecture seule) et la creation/mise a jour du realm
rem  damlink lui-meme. Les autres realms du poste (ateliers) ne sont pas modifies.
rem
rem  Cree ou met a jour :
rem    - realm damlink (accessTokenLifespan=900)
rem    - 7 roles de realm
rem    - User Profile : attribut hospitalId declare (user-profile.json)
rem    - client scope damlink-claims + mapper hospitalId -> claim hospital_id
rem    - clients damlink-web, damlink-postman, damlink-gateway (clients\*.json)
rem    - 9 utilisateurs de demonstration (mot de passe de DEMO UNIQUEMENT)
rem  Ecrit les secrets clients dans secrets.local.txt (ignore par git).
rem  Deuxieme execution : aucune erreur, aucun doublon (tout est teste avant).
rem ===========================================================================
setlocal EnableDelayedExpansion
set "KC_HOME=C:\tools\keycloak-26.8.2"
set "KCADM=%KC_HOME%\bin\kcadm.bat"
set "SERVER=http://localhost:8089"
set "REALM=damlink"
set "HERE=%~dp0"
rem Session kcadm (jeton admin) gardee dans le depot, dans un dossier ignore
rem par git, plutot que dans %USERPROFILE%\.keycloak.
set "WORK=%HERE%target"
if not exist "%WORK%" mkdir "%WORK%"
set "CFG=%WORK%\kcadm.config"
rem Mot de passe commun des utilisateurs de demonstration : DEMO UNIQUEMENT,
rem jamais en production.
set "DEMO_PASSWORD=damlink123"
rem Duree de vie du jeton d'acces : 900 s (15 min) en developpement, pour
rem enchainer les requetes Postman/curl sans regenerer le jeton a chaque
rem minute. A ramener a 300 s (5 min) pour la demonstration : un jeton vole
rem reste utilisable moins longtemps, et le front renouvelle le jeton seul.
set "TOKEN_LIFESPAN=900"

echo [1/9] Connexion admin (realm master)
rem admin/admin = compte administrateur du Keycloak local du poste de dev
rem (cree au premier demarrage), pas un secret du projet DamLink.
call "%KCADM%" config credentials --config "%CFG%" --server %SERVER% --realm master --user admin --password admin
if errorlevel 1 (
  echo ECHEC : Keycloak est-il demarre sur %SERVER% ?
  exit /b 1
)

echo [2/9] Realm %REALM%
call "%KCADM%" get realms/%REALM% --config "%CFG%" --fields realm >nul 2>&1
if errorlevel 1 (
  call "%KCADM%" create realms --config "%CFG%" -s realm=%REALM% -s enabled=true -s accessTokenLifespan=%TOKEN_LIFESPAN% || exit /b 1
  echo   realm %REALM% cree
) else (
  call "%KCADM%" update realms/%REALM% --config "%CFG%" -s enabled=true -s accessTokenLifespan=%TOKEN_LIFESPAN% || exit /b 1
  echo   realm %REALM% deja existant : mis a jour
)

echo [3/9] Roles de realm
for %%r in (DONOR COLLECTION_AGENT LAB_TECHNICIAN STOCK_MANAGER HOSPITAL QUALITY_AGENT ADMIN) do (
  call "%KCADM%" get roles/%%r -r %REALM% --config "%CFG%" --fields name >nul 2>&1
  if errorlevel 1 (
    call "%KCADM%" create roles -r %REALM% --config "%CFG%" -s name=%%r -s "description=Role DamLink %%r" || exit /b 1
    echo   role %%r cree
  ) else (
    echo   role %%r deja existant
  )
)

echo [4/9] User Profile : attribut hospitalId
rem Keycloak 26 refuse ou ignore un attribut non declare dans le User Profile.
rem user-profile.json = profil par defaut de Keycloak 26 + hospitalId
rem (entier >= 1, lecture admin et user, ecriture admin seulement).
call "%KCADM%" update users/profile -r %REALM% --config "%CFG%" -f "%HERE%user-profile.json" || exit /b 1
echo   profil applique (user-profile.json)

echo [5/9] Client scope damlink-claims et mapper hospital_id
set "SCOPE_ID="
for /f "usebackq tokens=1,2 delims=," %%a in (`call "%KCADM%" get client-scopes -r %REALM% --config "%CFG%" --fields id^,name --format csv --noquotes`) do (
  if "%%b"=="damlink-claims" set "SCOPE_ID=%%a"
)
if defined SCOPE_ID (
  call "%KCADM%" update client-scopes/!SCOPE_ID! -r %REALM% --config "%CFG%" -f "%HERE%damlink-claims-scope.json" -m || exit /b 1
  echo   client scope damlink-claims deja existant : mis a jour
) else (
  for /f "usebackq delims=" %%i in (`call "%KCADM%" create client-scopes -r %REALM% --config "%CFG%" -f "%HERE%damlink-claims-scope.json" -i`) do set "SCOPE_ID=%%i"
  if not defined SCOPE_ID exit /b 1
  echo   client scope damlink-claims cree
)
set "MAPPER_ID="
for /f "usebackq tokens=1,2 delims=," %%a in (`call "%KCADM%" get client-scopes/!SCOPE_ID!/protocol-mappers/models -r %REALM% --config "%CFG%" --fields id^,name --format csv --noquotes`) do (
  if "%%b"=="hospital_id" set "MAPPER_ID=%%a"
)
if defined MAPPER_ID (
  call "%KCADM%" update client-scopes/!SCOPE_ID!/protocol-mappers/models/!MAPPER_ID! -r %REALM% --config "%CFG%" -f "%HERE%hospital-id-mapper.json" -m || exit /b 1
  echo   mapper hospital_id deja existant : mis a jour
) else (
  call "%KCADM%" create client-scopes/!SCOPE_ID!/protocol-mappers/models -r %REALM% --config "%CFG%" -f "%HERE%hospital-id-mapper.json" || exit /b 1
  echo   mapper hospital_id cree
)
rem Scope par defaut du realm (pour les clients crees plus tard).
call :ensure_default_scope default-default-client-scopes "scopes par defaut du realm" || exit /b 1

echo [6/9] Clients
call :upsert_client damlink-web "%HERE%clients\damlink-web.json" || exit /b 1
set "WEB_ID=!CLIENT_UUID!"
call :upsert_client damlink-postman "%HERE%clients\damlink-postman.json" || exit /b 1
set "POSTMAN_ID=!CLIENT_UUID!"
call :upsert_client damlink-gateway "%HERE%clients\damlink-gateway.json" || exit /b 1
set "GATEWAY_ID=!CLIENT_UUID!"
rem damlink-claims ajoute explicitement aux trois clients : les scopes par
rem defaut du realm ne s'appliquent qu'aux clients crees ensuite.
call :ensure_default_scope clients/!WEB_ID!/default-client-scopes "scopes par defaut de damlink-web" || exit /b 1
call :ensure_default_scope clients/!POSTMAN_ID!/default-client-scopes "scopes par defaut de damlink-postman" || exit /b 1
call :ensure_default_scope clients/!GATEWAY_ID!/default-client-scopes "scopes par defaut de damlink-gateway" || exit /b 1
rem Le compte de service de damlink-gateway ne recoit AUCUN role de realm
rem DamLink : son jeton sert a tester le Client Credentials, et doit donner
rem 403 sur les services.

echo [7/9] Utilisateurs de demonstration
call :upsert_user donor1    Donneur      Un          DONOR            || exit /b 1
call :upsert_user donor2    Donneur      Deux        DONOR            || exit /b 1
call :upsert_user agent1    Agent        Collecte    COLLECTION_AGENT || exit /b 1
call :upsert_user lab1      Technicien   Laboratoire LAB_TECHNICIAN   || exit /b 1
call :upsert_user stock1    Gestionnaire Stock       STOCK_MANAGER    || exit /b 1
call :upsert_user hospital1 Hopital      Un          HOSPITAL 1       || exit /b 1
call :upsert_user hospital2 Hopital      Deux        HOSPITAL 2       || exit /b 1
call :upsert_user quality1  Agent        Qualite     QUALITY_AGENT    || exit /b 1
call :upsert_user admin1    Admin        DamLink     ADMIN            || exit /b 1

echo [8/9] Secrets clients -^> secrets.local.txt (NE PAS COMMITER)
set "POSTMAN_SECRET="
set "GATEWAY_SECRET="
for /f "usebackq delims=" %%s in (`call "%KCADM%" get clients/!POSTMAN_ID!/client-secret -r %REALM% --config "%CFG%" --fields value --format csv --noquotes`) do set "POSTMAN_SECRET=%%s"
for /f "usebackq delims=" %%s in (`call "%KCADM%" get clients/!GATEWAY_ID!/client-secret -r %REALM% --config "%CFG%" --fields value --format csv --noquotes`) do set "GATEWAY_SECRET=%%s"
if not defined POSTMAN_SECRET exit /b 1
if not defined GATEWAY_SECRET exit /b 1
> "%HERE%secrets.local.txt" (
  echo # Secrets de developpement generes par Keycloak - fichier ignore par git
  echo # Reecrit a chaque execution de setup-realm.cmd
  echo token_endpoint=%SERVER%/realms/%REALM%/protocol/openid-connect/token
  echo damlink-postman.client_secret=!POSTMAN_SECRET!
  echo damlink-gateway.client_secret=!GATEWAY_SECRET!
)
echo   ecrits dans keycloak\secrets.local.txt

echo [9/9] Resume
call "%KCADM%" get realms/%REALM% --config "%CFG%" --fields realm,enabled,accessTokenLifespan --format csv --noquotes
echo   (realm, enabled, accessTokenLifespan)
for %%r in (DONOR COLLECTION_AGENT LAB_TECHNICIAN STOCK_MANAGER HOSPITAL QUALITY_AGENT ADMIN) do (
  set "MEMBERS="
  for /f "usebackq delims=" %%u in (`call "%KCADM%" get roles/%%r/users -r %REALM% --config "%CFG%" --fields username --format csv --noquotes`) do set "MEMBERS=!MEMBERS! %%u"
  echo   role %%r :!MEMBERS!
)
for %%c in (damlink-web damlink-postman damlink-gateway) do (
  for /f "usebackq delims=" %%l in (`call "%KCADM%" get clients -r %REALM% --config "%CFG%" -q clientId^=%%c --fields clientId^,publicClient^,standardFlowEnabled^,directAccessGrantsEnabled^,serviceAccountsEnabled --format csv --noquotes`) do echo   client %%l
)
echo   (clientId, public, standard flow, direct access grants, service accounts)
for /f "usebackq delims=" %%s in (`call "%KCADM%" get clients/!POSTMAN_ID!/default-client-scopes -r %REALM% --config "%CFG%" --fields name --format csv --noquotes`) do (
  if "%%s"=="damlink-claims" echo   scope damlink-claims present sur damlink-postman
)
echo.
echo Realm %REALM% pret : 7 roles, 3 clients, 9 utilisateurs (mot de passe de demo dans keycloak\README.md).
echo Secrets clients dans keycloak\secrets.local.txt (non versionne).
endlocal
exit /b 0

rem ---------------------------------------------------------------------------
rem :upsert_client <clientId> <fichier json>  -> CLIENT_UUID
rem Cree le client s'il n'existe pas, sinon fusionne le fichier dans sa
rem configuration (-m : le secret et les scopes deja attribues sont conserves).
:upsert_client
set "CLIENT_UUID="
for /f "usebackq delims=" %%i in (`call "%KCADM%" get clients -r %REALM% --config "%CFG%" -q clientId^=%~1 --fields id --format csv --noquotes`) do set "CLIENT_UUID=%%i"
if defined CLIENT_UUID (
  call "%KCADM%" update clients/!CLIENT_UUID! -r %REALM% --config "%CFG%" -f "%~2" -m || exit /b 1
  echo   client %~1 deja existant : configuration mise a jour
) else (
  for /f "usebackq delims=" %%i in (`call "%KCADM%" create clients -r %REALM% --config "%CFG%" -f "%~2" -i`) do set "CLIENT_UUID=%%i"
  if not defined CLIENT_UUID exit /b 1
  echo   client %~1 cree
)
exit /b 0

rem :ensure_default_scope <collection> <libelle>
rem Ajoute damlink-claims (SCOPE_ID) a une liste de scopes par defaut s'il n'y
rem est pas deja : Keycloak repond 409 (conflict) a un second ajout.
:ensure_default_scope
set "FOUND="
for /f "usebackq delims=" %%s in (`call "%KCADM%" get %~1 -r %REALM% --config "%CFG%" --fields id --format csv --noquotes`) do (
  if "%%s"=="!SCOPE_ID!" set "FOUND=1"
)
if defined FOUND (
  echo   damlink-claims deja dans les %~2
) else (
  call "%KCADM%" update %~1/!SCOPE_ID! -r %REALM% --config "%CFG%" -n -b "{}" || exit /b 1
  echo   damlink-claims ajoute aux %~2
)
exit /b 0

rem :upsert_user <username> <prenom> <nom> <role de realm> [hospitalId]
rem requiredActions vide : sinon le password grant repond
rem "Account is not fully set up".
:upsert_user
set "USER_UUID="
for /f "usebackq delims=" %%i in (`call "%KCADM%" get users -r %REALM% --config "%CFG%" -q username^=%~1 -q exact^=true --fields id --format csv --noquotes`) do set "USER_UUID=%%i"
if defined USER_UUID (
  call "%KCADM%" update users/!USER_UUID! -r %REALM% --config "%CFG%" -s enabled=true -s emailVerified=true -s firstName=%~2 -s lastName=%~3 -s email=%~1@damlink.local -s "requiredActions=[]" || exit /b 1
  set "ACTION=mis a jour"
) else (
  for /f "usebackq delims=" %%i in (`call "%KCADM%" create users -r %REALM% --config "%CFG%" -s username^=%~1 -s enabled^=true -s emailVerified^=true -s firstName^=%~2 -s lastName^=%~3 -s email^=%~1@damlink.local -s "requiredActions=[]" -i`) do set "USER_UUID=%%i"
  if not defined USER_UUID exit /b 1
  set "ACTION=cree"
)
if not "%~5"=="" (
  call "%KCADM%" update users/!USER_UUID! -r %REALM% --config "%CFG%" -s attributes.hospitalId=[\"%~5\"] || exit /b 1
)
rem Mot de passe non temporaire (pas de --temporary) : DEMO UNIQUEMENT.
call "%KCADM%" set-password -r %REALM% --config "%CFG%" --username %~1 --new-password %DEMO_PASSWORD% || exit /b 1
call "%KCADM%" add-roles -r %REALM% --config "%CFG%" --uusername %~1 --rolename %~4 || exit /b 1
if "%~5"=="" (
  echo   utilisateur %~1 !ACTION! : role %~4
) else (
  echo   utilisateur %~1 !ACTION! : role %~4, hospitalId=%~5
)
exit /b 0
