@echo off
rem ===========================================================================
rem  DamLink - demarrage de Keycloak 26 en mode developpement, port 8089.
rem  Console d'administration : http://localhost:8089/admin  (admin / admin,
rem  compte du Keycloak local du poste de dev, pas un secret du projet).
rem  Le compte admin initial n'est cree qu'au tout premier demarrage (base H2 de
rem  dev dans %KC_HOME%\data). Cette installation est partagee avec les
rem  ateliers : le realm DamLink est "damlink", les autres ne sont pas touches.
rem  Ensuite, au premier lancement : setup-realm.cmd.
rem ===========================================================================
setlocal
rem Dossier d'installation de Keycloak : a adapter sur un autre poste.
set "KC_HOME=C:\tools\keycloak-26.8.2"
rem Java : le JDK 17 du poste suffit pour Keycloak 26.8.2. Pour un autre JDK,
rem decommenter la ligne suivante (elle ne vaut que pour ce script).
rem set "JAVA_HOME=C:\tools\jdk-21"
set "KC_BOOTSTRAP_ADMIN_USERNAME=admin"
set "KC_BOOTSTRAP_ADMIN_PASSWORD=admin"
cd /d "%KC_HOME%"
call bin\kc.bat start-dev --http-port=8089
endlocal
